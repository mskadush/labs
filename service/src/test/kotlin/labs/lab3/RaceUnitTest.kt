package labs.lab3

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe
import io.ktor.client.request.post
import io.ktor.http.HttpStatusCode
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import labs.lab3.inbound.http.disputeRoutes
import labs.lab3.outbound.DisputeStore
import labs.lab3.outbound.DisputeStore.Outcome
import java.sql.Connection
import java.sql.SQLException
import java.sql.Timestamp
import java.time.Duration
import java.time.Instant
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

private const val OPEN_COUNT =
    "SELECT count(*) FROM disputes WHERE consumer_id = 1 AND transaction_id = ? AND status <> 'CLOSED'"
private const val INSERT_OPEN =
    "INSERT INTO disputes (transaction_id, consumer_id, merchant_id, status, created_at, updated_at) " +
        "VALUES (?, 1, 1, 'OPEN', now(), now())"
private const val CREATE_INDEX =
    "CREATE UNIQUE INDEX one_open_dispute ON disputes (consumer_id, transaction_id) WHERE status <> 'CLOSED'"
private const val CREATE_POSTS =
    "CREATE TABLE IF NOT EXISTS posts " +
        "(id bigserial PRIMARY KEY, status text NOT NULL, created_at timestamptz NOT NULL)"
private const val VERSION_WITH_STATUS = "SELECT version FROM disputes WHERE id = ? AND status = ?"
private const val SERIALIZATION_FAILURE = "40001"
private const val UNIQUE_VIOLATION = "23505"
private const val SECONDS = 10L
private val blocking = Executors.newCachedThreadPool().asCoroutineDispatcher()

/**

 * Test bean: holds the code at a point until the test releases it.

 */
class GateHook : RaceHook {
    private val reached = HashMap<String, CountDownLatch>()
    private val released = HashMap<String, CountDownLatch>()

    @Synchronized
    private fun latch(map: MutableMap<String, CountDownLatch>, point: String) =
        map.getOrPut(point) { CountDownLatch(1) }

    /**

     * Called by the service; trips the reached latch, then waits for [release].

     */
    override fun at(point: String) {
        latch(reached, point).countDown()
        check(latch(released, point).await(SECONDS, TimeUnit.SECONDS)) { "gate $point never released" }
    }

    /**

     * Waits until the code is at [point].

     */
    fun awaitReached(point: String) =
        check(latch(reached, point).await(SECONDS, TimeUnit.SECONDS)) { "gate $point never reached" }

    /**

     * Lets the code at [point] continue; also pre-opens the gate if nobody is there yet.

     */
    fun release(point: String) = latch(released, point).countDown()
}

val RaceUnitTest by testSuite {
    val pg = postgres()

    suspend fun <T> withSessions(block: suspend (Connection, Connection, Connection, Int) -> T): T {
        val target = pg().first
        target.database().close()
        val a = target.connect()
        val b = target.connect()
        val observer = target.connect()
        return try {
            a.exec("TRUNCATE dispute_events, disputes, transactions RESTART IDENTITY CASCADE")
            a.exec("DROP INDEX IF EXISTS one_open_dispute")
            val inserted = a.scalar(
                "INSERT INTO transactions (consumer_id, merchant_id, amount_cents) VALUES (1, 1, 500) RETURNING id",
            )
            val txn = inserted.toInt()
            block(a, b, observer, txn)
        } finally {
            listOf(a, b, observer).forEach { it.close() }
        }
    }

    suspend fun Connection.insertOpen(txn: Int) = exec(INSERT_OPEN, txn)

    testSuite("race 1: check then insert") {
        test("break: both sessions see zero and both insert") {
            withSessions { a, b, observer, txn ->
                a.tx()
                b.tx()
                a.scalar(OPEN_COUNT, txn) shouldBe 0L
                b.scalar(OPEN_COUNT, txn) shouldBe 0L
                a.insertOpen(txn)
                a.commit()
                b.insertOpen(txn)
                b.commit()
                observer.scalar(OPEN_COUNT, txn) shouldBe 2L
            }
        }

        test("fix A: the partial unique index blocks B at the insert, then fails with 23505") {
            withSessions { a, b, observer, txn ->
                a.exec(CREATE_INDEX)
                a.tx()
                b.tx()
                a.scalar(OPEN_COUNT, txn) shouldBe 0L
                b.scalar(OPEN_COUNT, txn) shouldBe 0L
                a.insertOpen(txn)
                coroutineScope {
                    val bInsert = async(blocking) {
                        runCatching { b.insertOpen(txn) }.exceptionOrNull() as SQLException?
                    }
                    awaitBlocked(observer, b.pid())
                    a.commit()
                    bInsert.await()?.sqlState shouldBe UNIQUE_VIOLATION
                }
                b.rollback()
                observer.scalar(OPEN_COUNT, txn) shouldBe 1L
            }
        }

        test("fix B: serializable fails B with 40001, at the insert or the commit") {
            withSessions { a, b, observer, txn ->
                a.tx().transactionIsolation = Connection.TRANSACTION_SERIALIZABLE
                b.tx().transactionIsolation = Connection.TRANSACTION_SERIALIZABLE
                a.scalar(OPEN_COUNT, txn) shouldBe 0L
                b.scalar(OPEN_COUNT, txn) shouldBe 0L
                a.insertOpen(txn)
                a.commit()
                val failure = runCatching {
                    b.insertOpen(txn)
                    b.commit()
                }.exceptionOrNull() as SQLException?
                failure?.sqlState shouldBe SERIALIZATION_FAILURE
                b.rollback()
                observer.scalar(OPEN_COUNT, txn) shouldBe 1L
            }
        }
    }

    testSuite("race 2: lost update between operators") {
        suspend fun seeded(a: Connection, txn: Int): Long {
            a.insertOpen(txn)
            val id = a.scalar("SELECT id FROM disputes WHERE transaction_id = ?", txn)
            a.exec("UPDATE disputes SET version = 3 WHERE id = ?", id)
            return id
        }
        val setStatus = "UPDATE disputes SET status = ?, version = version + 1 WHERE id = ?"
        val guarded = "$setStatus AND version = 3"

        test("break: B silently overwrites A's resolution") {
            withSessions { a, b, observer, txn ->
                val id = seeded(a, txn)
                a.scalar("SELECT version FROM disputes WHERE id = ?", id) shouldBe 3L
                b.scalar("SELECT version FROM disputes WHERE id = ?", id) shouldBe 3L
                a.exec(setStatus, "RESOLVED", id) shouldBe 1
                b.exec(setStatus, "WITH_MERCHANT", id) shouldBe 1
                observer.scalar(VERSION_WITH_STATUS, id, "WITH_MERCHANT") shouldBe 5L
            }
        }

        test("fix: with AND version = 3 B updates 0 rows and must re-read") {
            withSessions { a, b, observer, txn ->
                val id = seeded(a, txn)
                a.exec(guarded, "RESOLVED", id) shouldBe 1
                b.exec(guarded, "WITH_MERCHANT", id) shouldBe 0
                observer.scalar(VERSION_WITH_STATUS, id, "RESOLVED") shouldBe 4L
            }
        }
    }

    testSuite("race 3: cleanup vs upload confirmed") {
        val clock = MutableClock(Instant.parse("2026-01-01T00:00:00Z"))
        val pending = "SELECT id FROM posts WHERE status = 'PENDING' AND created_at < ? FOR UPDATE"

        suspend fun withPost(block: suspend (Connection, Connection, Connection, Long) -> Unit) =
            withSessions { a, b, observer, _ ->
                a.exec(CREATE_POSTS)
                a.exec("TRUNCATE posts")
                clock.now = Instant.parse("2026-01-01T00:00:00Z")
                val id = a.scalar(
                    "INSERT INTO posts (status, created_at) VALUES ('PENDING', ?) RETURNING id",
                    Timestamp.from(clock.instant()),
                )
                clock.now += Duration.ofHours(25)
                block(a, b, observer, id)
            }

        fun cutoff() = Timestamp.from(clock.instant() - Duration.ofHours(24))
        val confirm = "UPDATE posts SET status = 'UPLOADED' WHERE id = ? AND status = 'PENDING'"

        test("cleanup locks first: B blocks, then updates 0 rows and the object is orphaned") {
            withPost { a, b, observer, id ->
                a.tx()
                val ids = a.prepareStatement(pending).use { s ->
                    s.setTimestamp(1, cutoff())
                    s.executeQuery().use { r -> generateSequence { if (r.next()) r.getLong(1) else null }.toList() }
                }
                ids shouldBe listOf(id)
                coroutineScope {
                    val bUpdate = async(blocking) { b.exec(confirm, id) }
                    awaitBlocked(observer, b.pid())
                    a.exec("DELETE FROM posts WHERE id = ?", id)
                    a.commit()
                    bUpdate.await() shouldBe 0
                }
            }
        }

        test("upload confirmed first: cleanup finds nothing pending and deletes nothing") {
            withPost { a, b, observer, id ->
                b.exec(confirm, id) shouldBe 1
                a.tx()
                a.prepareStatement(pending).use { s ->
                    s.setTimestamp(1, cutoff())
                    s.executeQuery().use { it.next() shouldBe false }
                }
                a.commit()
                observer.scalar("SELECT count(*) FROM posts WHERE id = ? AND status = 'UPLOADED'", id) shouldBe 1L
            }
        }
    }

    testSuite("in app code: hook gate and clock") {
        test("a gate between the check and the insert reproduces race 1 inside the service") {
            val target = pg().first
            val database = target.database()
            val setup = target.connect()
            try {
                setup.exec("TRUNCATE dispute_events, disputes, transactions RESTART IDENTITY CASCADE")
                setup.exec("DROP INDEX IF EXISTS one_open_dispute")
                val txn = setup.scalar(
                    "INSERT INTO transactions (consumer_id, merchant_id, amount_cents) VALUES (1, 1, 500) RETURNING id",
                )
                val gate = GateHook()
                val slow = DisputeStore(database, hook = gate)
                val fast = DisputeStore(database)
                coroutineScope {
                    val first = async(blocking) { slow.open(txn) }
                    withContext(blocking) { gate.awaitReached("after-check") }
                    fast.open(txn) shouldBe Outcome.OPENED
                    gate.release("after-check")
                    first.await() shouldBe Outcome.OPENED
                }
                setup.scalar(OPEN_COUNT, txn) shouldBe 2L

                setup.exec("TRUNCATE disputes CASCADE")
                setup.exec(CREATE_INDEX)
                val gate2 = GateHook()
                coroutineScope {
                    val first = async(blocking) { DisputeStore(database, hook = gate2).open(txn) }
                    withContext(blocking) { gate2.awaitReached("after-check") }
                    fast.open(txn) shouldBe Outcome.OPENED
                    gate2.release("after-check")
                    first.await() shouldBe Outcome.DUPLICATE
                }
                setup.scalar(OPEN_COUNT, txn) shouldBe 1L
            } finally {
                setup.close()
                database.close()
            }
        }

        test("POST /disputes answers 200 then 409, and created_at comes from the injected clock") {
            val target = pg().first
            val database = target.database()
            val setup = target.connect()
            try {
                setup.exec("TRUNCATE dispute_events, disputes, transactions RESTART IDENTITY CASCADE")
                setup.exec("DROP INDEX IF EXISTS one_open_dispute")
                val txn = setup.scalar(
                    "INSERT INTO transactions (consumer_id, merchant_id, amount_cents) VALUES (1, 1, 500) RETURNING id",
                )
                val clock = MutableClock(Instant.parse("2030-05-05T10:00:00Z"))
                testApplication {
                    application { routing { disputeRoutes(DisputeStore(database, clock)) } }
                    client.post("/disputes?transactionId=$txn").status shouldBe HttpStatusCode.OK
                    client.post("/disputes?transactionId=$txn").status shouldBe HttpStatusCode.Conflict
                }
                setup.scalar(
                    "SELECT count(*) FROM disputes WHERE created_at = ?",
                    Timestamp.from(clock.instant()),
                ) shouldBe 1L
            } finally {
                setup.close()
                database.close()
            }
        }
    }
}

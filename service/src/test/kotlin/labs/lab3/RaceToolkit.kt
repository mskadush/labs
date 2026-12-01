package labs.lab3

import de.infix.testBalloon.framework.core.TestSuite
import io.micrometer.prometheusmetrics.PrometheusConfig
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry
import kotlinx.coroutines.delay
import labs.config.DbConfig
import labs.outbound.persistence.Database
import org.testcontainers.postgresql.PostgreSQLContainer
import java.sql.Connection
import java.sql.DriverManager
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/**
 * The backend pid of this connection, the handle [awaitBlocked] looks up in `pg_stat_activity`.
 */
fun Connection.pid(): Int = createStatement().use { s ->
    s.executeQuery("SELECT pg_backend_pid()").use { rows ->
        rows.next()
        rows.getInt(1)
    }
}

/**
 * Turns autocommit off so the session holds its transaction open.
 */
fun Connection.tx(): Connection = apply { autoCommit = false }

/**
 * Runs a single-value query and returns the first column as a long.
 */
fun Connection.scalar(sql: String, vararg args: Any): Long = prepareStatement(sql).use { s ->
    args.forEachIndexed { i, a -> s.setObject(i + 1, a) }
    s.executeQuery().use { rows ->
        rows.next()
        rows.getLong(1)
    }
}

/**
 * Runs a statement that returns no rows and gives back the update count.
 */
fun Connection.exec(sql: String, vararg args: Any): Int = prepareStatement(sql).use { s ->
    args.forEachIndexed { i, a -> s.setObject(i + 1, a) }
    s.executeUpdate()
}

/**
 * Polls until [pid] waits on a lock; proves the session is stuck, where a sleep only hopes.
 */
suspend fun awaitBlocked(observer: Connection, pid: Int, timeout: Duration = 5.seconds) {
    val start = TimeSource.Monotonic.markNow()
    while (observer.scalar(BLOCKED, pid) == 0L) {
        check(start.elapsedNow() < timeout) { "pid $pid never blocked on a lock within $timeout" }
        delay(POLL_MS)
    }
}

private const val POLL_MS = 10L
private const val BLOCKED =
    "SELECT count(*) FROM pg_stat_activity WHERE pid = ? AND wait_event_type = 'Lock'"

/**
 * A clock the test moves by hand.
 */
class MutableClock(var now: Instant) : Clock() {
    override fun getZone(): ZoneId = ZoneOffset.UTC
    override fun withZone(zone: ZoneId): Clock = this
    override fun instant(): Instant = now
}

/**
 * Where the race tests connect.
 *
 * @property url JDBC url.
 * @property user database user.
 * @property password database password.
 */
data class PgTarget(val url: String, val user: String, val password: String) {
    /**
     * A fresh raw connection, autocommit on.
     */
    fun connect(): Connection = DriverManager.getConnection(url, user, password)

    /**
     * Migrates (V1 and V300) and returns a pooled [Database] for the app code under test.
     */
    fun database(): Database = Database.connect(
        DbConfig(url, user, password, 4),
        PrometheusMeterRegistry(PrometheusConfig.DEFAULT),
    )
}

/**
 * The suite's database: a throwaway postgres:17 container, or the compose one when `LAB3_JDBC_URL` is set.
 *
 * With `LAB3_JDBC_URL` (plus `LAB3_DB_USER`, `LAB3_DB_PASSWORD`) the tests truncate that database's tables.
 */
fun TestSuite.postgres() = testFixture {
    val external = System.getenv("LAB3_JDBC_URL")
    if (external != null) {
        PgTarget(external, System.getenv("LAB3_DB_USER") ?: "app", System.getenv("LAB3_DB_PASSWORD") ?: "app") to null
    } else {
        val container = PostgreSQLContainer("postgres:17").also { it.start() }
        PgTarget(container.jdbcUrl, container.username, container.password) to container
    }
}.closeWith { second?.stop() }

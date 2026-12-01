package labs.lab1

import labs.outbound.persistence.Database
import java.sql.SQLException
import java.sql.Timestamp
import java.time.Instant

/**
 * One row of the merchant dispute list.
 *
 * @property id dispute id.
 * @property consumerId consumer who opened it.
 * @property status OPEN, WITH_MERCHANT, RESOLVED or CLOSED.
 * @property createdAt when it was opened.
 */
data class DisputeRow(val id: Long, val consumerId: Long, val status: String, val createdAt: Instant)

/**
 * Outcome of a write that the `one_open_dispute` unique index can refuse.
 */
enum class WriteResult {
    /** The write went through. */
    DONE,

    /** The unique index refused a second open dispute. */
    DUPLICATE_OPEN,

    /** No row had that id. */
    NOT_FOUND,
}

/**
 * Reads the Lab 1 query and runs the writes that exercise the one-open-dispute index.
 *
 * @property database the shared pool.
 */
class DisputeRepository(private val database: Database) : DisputeStore {

    override suspend fun findForMerchant(
        merchantId: Long,
        status: String,
        from: Instant,
        to: Instant,
    ): List<DisputeRow> =
        database.query { connection ->
            connection.prepareStatement(FIND_SQL).use { statement ->
                val next = generateSequence(1) { it + 1 }.iterator()
                statement.setLong(next.next(), merchantId)
                statement.setString(next.next(), status)
                statement.setTimestamp(next.next(), Timestamp.from(from))
                statement.setTimestamp(next.next(), Timestamp.from(to))
                statement.executeQuery().use { rows ->
                    buildList {
                        while (rows.next()) {
                            val column = generateSequence(1) { it + 1 }.iterator()
                            add(
                                DisputeRow(
                                    id = rows.getLong(column.next()),
                                    consumerId = rows.getLong(column.next()),
                                    status = rows.getString(column.next()),
                                    createdAt = rows.getTimestamp(column.next()).toInstant(),
                                ),
                            )
                        }
                    }
                }
            }
        }

    override suspend fun open(transactionId: Long, consumerId: Long, merchantId: Long): WriteResult = guarded {
        database.query { connection ->
            connection.prepareStatement(OPEN_SQL).use { statement ->
                val next = generateSequence(1) { it + 1 }.iterator()
                statement.setLong(next.next(), transactionId)
                statement.setLong(next.next(), consumerId)
                statement.setLong(next.next(), merchantId)
                statement.executeUpdate()
            }
        }
        WriteResult.DONE
    }

    override suspend fun setStatus(id: Long, status: String): WriteResult = guarded {
        val changed = database.query { connection ->
            connection.prepareStatement(STATUS_SQL).use { statement ->
                statement.setString(1, status)
                statement.setLong(2, id)
                statement.executeUpdate()
            }
        }
        if (changed == 0) WriteResult.NOT_FOUND else WriteResult.DONE
    }

    private suspend fun guarded(block: suspend () -> WriteResult): WriteResult =
        try {
            block()
        } catch (e: SQLException) {
            // SQLSTATE 23505 is unique_violation: the book's DuplicateKeyException.
            if (e.sqlState == UNIQUE_VIOLATION) WriteResult.DUPLICATE_OPEN else throw e
        }

    /**
     * SQL text and the unique_violation SQLSTATE.
     */
    private companion object {
        const val UNIQUE_VIOLATION = "23505"
        const val FIND_SQL = """
            SELECT id, consumer_id, status, created_at
            FROM disputes
            WHERE merchant_id = ? AND status = ? AND created_at >= ? AND created_at < ?
            ORDER BY created_at
            LIMIT 50
        """
        const val OPEN_SQL = """
            INSERT INTO disputes (transaction_id, consumer_id, merchant_id, status, created_at, updated_at)
            VALUES (?, ?, ?, 'OPEN', now(), now())
        """
        const val STATUS_SQL = "UPDATE disputes SET status = ?, updated_at = now() WHERE id = ?"
    }
}

/**
 * What the Lab 1 routes need, split out so they can be tested without a database.
 */
interface DisputeStore {
    /**
     * Up to 50 disputes of a merchant in a status and a time window, oldest first.
     */
    suspend fun findForMerchant(merchantId: Long, status: String, from: Instant, to: Instant): List<DisputeRow>

    /**
     * Inserts an OPEN dispute for a transaction; the unique index refuses a second open one.
     */
    suspend fun open(transactionId: Long, consumerId: Long, merchantId: Long): WriteResult

    /**
     * Sets a dispute's status; moving a closed row back to OPEN fails while another open one exists.
     */
    suspend fun setStatus(id: Long, status: String): WriteResult
}

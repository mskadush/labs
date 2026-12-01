package labs.lab3.outbound

import labs.lab3.RaceHook
import labs.outbound.persistence.Database
import java.sql.Connection
import java.sql.SQLException
import java.sql.Timestamp
import java.time.Clock

/**
 * Opens disputes with a deliberate check-then-insert, the shape Lab 3 races.
 *
 * @property database the pool the statements run on.
 * @property clock the only source of time; SQL never calls `now()`.
 * @property hook pause point between the check and the insert.
 */
class DisputeStore(
    private val database: Database,
    private val clock: Clock = Clock.systemUTC(),
    private val hook: RaceHook = RaceHook.NONE,
) {
    /**
     * Opens a dispute unless one is already open; the unique index may still reject the insert.
     */
    suspend fun open(transactionId: Long): Outcome = database.query { connection ->
        connection.autoCommit = false
        try {
            val outcome = openIn(connection, transactionId)
            connection.commit()
            outcome
        } catch (e: SQLException) {
            connection.rollback()
            if (e.sqlState == UNIQUE_VIOLATION) Outcome.DUPLICATE else throw e
        } finally {
            connection.autoCommit = true
        }
    }

    private fun openIn(connection: Connection, transactionId: Long): Outcome {
        val ownerQuery = connection.prepareStatement("SELECT consumer_id, merchant_id FROM transactions WHERE id = ?")
        val owner = ownerQuery.use { statement ->
            statement.setLong(1, transactionId)
            statement.executeQuery().use { rows ->
                if (rows.next()) {
                    rows.getLong("consumer_id") to rows.getLong("merchant_id")
                } else {
                    null
                }
            }
        } ?: return Outcome.UNKNOWN_TRANSACTION
        val countQuery = connection.prepareStatement(
            "SELECT count(*) FROM disputes WHERE consumer_id = ? AND transaction_id = ? AND status <> 'CLOSED'",
        )
        val open = countQuery.use { statement ->
            statement.setLong(1, owner.first)
            statement.setLong(2, transactionId)
            statement.executeQuery().use { rows -> rows.next().let { rows.getLong(1) } }
        }
        hook.at("after-check")
        if (open > 0) return Outcome.DUPLICATE
        val now = Timestamp.from(clock.instant())
        val insert = connection.prepareStatement(
            "INSERT INTO disputes (transaction_id, consumer_id, merchant_id, status, created_at, updated_at) " +
                "VALUES (?, ?, ?, 'OPEN', ?, ?)",
        )
        insert.use { statement ->
            var column = 0
            statement.setLong(++column, transactionId)
            statement.setLong(++column, owner.first)
            statement.setLong(++column, owner.second)
            statement.setTimestamp(++column, now)
            statement.setTimestamp(++column, now)
            statement.executeUpdate()
        }
        return Outcome.OPENED
    }

    /**
     * What [open] did.
     */
    enum class Outcome {
        /**
         * The dispute was inserted.
         */
        OPENED,

        /**

         * One was already open, by the check or by the unique index.

         */
        DUPLICATE,

        /**

         * No such transaction.

         */
        UNKNOWN_TRANSACTION,
    }

    private companion object {
        const val UNIQUE_VIOLATION = "23505"
    }
}

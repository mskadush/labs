package labs.lab6

import labs.outbound.persistence.Database
import java.sql.Connection
import java.sql.SQLException
import java.util.UUID

/**
 * What an insert of one dispute came to.
 */
sealed interface WriteResult {
    /**
     * A new dispute row.
     *
     * @property disputeId the new row id.
     */
    data class Opened(val disputeId: Long) : WriteResult

    /**
     * The same intake ref was already written; nothing changed.
     *
     * @property disputeId the existing row id.
     */
    data class Redelivered(val disputeId: Long) : WriteResult

    /**
     * The request was refused.
     *
     * @property reason why.
     */
    data class Rejected(val reason: String) : WriteResult
}

/**
 * Inserts a dispute and its first event in one transaction.
 *
 * @property onConflict when true the insert is `ON CONFLICT (intake_ref) DO NOTHING`.
 */
class DisputeWriter(private val database: Database, private val onConflict: Boolean) {

    /**
     * Writes straight to Postgres with no intake identity; a duplicate comes back Rejected.
     */
    suspend fun openSync(request: NewDispute): WriteResult = open(request, null)

    /**
     * Writes the request carried by [message]; a redelivery of the same ref is a no-op.
     */
    suspend fun openQueued(message: IntakeMessage): WriteResult =
        open(NewDispute(message.consumerId, message.transactionId), UUID.fromString(message.ref))

    private suspend fun open(request: NewDispute, ref: UUID?): WriteResult = database.query { connection ->
        connection.autoCommit = false
        try {
            insert(connection, request, ref).also { connection.commit() }
        } catch (violation: SQLException) {
            connection.rollback()
            if (violation.sqlState == UNIQUE_VIOLATION) WriteResult.Rejected(ALREADY_OPEN) else throw violation
        } finally {
            connection.autoCommit = true
        }
    }

    private fun insert(connection: Connection, request: NewDispute, ref: UUID?): WriteResult {
        val conflict = if (onConflict && ref != null) " ON CONFLICT (intake_ref) DO NOTHING" else ""
        val sql = "INSERT INTO disputes (transaction_id, consumer_id, merchant_id, status, version, created_at, " +
            "updated_at, intake_ref) SELECT t.id, ?, t.merchant_id, 'OPEN', 0, now(), now(), ? " +
            "FROM transactions t WHERE t.id = ?$conflict RETURNING id"
        val id = connection.prepareStatement(sql).use { statement ->
            statement.setLong(1, request.consumerId)
            statement.setObject(2, ref)
            statement.setLong(TRANSACTION_PARAM, request.transactionId)
            statement.executeQuery().use { rows -> if (rows.next()) rows.getLong(1) else null }
        }
        if (id != null) {
            val event = "INSERT INTO dispute_events (dispute_id, type, actor) VALUES (?, 'OPENED', 'intake')"
            connection.prepareStatement(event).use { statement ->
                statement.setLong(1, id)
                statement.executeUpdate()
            }
            return WriteResult.Opened(id)
        }
        val existing = ref?.let { existingFor(connection, it) }
        return existing?.let { WriteResult.Redelivered(it) } ?: WriteResult.Rejected(UNKNOWN_TRANSACTION)
    }

    private fun existingFor(connection: Connection, ref: UUID): Long? =
        connection.prepareStatement("SELECT id FROM disputes WHERE intake_ref = ?").use { statement ->
            statement.setObject(1, ref)
            statement.executeQuery().use { rows -> if (rows.next()) rows.getLong(1) else null }
        }

    /**
     * Picks up to [limit] random transactions for the load script.
     */
    suspend fun sample(limit: Int): List<SampleRow> = database.query { connection ->
        val sql = "SELECT consumer_id, id FROM transactions TABLESAMPLE BERNOULLI (5) LIMIT ?"
        connection.prepareStatement(sql).use { statement ->
            statement.setInt(1, limit)
            statement.executeQuery().use { rows ->
                generateSequence { if (rows.next()) SampleRow(rows.getLong(1), rows.getLong(2)) else null }.toList()
            }
        }
    }

    /**
     * Rejection reasons and SQL constants.
     */
    companion object {
        /**
         * Reason of a rejected duplicate.
         */
        const val ALREADY_OPEN = "already open"

        /**
         * Reason when the transaction row is missing.
         */
        const val UNKNOWN_TRANSACTION = "unknown transaction"
        private const val UNIQUE_VIOLATION = "23505"
        private const val TRANSACTION_PARAM = 3
    }
}

package labs.lab2

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import labs.outbound.persistence.Database
import java.sql.Connection
import java.sql.ResultSet

/**
 * The database side of a dispute: one read and one transactional update.
 */
interface DisputeStore {
    /**
     * Reads the dispute, or null when the id has no row.
     */
    suspend fun find(id: Long): Dispute?

    /**
     * Sets the status, bumps the version and writes a `dispute_events` row in one transaction.
     * Returns the updated row, or null when the id has no row.
     */
    suspend fun changeStatus(id: Long, status: String): Dispute?
}

/**
 * Plain JDBC implementation of [DisputeStore].
 *
 * @property database the shared pool.
 */
class JdbcDisputeStore(private val database: Database) : DisputeStore {

    override suspend fun find(id: Long): Dispute? = database.query { connection ->
        connection.queryOne("SELECT $COLUMNS FROM disputes WHERE id = ?", id)
    }

    override suspend fun changeStatus(id: Long, status: String): Dispute? = database.query { connection ->
        connection.autoCommit = false
        try {
            val updated = connection.updateRow(id, status)
            if (updated != null) connection.insertEvent(id, status)
            connection.commit()
            updated
        } catch (failure: Exception) {
            connection.rollback()
            throw failure
        }
    }

    private fun Connection.queryOne(sql: String, id: Long): Dispute? {
        val statement = prepareStatement(sql)
        return statement.use {
            it.setLong(1, id)
            val rows = it.executeQuery()
            rows.use { result -> if (result.next()) result.toDispute() else null }
        }
    }

    private fun Connection.updateRow(id: Long, status: String): Dispute? {
        val statement = prepareStatement(
            "UPDATE disputes SET status = ?, version = version + 1, updated_at = now() WHERE id = ? " +
                "RETURNING $COLUMNS",
        )
        return statement.use {
            it.setString(1, status)
            it.setLong(2, id)
            val rows = it.executeQuery()
            rows.use { result -> if (result.next()) result.toDispute() else null }
        }
    }

    private fun Connection.insertEvent(id: Long, status: String) = prepareStatement(
        "INSERT INTO dispute_events (dispute_id, type, actor, payload) VALUES (?, 'STATUS_CHANGED', 'lab2', ?::jsonb)",
    ).use { statement ->
        statement.setLong(1, id)
        statement.setString(2, Json.encodeToString(StatusChange(status)))
        statement.executeUpdate()
    }

    private fun ResultSet.toDispute() = Dispute(
        id = getLong("id"),
        transactionId = getLong("transaction_id"),
        consumerId = getLong("consumer_id"),
        merchantId = getLong("merchant_id"),
        status = getString("status"),
        notes = getString("notes"),
        version = getInt("version"),
    )

    private companion object {
        const val COLUMNS = "id, transaction_id, consumer_id, merchant_id, status, notes, version"
    }
}

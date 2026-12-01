package labs.lab5.outbound

import labs.outbound.persistence.Database
import java.sql.SQLException

/**
 * A dispute as Postgres has it now.
 *
 * @property id dispute id.
 * @property status current status.
 * @property version row version.
 * @property notes free text.
 */
data class DisputeRow(val id: Long, val status: String, val version: Int, val notes: String?)

/**
 * The two Postgres operations Lab 5 needs. Lab 2 defines the same update; drop this one when Lab 2 lands.
 *
 * @property database the pool.
 */
class DisputeStore(private val database: Database) {

    /**
     * Sets the status, bumps the version and writes a `dispute_events` row in one transaction.
     * Returns the new version, or null when the dispute does not exist.
     */
    suspend fun changeStatus(id: Long, status: String): Int? = database.query { connection ->
        connection.autoCommit = false
        try {
            val version = connection.prepareStatement(UPDATE).use { statement ->
                statement.setString(1, status)
                statement.setLong(2, id)
                statement.executeQuery().use { rows -> if (rows.next()) rows.getInt(1) else null }
            }
            if (version != null) {
                connection.prepareStatement(EVENT).use { statement ->
                    statement.setLong(1, id)
                    statement.setString(2, status)
                    statement.executeUpdate()
                }
            }
            connection.commit()
            version
        } catch (e: SQLException) {
            connection.rollback()
            throw e
        }
    }

    /**
     * Reads the live rows for [ids], in the order given; ids that no longer exist are dropped.
     */
    suspend fun findAll(ids: List<Long>): List<DisputeRow> {
        if (ids.isEmpty()) return emptyList()
        val rows = database.query { connection ->
            connection.prepareStatement(SELECT).use { statement ->
                statement.setArray(1, connection.createArrayOf("bigint", ids.toTypedArray()))
                statement.executeQuery().use { rs ->
                    buildList {
                        while (rs.next()) {
                            add(
                                DisputeRow(
                                    rs.getLong("id"),
                                    rs.getString("status"),
                                    rs.getInt("version"),
                                    rs.getString("notes"),
                                ),
                            )
                        }
                    }
                }
            }
        }
        val byId = rows.associateBy { it.id }
        return ids.mapNotNull { byId[it] }
    }

    private companion object {
        const val UPDATE =
            "UPDATE disputes SET status = ?, version = version + 1, updated_at = now() WHERE id = ? RETURNING version"
        const val EVENT = "INSERT INTO dispute_events (dispute_id, type, actor, payload) " +
            "VALUES (?, 'STATUS_CHANGED', 'api', jsonb_build_object('status', ?::text))"
        const val SELECT = "SELECT id, status, version, notes FROM disputes WHERE id = ANY(?)"
    }
}

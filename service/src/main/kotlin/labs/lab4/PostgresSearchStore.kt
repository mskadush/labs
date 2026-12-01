package labs.lab4

import labs.outbound.persistence.Database
import java.sql.Connection
import java.sql.ResultSet

private const val LIMIT_PARAM = 3

private const val ILIKE_SQL = "SELECT id, 0.0 AS rank, notes FROM disputes WHERE notes ILIKE ? LIMIT ?"

private const val FTS_SQL = """
    SELECT id, ts_rank(search, q) AS rank, coalesce(notes, '') AS notes
    FROM disputes, websearch_to_tsquery('english', ?) q
    WHERE search @@ q ORDER BY rank DESC LIMIT ?
"""

private const val MERCHANT_SQL = """
    SELECT id, name, similarity(name, ?) AS sim FROM merchants
    WHERE name % ? ORDER BY sim DESC LIMIT ?
"""

private const val STATUS_SQL = "UPDATE disputes SET status = ?, updated_at = now(), version = version + 1 WHERE id = ?"

/**
 * Plain JDBC over the shared pool; the SQL is the book's, with bound parameters.
 *
 * @property database the pool the queries run on.
 */
class PostgresSearchStore(private val database: Database) : SearchStore {

    override suspend fun searchNotes(q: String, mode: SearchMode, limit: Int): List<DisputeHit> =
        database.query { connection ->
            val sql = if (mode == SearchMode.ILIKE) ILIKE_SQL else FTS_SQL
            connection.prepareStatement(sql).use { statement ->
                statement.setString(1, if (mode == SearchMode.ILIKE) likePattern(q) else q)
                statement.setInt(2, limit)
                statement.executeQuery().use { rows ->
                    rows.collect { DisputeHit(it.getLong("id"), it.getDouble("rank"), it.getString("notes")) }
                }
            }
        }

    override suspend fun searchMerchants(q: String, limit: Int, threshold: Double?): List<MerchantHit> =
        database.query { connection ->
            if (threshold == null) {
                merchants(connection, q, limit)
            } else {
                // set_config(.., true) lasts for the transaction only, so the pooled connection stays clean.
                connection.autoCommit = false
                connection.prepareStatement("SELECT set_config('pg_trgm.similarity_threshold', ?, true)").use {
                    it.setString(1, threshold.toString())
                    it.execute()
                }
                merchants(connection, q, limit).also { connection.commit() }
            }
        }

    override suspend fun updateStatus(id: Long, status: String): Int = database.query { connection ->
        connection.prepareStatement(STATUS_SQL).use { statement ->
            statement.setString(1, status)
            statement.setLong(2, id)
            statement.executeUpdate()
        }
    }

    private fun merchants(connection: Connection, q: String, limit: Int): List<MerchantHit> =
        connection.prepareStatement(MERCHANT_SQL).use { statement ->
            statement.setString(1, q)
            statement.setString(2, q)
            statement.setInt(LIMIT_PARAM, limit)
            statement.executeQuery().use { rows ->
                rows.collect { MerchantHit(it.getLong("id"), it.getString("name"), it.getDouble("sim")) }
            }
        }

    private fun <T> ResultSet.collect(row: (ResultSet) -> T): List<T> = buildList {
        while (next()) add(row(this@collect))
    }
}

/**
 * Wraps [q] for ILIKE as `%q%`, escaping `\`, `%` and `_` so the user's text matches literally.
 */
fun likePattern(q: String): String = "%" + q.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%"

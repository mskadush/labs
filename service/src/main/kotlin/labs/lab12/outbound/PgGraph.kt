package labs.lab12.outbound

import labs.outbound.persistence.Database

private const val PARAM_EXCLUDE_SELF = 3
private const val PARAM_EXCLUDE_DIRECT = 4
private const val FOLLOWING = "SELECT followee_id FROM follows WHERE follower_id = ? ORDER BY followee_id LIMIT ?"

private const val REACH = """
WITH RECURSIVE walk(person, depth) AS (
  SELECT followee_id, 1 FROM follows WHERE follower_id = ?
  UNION
  SELECT f.followee_id, w.depth + 1 FROM walk w JOIN follows f ON f.follower_id = w.person WHERE w.depth < ?
)
SELECT count(DISTINCT person) FROM walk
WHERE person <> ? AND person NOT IN (SELECT followee_id FROM follows WHERE follower_id = ?)
"""

/**
 * The follow graph in Postgres: one hop by index, more hops by recursive CTE.
 *
 * @property database the main pool.
 */
class PgGraph(private val database: Database) {

    /**
     * Returns up to [limit] accounts [userId] follows.
     */
    suspend fun following(userId: Long, limit: Int): List<Long> = database.query { connection ->
        connection.prepareStatement(FOLLOWING).use { statement ->
            statement.setLong(1, userId)
            statement.setInt(2, limit)
            statement.executeQuery().use { rows ->
                generateSequence { if (rows.next()) rows.getLong(1) else null }.toList()
            }
        }
    }

    /**
     * Counts distinct people within [hops] follows, minus direct follows; throws on [timeoutSeconds].
     */
    suspend fun reach(userId: Long, hops: Int, timeoutSeconds: Int): Long = database.query { connection ->
        connection.prepareStatement(REACH).use { statement ->
            statement.queryTimeout = timeoutSeconds
            statement.setLong(1, userId)
            statement.setInt(2, hops)
            statement.setLong(PARAM_EXCLUDE_SELF, userId)
            statement.setLong(PARAM_EXCLUDE_DIRECT, userId)
            statement.executeQuery().use { rows ->
                rows.next()
                rows.getLong(1)
            }
        }
    }
}

package labs.lab12.outbound

import labs.outbound.persistence.Database
import java.sql.ResultSet

private const val PARAM_LIMIT = 3
private const val PAGE = "SELECT follower_id FROM follows WHERE followee_id = ? AND follower_id > ? " +
    "ORDER BY follower_id LIMIT ?"
private const val IS_CELEBRITY = "SELECT count(*) FROM celebrities WHERE user_id = ?"
private const val FOLLOWED_CELEBRITIES = "SELECT f.followee_id FROM follows f " +
    "JOIN celebrities c ON c.user_id = f.followee_id WHERE f.follower_id = ?"
private const val REFRESH = "INSERT INTO celebrities SELECT followee_id FROM follows " +
    "GROUP BY followee_id HAVING count(*) >= ?"

/**
 * Who follows whom, and which accounts count as celebrities, from Postgres.
 *
 * @property database the main pool.
 */
class Followers(private val database: Database) {

    /**
     * Returns the next [size] follower ids above [after], ascending (keyset paging over an index).
     */
    suspend fun page(authorId: Long, after: Long, size: Int): List<Long> = database.query { connection ->
        connection.prepareStatement(PAGE).use { statement ->
            statement.setLong(1, authorId)
            statement.setLong(2, after)
            statement.setInt(PARAM_LIMIT, size)
            statement.executeQuery().use { rows -> ids(rows) }
        }
    }

    /**
     * Whether [userId] is above the follower threshold of the last [refresh].
     */
    suspend fun isCelebrity(userId: Long): Boolean = database.query { connection ->
        connection.prepareStatement(IS_CELEBRITY).use { statement ->
            statement.setLong(1, userId)
            statement.executeQuery().use { rows -> rows.next() && rows.getLong(1) > 0 }
        }
    }

    /**
     * Returns the celebrities [userId] follows.
     */
    suspend fun celebritiesOf(userId: Long): List<Long> = database.query { connection ->
        connection.prepareStatement(FOLLOWED_CELEBRITIES).use { statement ->
            statement.setLong(1, userId)
            statement.executeQuery().use { rows -> ids(rows) }
        }
    }

    /**
     * Rebuilds the celebrity set from accounts with at least [threshold] followers; returns its size.
     */
    suspend fun refresh(threshold: Long): Int = database.query { connection ->
        connection.createStatement().use { it.executeUpdate("DELETE FROM celebrities") }
        connection.prepareStatement(REFRESH).use { statement ->
            statement.setLong(1, threshold)
            statement.executeUpdate()
        }
    }

    private fun ids(rows: ResultSet): List<Long> =
        generateSequence { if (rows.next()) rows.getLong(1) else null }.toList()
}

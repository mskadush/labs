package labs.lab7

import labs.outbound.persistence.Database
import java.sql.PreparedStatement

/**
 * Read queries against the Citus coordinator: one routes to a shard, one fans out to all.
 */
class CitusQueries(private val citus: Database) {

    /**
     * Newest dispute ids of one consumer; the WHERE names the shard key, so one shard answers.
     */
    suspend fun byConsumer(consumerId: Long): List<Long> = ids(BY_CONSUMER) { it.setLong(1, consumerId) }

    /**
     * The Lab 1 merchant query; merchant is not the shard key, so every shard answers.
     */
    suspend fun byMerchant(merchantId: Long, status: String): List<Long> = ids(BY_MERCHANT) {
        it.setLong(1, merchantId)
        it.setString(2, status)
    }

    private suspend fun ids(sql: String, bind: (PreparedStatement) -> Unit): List<Long> =
        citus.query { connection ->
            connection.prepareStatement(sql).use { statement ->
                bind(statement)
                statement.executeQuery().use { rows ->
                    buildList { while (rows.next()) add(rows.getLong(1)) }
                }
            }
        }

    private companion object {
        const val BY_CONSUMER = "SELECT id FROM disputes WHERE consumer_id = ? ORDER BY id DESC LIMIT 50"
        const val BY_MERCHANT = "SELECT id FROM disputes WHERE merchant_id = ? AND status = ? " +
            "ORDER BY created_at DESC LIMIT 20"
    }
}

package labs.lab7

import labs.outbound.persistence.Database
import java.sql.Connection
import kotlin.random.Random

/**
 * Dispute inserts on the single Postgres, each with an optional merchant counter update.
 *
 * Counter and insert share one transaction, which is what makes the hot row hurt.
 */
class HotRowStore(private val database: Database, private val random: Random = Random.Default) {

    /**
     * Inserts one dispute for [merchantId] and bumps the counter as [mode] says; returns the new id.
     */
    suspend fun insertDispute(merchantId: Long, mode: CounterMode): Long = database.query { connection ->
        connection.autoCommit = false
        val id = connection.prepareStatement(INSERT).use { statement ->
            statement.setLong(1, random.nextLong(1, SEEDED_TRANSACTIONS + 1))
            statement.setLong(2, random.nextLong(SEEDED_CONSUMERS))
            statement.setLong(MERCHANT_PARAM, merchantId)
            statement.executeQuery().use { rows -> rows.next().let { rows.getLong(1) } }
        }
        bump(connection, merchantId, mode)
        connection.commit()
        id
    }

    /**
     * Reads the merchant's open count the way [mode] stores it.
     */
    suspend fun openCount(merchantId: Long, mode: CounterMode): Long = database.query { connection ->
        val sql = if (mode == CounterMode.SLOTS) SUM_SLOTS else READ_SINGLE
        connection.prepareStatement(sql).use { statement ->
            statement.setLong(1, merchantId)
            statement.executeQuery().use { rows -> rows.next().let { rows.getLong(1) } }
        }
    }

    /**
     * Zeroes both counters so the next run starts clean.
     */
    suspend fun reset() = database.query { connection ->
        connection.createStatement().use { statement ->
            statement.execute("UPDATE merchant_stats SET open_count = 0 WHERE open_count <> 0")
            statement.execute("TRUNCATE merchant_stats_slots")
        }
    }

    private fun bump(connection: Connection, merchantId: Long, mode: CounterMode) {
        val sql = when (mode) {
            CounterMode.SINGLE -> BUMP_SINGLE
            CounterMode.SLOTS -> BUMP_SLOT
            CounterMode.NONE, CounterMode.ASYNC -> return
        }
        connection.prepareStatement(sql).use { statement ->
            statement.setLong(1, merchantId)
            if (mode == CounterMode.SLOTS) statement.setInt(2, random.nextInt(SLOT_COUNT))
            statement.executeUpdate()
        }
    }

    private companion object {
        const val SEEDED_TRANSACTIONS = 2_000_000L
        const val SEEDED_CONSUMERS = 200_000L
        const val SLOT_COUNT = 64
        const val MERCHANT_PARAM = 3
        const val INSERT = "INSERT INTO disputes (transaction_id, consumer_id, merchant_id, status, created_at, " +
            "updated_at) VALUES (?, ?, ?, 'OPEN', now(), now()) RETURNING id"
        const val BUMP_SINGLE = "UPDATE merchant_stats SET open_count = open_count + 1 WHERE merchant_id = ?"
        const val BUMP_SLOT = "INSERT INTO merchant_stats_slots (merchant_id, slot, n) VALUES (?, ?, 1) " +
            "ON CONFLICT (merchant_id, slot) DO UPDATE SET n = merchant_stats_slots.n + 1"
        const val READ_SINGLE = "SELECT open_count FROM merchant_stats WHERE merchant_id = ?"
        const val SUM_SLOTS = "SELECT coalesce(sum(n), 0) FROM merchant_stats_slots WHERE merchant_id = ?"
    }
}

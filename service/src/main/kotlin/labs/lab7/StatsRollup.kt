package labs.lab7

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import labs.outbound.persistence.Database
import java.sql.Connection
import java.sql.SQLException

/**
 * Counts new disputes outside the insert transaction, standing in for a topic consumer.
 *
 * A dispute that commits below the watermark after a read is missed; fine for a lab.
 */
class StatsRollup(private val database: Database, private val scope: CoroutineScope) {
    @Volatile
    private var job: Job? = null

    /**
     * Starts the loop from the current newest dispute; a running loop is left alone.
     */
    @Synchronized
    fun start() {
        if (job?.isActive == true) return
        job = scope.launch {
            var watermark = database.query { newestId(it) }
            while (isActive) {
                delay(INTERVAL_MS)
                try {
                    val newest = database.query { newestId(it) }
                    database.query { add(it, watermark, newest) }
                    watermark = newest
                } catch (_: SQLException) {
                    // The next tick retries the same range.
                }
            }
        }
    }

    /**
     * Stops the loop.
     */
    @Synchronized
    fun stop() {
        job?.cancel()
        job = null
    }

    private fun newestId(connection: Connection): Long =
        connection.createStatement().use { statement ->
            statement.executeQuery("SELECT coalesce(max(id), 0) FROM disputes").use { rows ->
                rows.next().let { rows.getLong(1) }
            }
        }

    private fun add(connection: Connection, from: Long, to: Long) {
        connection.prepareStatement(ADD).use { statement ->
            statement.setLong(1, from)
            statement.setLong(2, to)
            statement.executeUpdate()
        }
    }

    private companion object {
        const val INTERVAL_MS = 5_000L
        const val ADD = "UPDATE merchant_stats s SET open_count = s.open_count + d.c FROM " +
            "(SELECT merchant_id, count(*) AS c FROM disputes WHERE id > ? AND id <= ? GROUP BY merchant_id) d " +
            "WHERE s.merchant_id = d.merchant_id"
    }
}

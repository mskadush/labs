package labs.lab7

import io.micrometer.core.instrument.MeterRegistry
import io.micrometer.core.instrument.MultiGauge
import io.micrometer.core.instrument.Tags
import labs.outbound.persistence.Database

/**
 * Publishes `lab7_sessions_by_wait`, the book's pg_stat_activity wait query, as a gauge.
 */
class WaitSampler(private val database: Database, registry: MeterRegistry) {
    private val gauge = MultiGauge.builder("lab7_sessions_by_wait").register(registry)

    /**
     * Samples once; wait groups that vanished are dropped from the gauge.
     */
    suspend fun sample() {
        val rows = database.query { connection ->
            connection.createStatement().use { statement ->
                statement.executeQuery(WAITS).use { result ->
                    buildList {
                        while (result.next()) {
                            val type = result.getString(1)
                            val tags = Tags.of("wait_event_type", type, "wait_event", result.getString(2))
                            add(MultiGauge.Row.of(tags, result.getLong(COUNT_COLUMN)))
                        }
                    }
                }
            }
        }
        gauge.register(rows, true)
    }

    private companion object {
        const val COUNT_COLUMN = 3
        const val WAITS = "SELECT coalesce(wait_event_type, 'none'), coalesce(wait_event, 'none'), count(*) " +
            "FROM pg_stat_activity WHERE datname = 'disputes' AND pid <> pg_backend_pid() GROUP BY 1, 2"
    }
}

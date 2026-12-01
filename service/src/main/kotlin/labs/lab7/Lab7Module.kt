package labs.lab7

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import com.zaxxer.hikari.metrics.micrometer.MicrometerMetricsTrackerFactory
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationStopped
import io.ktor.server.routing.routing
import io.micrometer.core.instrument.MeterRegistry
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import labs.outbound.persistence.Database
import java.sql.SQLException

private const val SAMPLE_INTERVAL_MS = 2_000L

/**
 * Wires Lab 7 when `lab7.enabled` is true; otherwise it does nothing.
 *
 * The Citus pool starts lazily and has no Flyway; `ops/citus` builds that schema.
 */
fun Application.lab7Module(database: Database, registry: MeterRegistry) {
    val config = Lab7Config.from(environment.config) ?: return
    val citus = openCitus(config, registry)
    monitor.subscribe(ApplicationStopped) { citus.close() }
    val sampler = WaitSampler(database, registry)
    launch {
        while (isActive) {
            try {
                sampler.sample()
            } catch (_: SQLException) {
                // The database may be restarting; the next tick retries.
            }
            delay(SAMPLE_INTERVAL_MS)
        }
    }
    routing { lab7Routes(HotRowStore(database), StatsRollup(database, this@lab7Module), CitusQueries(citus)) }
}

private fun openCitus(config: Lab7Config, registry: MeterRegistry): Database = Database(
    HikariDataSource(
        HikariConfig().apply {
            poolName = "citus"
            jdbcUrl = config.citusUrl
            username = config.citusUser
            password = config.citusPassword
            maximumPoolSize = config.citusPoolSize
            initializationFailTimeout = -1
            metricsTrackerFactory = MicrometerMetricsTrackerFactory(registry)
        },
    ),
)

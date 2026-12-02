package labs.outbound.persistence

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import com.zaxxer.hikari.metrics.micrometer.MicrometerMetricsTrackerFactory
import io.micrometer.core.instrument.MeterRegistry
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import labs.config.DbConfig
import org.flywaydb.core.Flyway
import java.sql.Connection
import javax.sql.DataSource

/**
 * A Hikari pool with plain JDBC, run off the request thread.
 *
 * Pool metrics (`hikaricp_connections_active`, `hikaricp_connections_pending`) go to the Micrometer registry.
 *
 * @property pool the connection pool.
 * @property io the dispatcher blocking JDBC calls run on.
 * @property source where connections come from; the pool, or a wrapper of it that adds JDBC spans.
 */
class Database(
    private val pool: HikariDataSource,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val source: DataSource = pool,
) : AutoCloseable {

    /**
     * Runs [block] on a pooled connection, on the IO dispatcher.
     */
    suspend fun <T> query(block: (Connection) -> T): T = withContext(io) { source.connection.use(block) }

    override fun close() = pool.close()

    /**
     * Opens pools.
     */
    companion object {
        /**
         * Opens the pool, runs the Flyway migrations and returns the database.
         */
        fun connect(config: DbConfig, registry: MeterRegistry, wrap: (DataSource) -> DataSource = { it }): Database {
            val pool = HikariDataSource(
                HikariConfig().apply {
                    jdbcUrl = config.url
                    username = config.user
                    password = config.password
                    maximumPoolSize = config.poolSize
                    metricsTrackerFactory = MicrometerMetricsTrackerFactory(registry)
                },
            )
            Flyway
                .configure()
                .dataSource(pool)
                .load()
                .migrate()
            return Database(pool, source = wrap(pool))
        }
    }
}

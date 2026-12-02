package labs.lab11

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import com.zaxxer.hikari.metrics.micrometer.MicrometerMetricsTrackerFactory
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationStopped
import io.ktor.server.routing.routing
import io.micrometer.core.instrument.MeterRegistry
import kotlinx.coroutines.runBlocking
import labs.outbound.persistence.Database

/**
 * Opens the engine named by `lab11.engine` and mounts the Lab 11 routes on it.
 *
 * The pool is separate from the Lab 0 one, so Lab 0 keeps its Postgres while this one points at the engine under test.
 */
fun Application.installLab11(registry: MeterRegistry) {
    val store: DisputeStore = when (val config = StoreConfig.from(environment.config)) {
        is StoreConfig.Mongo -> runBlocking { MongoDisputeRepository.connect(config) }.also { mongo ->
            monitor.subscribe(ApplicationStopped) { mongo.close() }
        }

        is StoreConfig.Jdbc -> {
            val database = openJdbc(config, registry)
            monitor.subscribe(ApplicationStopped) { database.close() }
            val dialect = if (config.engine == Engine.MYSQL) SqlDialect.MYSQL else SqlDialect.POSTGRES
            runBlocking { applySchema(database, config.engine) }
            JdbcDisputeRepository(database, dialect)
        }
    }
    routing { lab11Routes(store) }
}

private fun openJdbc(config: StoreConfig.Jdbc, registry: MeterRegistry) = Database(
    HikariDataSource(
        HikariConfig().apply {
            poolName = "lab11"
            jdbcUrl = config.url
            username = config.user
            password = config.password
            maximumPoolSize = config.poolSize
            metricsTrackerFactory = MicrometerMetricsTrackerFactory(registry)
        },
    ),
)

/**
 * Runs the engine's `V1100` schema script once; every statement is `IF NOT EXISTS`, so reruns are harmless.
 *
 * Flyway is not used here: it would need one pinned module per engine, and a bulk-loaded table must not be touched.
 */
private suspend fun applySchema(database: Database, engine: Engine) {
    val folder = if (engine == Engine.MYSQL) "mysql" else "postgres"
    val script = checkNotNull(object {}.javaClass.getResourceAsStream("/db/lab11/$folder/V1100__disputes.sql")) {
        "schema script missing for $folder"
    }.use { it.readBytes().decodeToString() }
    database.query { connection ->
        connection.createStatement().use { statement ->
            val statements = script.split(";").map(String::trim).filter(String::isNotEmpty)
            statements.forEach(statement::execute)
        }
    }
}

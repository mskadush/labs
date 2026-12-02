package labs

import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationStopped
import io.ktor.server.netty.EngineMain
import io.ktor.server.routing.routing
import labs.config.DbConfig
import labs.inbound.http.metricsRoute
import labs.inbound.http.pingRoutes
import labs.lab14.healthRoutes
import labs.outbound.persistence.Database

/**
 * Starts Netty and reads `application.conf`, which names [module] as the one application module.
 */
fun main(args: Array<String>) = EngineMain.main(args)

/**
 * Wires metrics, the database pool and the routes by hand; there is no container.
 */
fun Application.module() {
    val registry = installMetrics()
    val healthFail = environment.config
        .property("lab14.healthFail")
        .getString()
        .toBoolean()
    val database = Database.connect(DbConfig.from(environment.config), registry)
    monitor.subscribe(ApplicationStopped) { database.close() }
    routing {
        pingRoutes(database)
        metricsRoute(registry)
        healthRoutes(healthFail)
    }
}

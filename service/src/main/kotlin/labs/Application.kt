package labs

import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationStopped
import io.ktor.server.netty.EngineMain
import io.ktor.server.routing.routing
import labs.config.DbConfig
import labs.inbound.http.metricsRoute
import labs.inbound.http.pingRoutes
import labs.lab12.installLab12
import labs.lab12.lab12Routes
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
    val telemetry = installLab12()
    val database = Database.connect(DbConfig.from(environment.config), registry, telemetry::wrap)
    monitor.subscribe(ApplicationStopped) { database.close() }
    routing {
        pingRoutes(database)
        metricsRoute(registry)
        lab12Routes(database)
    }
}

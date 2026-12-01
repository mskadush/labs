package labs.lab9

import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationStopped
import io.ktor.server.application.install
import io.ktor.server.routing.routing
import io.ktor.server.sse.SSE
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry
import labs.lab9.inbound.coreRoutes
import labs.lab9.inbound.gatewayRoutes
import labs.lab9.outbound.RedisStore

/**
 * Wires Lab 9 by role; with role `off` it does nothing.
 *
 * The same app is the core or a gateway, chosen by `-P:lab9.role` at start.
 */
fun Application.lab9(registry: PrometheusMeterRegistry) {
    val config = Lab9Config.from(environment.config)
    if (config.role == Lab9Role.OFF) return
    val redis = RedisStore(config.redisUrl)
    monitor.subscribe(ApplicationStopped) { redis.close() }
    when (config.role) {
        Lab9Role.GATEWAY -> {
            install(SSE)
            val gateway = Gateway(config, redis, registry, this)
            routing { gatewayRoutes(gateway) }
        }

        Lab9Role.CORE -> {
            val core = Core(config, redis, registry)
            routing { coreRoutes(core) }
        }

        Lab9Role.OFF -> Unit
    }
}

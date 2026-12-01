package labs.inbound.http

import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry

/**
 * The Prometheus scrape endpoint, `/metrics`.
 */
fun Route.metricsRoute(registry: PrometheusMeterRegistry) {
    get("/metrics") { call.respondText(registry.scrape()) }
}

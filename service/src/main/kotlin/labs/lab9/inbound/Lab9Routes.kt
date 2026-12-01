package labs.lab9.inbound

import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.server.sse.heartbeat
import io.ktor.server.sse.sse
import io.ktor.server.util.getOrFail
import io.ktor.sse.ServerSentEvent
import labs.lab9.Core
import labs.lab9.DisputeChanged
import labs.lab9.Gateway
import labs.lab9.Routing
import kotlin.time.Duration.Companion.seconds

/**
 * `GET /stream?consumerId=42` with an optional `Last-Event-ID` header, plus the replay switch.
 */
fun Route.gatewayRoutes(gateway: Gateway) {
    sse("/stream") {
        heartbeat {
            period = HEARTBEAT_SECONDS.seconds
            event = ServerSentEvent(comments = "keepalive")
        }
        val consumerId = call.request.queryParameters.getOrFail<Long>("consumerId")
        gateway.serve(consumerId, call.request.headers["Last-Event-ID"]) { send(it) }
    }
    put("/lab9/replay") {
        gateway.replayEnabled = call.request.queryParameters.getOrFail<Boolean>("enabled")
        call.respondText("replay=${gateway.replayEnabled}")
    }
}

/**
 * `POST /lab9/status` stands in for a dispute status change, and `PUT /lab9/routing` picks the routing mode.
 */
fun Route.coreRoutes(core: Core) {
    post("/lab9/status") {
        val parameters = call.request.queryParameters
        val event = DisputeChanged(parameters.getOrFail<Long>("disputeId"), parameters.getOrFail("status"))
        call.respondText(core.publish(parameters.getOrFail<Long>("consumerId"), event))
    }
    put("/lab9/routing") {
        val value = call.request.queryParameters.getOrFail("value")
        core.routing = enumValueOf<Routing>(value.uppercase())
        call.respondText("routing=${core.routing}")
    }
}

private const val HEARTBEAT_SECONDS = 10L

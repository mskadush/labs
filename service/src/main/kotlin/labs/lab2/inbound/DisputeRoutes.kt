package labs.lab2.inbound

import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.receiveText
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import labs.lab2.Dispute
import labs.lab2.DisputeService
import labs.lab2.StatusChange

/**
 * `GET /disputes/{id}` (header `X-Slow: <ms>` delays the cache put) and `POST /disputes/{id}/status`.
 */
fun Route.disputeRoutes(service: DisputeService) {
    get("/disputes/{id}") {
        val id = call.parameters["id"]?.toLongOrNull()
        val slow = call.request.headers["X-Slow"]?.toLongOrNull() ?: 0
        respondDispute(call, id?.let { service.get(it, slow) })
    }
    post("/disputes/{id}/status") {
        val id = call.parameters["id"]?.toLongOrNull()
        val change = Json.decodeFromString<StatusChange>(call.receiveText())
        respondDispute(call, id?.let { service.changeStatus(it, change.status) })
    }
}

private suspend fun respondDispute(call: ApplicationCall, dispute: Dispute?) {
    if (dispute == null) {
        call.respondText("not found", status = HttpStatusCode.NotFound)
    } else {
        call.respondText(Json.encodeToString(dispute), ContentType.Application.Json)
    }
}

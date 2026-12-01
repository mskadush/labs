package labs.lab1

import io.ktor.http.HttpStatusCode
import io.ktor.server.plugins.BadRequestException
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.RoutingContext
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import java.time.Instant

/**
 * Lab 1 routes: the merchant dispute list, and two writes that hit the one-open-dispute index.
 *
 * Rows are plain text, one `id,consumer,status,created_at` line each.
 */
fun Route.lab1Routes(store: DisputeStore) {
    get("/merchants/{merchantId}/disputes") {
        val params = call.request.queryParameters
        val rows = store.findForMerchant(
            merchantId = call.parameters["merchantId"]?.toLongOrNull() ?: throw BadRequestException("merchantId"),
            status = params["status"] ?: throw BadRequestException("status"),
            from = params["from"]?.let(Instant::parse) ?: throw BadRequestException("from"),
            to = params["to"]?.let(Instant::parse) ?: throw BadRequestException("to"),
        )
        call.respondText(rows.joinToString("\n") { "${it.id},${it.consumerId},${it.status},${it.createdAt}" })
    }
    route("/disputes") {
        post {
            val params = call.request.queryParameters
            val result = store.open(
                transactionId = params["transactionId"]?.toLongOrNull() ?: throw BadRequestException("transactionId"),
                consumerId = params["consumerId"]?.toLongOrNull() ?: throw BadRequestException("consumerId"),
                merchantId = params["merchantId"]?.toLongOrNull() ?: throw BadRequestException("merchantId"),
            )
            respondWrite(result, HttpStatusCode.Created)
        }
        post("/{id}/status") {
            val result = store.setStatus(
                id = call.parameters["id"]?.toLongOrNull() ?: throw BadRequestException("id"),
                status = call.request.queryParameters["status"] ?: throw BadRequestException("status"),
            )
            respondWrite(result, HttpStatusCode.OK)
        }
    }
}

private suspend fun RoutingContext.respondWrite(result: WriteResult, ok: HttpStatusCode) {
    when (result) {
        WriteResult.DONE -> call.respond(ok, "done")

        WriteResult.DUPLICATE_OPEN ->
            call.respond(HttpStatusCode.Conflict, "one_open_dispute: unique_violation 23505")

        WriteResult.NOT_FOUND -> call.respond(HttpStatusCode.NotFound, "no such dispute")
    }
}

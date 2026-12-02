package labs.lab11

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
 * Lab 11 routes: the Lab 1 merchant list, the one-open insert, and the Lab 2 read and status write.
 *
 * Rows are plain text, one `id,consumer,status,created_at` line each. Paths match the book's.
 */
fun Route.lab11Routes(store: DisputeStore) {
    get("/merchants/{merchantId}/disputes") {
        val params = call.request.queryParameters
        val rows = store.findForMerchant(
            merchantId = call.parameters["merchantId"]?.toLongOrNull() ?: throw BadRequestException("merchantId"),
            status = params["status"] ?: throw BadRequestException("status"),
            from = params["from"]?.let(Instant::parse) ?: throw BadRequestException("from"),
            to = params["to"]?.let(Instant::parse) ?: throw BadRequestException("to"),
        )
        call.respondText(rows.joinToString("\n") { it.line() })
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
        get("/{id}") {
            val id = call.parameters["id"]?.toLongOrNull() ?: throw BadRequestException("id")
            val row = store.get(id)
            if (row == null) call.respond(HttpStatusCode.NotFound, "no such dispute") else call.respondText(row.line())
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

private fun DisputeRow.line() = "$id,$consumerId,$status,$createdAt"

private suspend fun RoutingContext.respondWrite(result: WriteResult, ok: HttpStatusCode) {
    when (result) {
        WriteResult.DONE -> call.respond(ok, "done")

        WriteResult.DUPLICATE_OPEN -> call.respond(HttpStatusCode.Conflict, "one_open_dispute: duplicate")

        WriteResult.NOT_FOUND -> call.respond(HttpStatusCode.NotFound, "no such dispute")
    }
}

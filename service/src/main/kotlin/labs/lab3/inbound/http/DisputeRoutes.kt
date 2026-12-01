package labs.lab3.inbound.http

import io.ktor.http.HttpStatusCode
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.post
import labs.lab3.outbound.DisputeStore
import labs.lab3.outbound.DisputeStore.Outcome

/**
 * `POST /disputes?transactionId=`: 200 opened, 409 already open or unknown transaction.
 */
fun Route.disputeRoutes(store: DisputeStore) {
    post("/disputes") {
        val transactionId = call.parameters["transactionId"]?.toLongOrNull()
        if (transactionId == null) {
            call.respondText("transactionId is required", status = HttpStatusCode.BadRequest)
            return@post
        }
        when (store.open(transactionId)) {
            Outcome.OPENED -> call.respondText("opened")
            Outcome.DUPLICATE -> call.respondText("already open", status = HttpStatusCode.Conflict)
            Outcome.UNKNOWN_TRANSACTION -> call.respondText("unknown transaction", status = HttpStatusCode.Conflict)
        }
    }
}

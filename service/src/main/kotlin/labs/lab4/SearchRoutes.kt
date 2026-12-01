package labs.lab4

import io.ktor.http.ContentType
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.util.getOrFail
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private const val NOTES_LIMIT = 20
private const val MERCHANT_LIMIT = 10

/**
 * Lab 4 endpoints: `/disputes/search`, `/merchants/search` and the status update the write-cost load drives.
 *
 * `mode=ilike` is the naive scan; the default `fts` needs the `search` column from `load/lab4/02-fts.sql`.
 */
fun Route.searchRoutes(store: SearchStore) {
    get("/disputes/search") {
        val q = call.request.queryParameters.getOrFail("q")
        val mode = if (call.request.queryParameters["mode"] == "ilike") SearchMode.ILIKE else SearchMode.FTS
        val hits = store.searchNotes(q, mode, NOTES_LIMIT)
        call.respondText(Json.encodeToString(hits), ContentType.Application.Json)
    }
    get("/merchants/search") {
        val q = call.request.queryParameters.getOrFail("q")
        val threshold = call.request.queryParameters["threshold"]?.toDoubleOrNull()
        val hits = store.searchMerchants(q, MERCHANT_LIMIT, threshold)
        call.respondText(Json.encodeToString(hits), ContentType.Application.Json)
    }
    post("/lab4/disputes/{id}/status") {
        val id = call.parameters.getOrFail<Long>("id")
        val status = call.request.queryParameters.getOrFail("to")
        call.respondText("updated ${store.updateStatus(id, status)}")
    }
}

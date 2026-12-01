package labs.lab7

import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post

private const val HOT_MERCHANT = 1L

/**
 * Lab 7 endpoints: Citus read routes, hot-row inserts and the counter controls.
 */
fun Route.lab7Routes(store: HotRowStore, rollup: StatsRollup, citus: CitusQueries) {
    get("/lab7/consumers/{id}/disputes") {
        val id = call.longParam("id") ?: return@get call.respond(HttpStatusCode.BadRequest)
        call.respondText(citus.byConsumer(id).joinToString(","))
    }
    get("/lab7/merchants/{id}/disputes") {
        val id = call.longParam("id") ?: return@get call.respond(HttpStatusCode.BadRequest)
        val status = call.request.queryParameters["status"] ?: "OPEN"
        call.respondText(citus.byMerchant(id, status).joinToString(","))
    }
    post("/lab7/disputes") {
        val merchant = call.longParam("merchant") ?: HOT_MERCHANT
        val mode = call.mode() ?: return@post call.respond(HttpStatusCode.BadRequest)
        call.respondText(store.insertDispute(merchant, mode).toString())
    }
    get("/lab7/merchants/{id}/stats") {
        val id = call.longParam("id") ?: return@get call.respond(HttpStatusCode.BadRequest)
        val mode = call.mode() ?: return@get call.respond(HttpStatusCode.BadRequest)
        call.respondText(store.openCount(id, mode).toString())
    }
    post("/lab7/rollup/start") { rollup.start().also { call.respondText("started") } }
    post("/lab7/rollup/stop") { rollup.stop().also { call.respondText("stopped") } }
    post("/lab7/stats/reset") { store.reset().also { call.respondText("reset") } }
}

private fun ApplicationCall.longParam(name: String): Long? =
    (parameters[name] ?: request.queryParameters[name])?.toLongOrNull()

private fun ApplicationCall.mode(): CounterMode? = CounterMode.parse(request.queryParameters["mode"] ?: "none")

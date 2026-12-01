package labs.lab5.inbound

import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.receiveText
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import labs.lab5.outbound.DisputeStore
import labs.lab5.outbound.EsClient
import labs.lab5.outbound.EsSink

private const val SEARCH_SIZE = 20
private val STATUSES = setOf("OPEN", "WITH_MERCHANT", "RESOLVED", "CLOSED")

/**
 * Lab 5 endpoints: the status update the load drives, the search that Elasticsearch answers with ids only,
 * and the sink's pause and resume (the stand-in for Connect's `PUT /connectors/es-disputes/pause`).
 */
fun Route.lab5Routes(store: DisputeStore, es: EsClient, sink: EsSink?) {
    post("/disputes/{id}/status") {
        val id = call.parameters["id"]?.toLongOrNull()
        val payload = Json.parseToJsonElement(call.receiveText()).jsonObject
        val status = payload["status"]?.jsonPrimitive?.content
        if (id == null || status == null || status !in STATUSES) {
            call.respondText("bad request", status = HttpStatusCode.BadRequest)
            return@post
        }
        val version = store.changeStatus(id, status)
        if (version == null) {
            call.respondText("no such dispute", status = HttpStatusCode.Conflict)
        } else {
            val body = buildJsonObject {
                put("id", id)
                put("status", status)
                put("version", version)
            }
            call.respondText(body.toString(), ContentType.Application.Json)
        }
    }
    // ES finds the ids, Postgres supplies the live status, so a stale index never shows a wrong status.
    get("/disputes/search-es") {
        val query = call.request.queryParameters["q"].orEmpty()
        val rows = store.findAll(es.searchIds(query, SEARCH_SIZE))
        val body = buildJsonArray {
            rows.forEach { row ->
                add(
                    buildJsonObject {
                        put("id", row.id)
                        put("status", row.status)
                        put("version", row.version)
                        put("notes", row.notes)
                    },
                )
            }
        }
        call.respondText(body.toString(), ContentType.Application.Json)
    }
    get("/lab5/sink") { call.respondSink(sink) }
    put("/lab5/sink/pause") {
        sink?.pause()
        call.respondSink(sink)
    }
    put("/lab5/sink/resume") {
        sink?.resume()
        call.respondSink(sink)
    }
}

private suspend fun ApplicationCall.respondSink(sink: EsSink?) {
    if (sink == null) {
        respondText("sink disabled: start the service with LAB5_ENABLED=true", status = HttpStatusCode.Conflict)
    } else {
        val body = buildJsonObject { put("paused", sink.paused) }
        respondText(body.toString(), ContentType.Application.Json)
    }
}

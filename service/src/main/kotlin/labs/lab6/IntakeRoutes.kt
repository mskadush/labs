package labs.lab6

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
import java.util.UUID

private val json = Json { ignoreUnknownKeys = true }

/**
 * The lab 6 endpoints: sync baseline, 202 intake, status poll and a load-script sample.
 *
 * Bodies are encoded by hand so this lab installs no shared plugin.
 */
fun Route.intakeRoutes(intake: IntakeService, writer: DisputeWriter) {
    post("/disputes/sync") {
        val request = runCatching { json.decodeFromString<NewDispute>(call.receiveText()) }.getOrNull()
        if (request == null) return@post call.respondJson(HttpStatusCode.BadRequest, IntakeStatus("INVALID"))
        val result = writer.openSync(request)
        if (result is WriteResult.Rejected) {
            call.respondJson(HttpStatusCode.Conflict, IntakeStatus("REJECTED", reason = result.reason))
        } else {
            call.respondJson(HttpStatusCode.Created, IntakeStatus("OPENED", result.disputeIdOrNull()))
        }
    }
    post("/disputes") {
        val key = call.request.headers["Idempotency-Key"]
        val request = runCatching { json.decodeFromString<NewDispute>(call.receiveText()) }.getOrNull()
        if (key.isNullOrBlank() || request == null) {
            return@post call.respondJson(HttpStatusCode.BadRequest, IntakeStatus("INVALID"))
        }
        call.respondJson(HttpStatusCode.Accepted, Accepted(intake.accept(key, request).toString()))
    }
    get("/intake/{ref}") {
        val ref = runCatching { UUID.fromString(call.parameters["ref"]) }.getOrNull()
        val status = ref?.let { intake.status(it) }
        if (status == null) call.respondJson(HttpStatusCode.NotFound, IntakeStatus("UNKNOWN"))
        else call.respondJson(HttpStatusCode.OK, status)
    }
    get("/lab6/sample") {
        val requested = call.request.queryParameters["n"]?.toIntOrNull()
        val limit = requested?.coerceIn(1, SAMPLE_MAX) ?: SAMPLE_DEFAULT
        call.respondText(json.encodeToString(writer.sample(limit)), ContentType.Application.Json)
    }
}

private suspend inline fun <reified T> ApplicationCall.respondJson(status: HttpStatusCode, body: T) =
    respondText(json.encodeToString(body), ContentType.Application.Json, status)

private const val SAMPLE_MAX = 100_000
private const val SAMPLE_DEFAULT = 1_000

private fun WriteResult.disputeIdOrNull(): Long? = when (this) {
    is WriteResult.Opened -> disputeId
    is WriteResult.Redelivered -> disputeId
    is WriteResult.Rejected -> null
}

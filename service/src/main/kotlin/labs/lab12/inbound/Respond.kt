package labs.lab12.inbound

import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.response.respondText
import kotlinx.serialization.json.JsonObject

/**
 * Sends [body] as JSON.
 */
suspend fun ApplicationCall.respondJson(body: JsonObject) =
    respondText(body.toString(), ContentType.Application.Json)

/**
 * Sends a 400 naming the bad parameter.
 */
suspend fun ApplicationCall.respondBad(message: String) = respondText(message, status = HttpStatusCode.BadRequest)

/**
 * Reads a long query parameter, or [default] when it is absent.
 */
fun ApplicationCall.long(name: String, default: Long): Long = request.queryParameters[name]?.toLongOrNull() ?: default

/**
 * Reads an int query parameter, or [default] when it is absent.
 */
fun ApplicationCall.int(name: String, default: Int): Int = request.queryParameters[name]?.toIntOrNull() ?: default

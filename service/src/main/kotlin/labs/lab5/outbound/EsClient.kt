package labs.lab5.outbound

import io.ktor.client.HttpClient
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/**
 * Elasticsearch refused part of a bulk request.
 */
class EsRejectedException(message: String) : Exception(message)

/**
 * Elasticsearch over its REST API: no client library, as the book says.
 *
 * @property http the Ktor client.
 * @property baseUrl Elasticsearch base URL.
 * @property index the disputes index.
 */
class EsClient(private val http: HttpClient, private val baseUrl: String, val index: String) {

    /**
     * Sends a `_bulk` body; throws [EsRejectedException] on any failed item except a delete of a missing document.
     */
    suspend fun bulk(body: String) {
        val response = http.post("$baseUrl/_bulk") {
            contentType(NDJSON)
            setBody(body)
        }
        val result = Json.parseToJsonElement(response.bodyAsText()).jsonObject
        if (result["errors"]?.jsonPrimitive?.content != "true") return
        val failed = result.getValue("items")
            .jsonArray
            .map { it.jsonObject.entries.first() }
            .filterNot { (verb, item) -> verb == "delete" && item.status() == HttpStatusCode.NotFound.value }
            .filter { (_, item) -> item.status() >= HttpStatusCode.BadRequest.value }
        if (failed.isNotEmpty()) throw EsRejectedException("bulk item failed: " + failed.first().value)
    }

    /**
     * Returns the ids of the disputes whose notes match [query]; an index that does not exist yet matches nothing.
     */
    suspend fun searchIds(query: String, size: Int): List<Long> {
        val request = buildJsonObject {
            put("size", size)
            put("_source", false)
            putJsonObject("query") { putJsonObject("match") { put("notes", query) } }
        }
        val response = http.post("$baseUrl/$index/_search") {
            contentType(ContentType.Application.Json)
            setBody(request.toString())
        }
        if (response.status == HttpStatusCode.NotFound) return emptyList()
        val hits = Json.parseToJsonElement(response.bodyAsText())
            .jsonObject
            .getValue("hits")
            .jsonObject
        return hits.getValue("hits")
            .jsonArray
            .map { it.jsonObject.getValue("_id").jsonPrimitive.content.toLong() }
    }

    private fun JsonElement.status(): Int = jsonObject.getValue("status").jsonPrimitive.int

    private companion object {
        val NDJSON = ContentType("application", "x-ndjson")
    }
}

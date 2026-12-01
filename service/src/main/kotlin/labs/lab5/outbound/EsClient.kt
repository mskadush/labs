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
        val items = result.getValue("items").jsonArray.map { it.jsonObject.entries.first() }
        val failed = items.filter { (verb, item) -> isFailure(verb, item.status()) }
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
        val root = Json.parseToJsonElement(response.bodyAsText()).jsonObject
        val outer = root.getValue("hits").jsonObject
        val hits = outer.getValue("hits").jsonArray
        val ids = hits.map { it.jsonObject.getValue("_id") }
        return ids.map { it.jsonPrimitive.content.toLong() }
    }

    private fun isFailure(verb: String, status: Int): Boolean {
        val missingDelete = verb == "delete" && status == HttpStatusCode.NotFound.value
        return status >= HttpStatusCode.BadRequest.value && !missingDelete
    }

    private fun JsonElement.status(): Int = jsonObject.getValue("status").jsonPrimitive.int

    private companion object {
        val NDJSON = ContentType("application", "x-ndjson")
    }
}

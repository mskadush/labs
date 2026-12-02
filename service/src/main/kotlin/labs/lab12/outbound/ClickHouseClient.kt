package labs.lab12.outbound

import io.ktor.client.HttpClient
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * ClickHouse refused a query.
 */
class ClickHouseRejectedException(message: String) : Exception(message)

/**
 * Parses the `data` rows of a ClickHouse `FORMAT JSON` reply.
 */
fun parseRows(text: String): List<JsonObject> =
    Json.parseToJsonElement(text).jsonObject.getValue("data").jsonArray.map { it.jsonObject }

/**
 * Reads a one-row, one-column reply as a number; ClickHouse quotes 64-bit integers.
 */
fun List<JsonObject>.scalarLong(): Long = single().values.single().jsonPrimitive.content.toLong()

/**
 * ClickHouse over its HTTP interface: no client library.
 *
 * @property http the Ktor client.
 * @property baseUrl ClickHouse HTTP base URL.
 */
class ClickHouseClient(private val http: HttpClient, private val baseUrl: String) {

    /**
     * Runs [sql] and returns its rows; throws [ClickHouseRejectedException] on a non-2xx reply.
     */
    suspend fun rows(sql: String): List<JsonObject> {
        val response = http.post("$baseUrl/") {
            parameter("default_format", "JSON")
            setBody(sql)
        }
        val text = response.bodyAsText()
        if (!response.status.isSuccess()) throw ClickHouseRejectedException(text)
        return parseRows(text)
    }

    /**
     * Runs a query returning one number.
     */
    suspend fun scalar(sql: String): Long = rows(sql).scalarLong()
}

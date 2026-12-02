package labs.lab12.outbound

import io.ktor.client.HttpClient
import io.ktor.client.request.header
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
fun parseRows(text: String): List<JsonObject> {
    val root = Json.parseToJsonElement(text).jsonObject
    val data = root.getValue("data").jsonArray
    return data.map { it.jsonObject }
}

/**
 * Reads a one-row, one-column reply as a number; ClickHouse quotes 64-bit integers.
 */
fun List<JsonObject>.scalarLong(): Long {
    val cell = single().values.single()
    return cell.jsonPrimitive.content.toLong()
}

/**
 * ClickHouse over its HTTP interface: no client library.
 *
 * @property http the Ktor client.
 * @property baseUrl ClickHouse HTTP base URL.
 * @property user ClickHouse user, sent as a header.
 * @property password ClickHouse password, sent as a header.
 */
class ClickHouseClient(
    private val http: HttpClient,
    private val baseUrl: String,
    private val user: String,
    private val password: String,
) {

    /**
     * Runs [sql] and returns its rows; throws [ClickHouseRejectedException] on a non-2xx reply.
     */
    suspend fun rows(sql: String): List<JsonObject> {
        val response = http.post("$baseUrl/") {
            header("X-ClickHouse-User", user)
            header("X-ClickHouse-Key", password)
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

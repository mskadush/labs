package labs.lab12.inbound

import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import labs.lab12.outbound.Lab12Metrics
import labs.lab12.outbound.Neo4jGraph
import labs.lab12.outbound.PgGraph
import org.neo4j.driver.exceptions.Neo4jException
import java.sql.SQLException

private const val DEFAULT_TIMEOUT_SECONDS = 60
private const val DEFAULT_LIMIT = 100
private const val MAX_HOPS = 3
private const val QUERY_CANCELED = "57014"

/**
 * Lab 12d: one hop from Postgres, and 1 to 3 hops from either store. A query that hits [DEFAULT_TIMEOUT_SECONDS]
 * (or `timeout`) answers `timedOut: true` rather than an error, so the blow-up is a result you can chart.
 */
fun Route.graphRoutes(pg: PgGraph, neo4j: Neo4jGraph, metrics: Lab12Metrics) {
    get("/lab12/d/hop1/{user}") {
        val user = call.parameters["user"]?.toLongOrNull() ?: return@get call.respondBad("user must be a number")
        val timed = metrics.timed("d", "pg-hop1") { pg.following(user, call.int("limit", DEFAULT_LIMIT)) }
        call.respondJson(
            buildJsonObject {
                put("following", buildJsonArray { timed.value.forEach { add(it) } })
                put("millis", timed.millis)
            },
        )
    }
    get("/lab12/d/reach/{user}") {
        val user = call.parameters["user"]?.toLongOrNull() ?: return@get call.respondBad("user must be a number")
        val hops = call.int("hops", MAX_HOPS)
        val store = call.request.queryParameters["store"]
        val timeout = call.int("timeout", DEFAULT_TIMEOUT_SECONDS)
        if (hops !in 1..MAX_HOPS || store !in setOf("pg", "neo4j")) {
            return@get call.respondBad("hops 1..3 and store pg or neo4j")
        }
        val variant = "$store-hops$hops"
        val outcome = metrics.timed("d", variant) {
            try {
                if (store == "pg") pg.reach(user, hops, timeout) else neo4j.reach(user, hops, timeout.toLong())
            } catch (e: SQLException) {
                if (e.sqlState == QUERY_CANCELED) -1L else throw e
            } catch (e: Neo4jException) {
                if (e.code().contains("TimedOut")) -1L else throw e
            }
        }
        call.respondJson(
            buildJsonObject {
                put("store", store)
                put("hops", hops)
                put("reach", outcome.value)
                put("timedOut", outcome.value < 0)
                put("millis", outcome.millis)
            },
        )
    }
}

package labs.lab12.inbound

import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import labs.lab12.outbound.Lab12Metrics
import labs.lab12.outbound.VectorMode
import labs.lab12.outbound.VectorStore
import labs.lab12.outbound.recall
import kotlin.random.Random

private const val DEFAULT_K = 20
private const val DEFAULT_EF = 40
private const val DEFAULT_PROBES = 10
private const val DEFAULT_QUERIES = 20
private const val DEFAULT_POSTS = 1_000_000L

private fun String?.vectorMode(): VectorMode? =
    VectorMode.entries.firstOrNull { it.name.equals(this, ignoreCase = true) }

/**
 * Lab 12f: index builds and recall runs. Recall is the share of the exact top k the chosen mode also returns.
 * `ef` tunes HNSW and `probes` tunes IVFFlat; the same query posts are used for both sides of a run.
 */
fun Route.vectorRoutes(store: VectorStore, metrics: Lab12Metrics) {
    post("/lab12/f/index") {
        val mode = call.request.queryParameters["mode"].vectorMode() ?: return@post call.respondBad("bad mode")
        val built = metrics.timed("f", "build-${mode.name.lowercase()}") { store.buildIndex(mode) }
        call.respondJson(
            buildJsonObject {
                put("mode", mode.name)
                put("buildMillis", built.millis)
            },
        )
    }
    get("/lab12/f/recall") {
        val mode = call.request.queryParameters["mode"].vectorMode() ?: return@get call.respondBad("bad mode")
        val k = call.int("k", DEFAULT_K)
        val ef = call.int("ef", DEFAULT_EF)
        val probes = call.int("probes", DEFAULT_PROBES)
        val posts = call.long("posts", DEFAULT_POSTS)
        var exactMillis = 0L
        var approxMillis = 0L
        var recallSum = 0.0
        val queries = call.int("queries", DEFAULT_QUERIES)
        repeat(queries) {
            val query = Random.nextLong(1, posts + 1)
            val exact = metrics.timed("f", "exact") { store.nearest(query, k, VectorMode.EXACT, ef, probes) }
            val approx = metrics.timed("f", mode.name.lowercase()) { store.nearest(query, k, mode, ef, probes) }
            exactMillis += exact.millis
            approxMillis += approx.millis
            recallSum += recall(exact.value, approx.value)
        }
        call.respondJson(
            buildJsonObject {
                put("mode", mode.name)
                put("queries", queries)
                put("recall", recallSum / queries)
                put("avgExactMillis", exactMillis.toDouble() / queries)
                put("avgModeMillis", approxMillis.toDouble() / queries)
            },
        )
    }
}

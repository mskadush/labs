package labs.lab12.inbound

import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import labs.lab12.outbound.FeedMode
import labs.lab12.outbound.FeedService
import labs.lab12.outbound.Followers

private const val DEFAULT_LIMIT = 20
private const val DEFAULT_THRESHOLD = 100_000L

private fun String?.feedMode(): FeedMode? = when (this) {
    null, "fanout" -> FeedMode.FANOUT
    "hybrid" -> FeedMode.HYBRID
    else -> null
}

/**
 * Lab 12e: posting with fan-out on write or the hybrid, reading a feed, and the celebrity set the hybrid uses.
 * `maxRows` bounds a post's timeline writes so the celebrity trial can be cut short.
 */
fun Route.feedRoutes(feed: FeedService, followers: Followers) {
    post("/lab12/e/post/{author}") {
        val author = call.parameters["author"]?.toLongOrNull() ?: return@post call.respondBad("bad author")
        val mode = call.request.queryParameters["mode"].feedMode() ?: return@post call.respondBad("bad mode")
        val result = feed.post(author, mode, call.long("maxRows", Long.MAX_VALUE))
        call.respondJson(
            buildJsonObject {
                put("fannedOut", result.fannedOut)
                put("rows", result.rows)
                put("millis", result.millis)
            },
        )
    }
    get("/lab12/e/feed/{user}") {
        val user = call.parameters["user"]?.toLongOrNull() ?: return@get call.respondBad("user must be a number")
        val mode = call.request.queryParameters["mode"].feedMode() ?: return@get call.respondBad("bad mode")
        val entries = feed.read(user, mode, call.int("limit", DEFAULT_LIMIT))
        call.respondJson(
            buildJsonObject {
                put(
                    "posts",
                    buildJsonArray {
                        entries.forEach { entry ->
                            add(
                                buildJsonObject {
                                    put("postId", entry.postId.toString())
                                    put("authorId", entry.authorId)
                                    put("postedAt", entry.postedAt.toString())
                                },
                            )
                        }
                    },
                )
            },
        )
    }
    post("/lab12/e/celebrities/refresh") {
        val count = followers.refresh(call.long("threshold", DEFAULT_THRESHOLD))
        call.respondJson(buildJsonObject { put("celebrities", count) })
    }
}

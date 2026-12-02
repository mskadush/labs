package labs.lab12.outbound

import com.datastax.oss.driver.api.core.uuid.Uuids
import io.micrometer.core.instrument.MeterRegistry
import io.micrometer.core.instrument.Timer
import java.util.UUID
import java.util.concurrent.TimeUnit

private const val PAGE_SIZE = 5000

/**
 * How a post reaches readers.
 */
enum class FeedMode {
    /**
     * Every post is written to every follower's timeline.
     */
    FANOUT,

    /**
     * Celebrity posts are stored once and merged in at read time.
     */
    HYBRID,
}

/**
 * What a post cost.
 *
 * @property fannedOut whether timeline rows were written.
 * @property rows timeline rows written.
 * @property millis time until the last follower's row was written.
 */
data class PostResult(val fannedOut: Boolean, val rows: Long, val millis: Long)

/**
 * Posting and reading feeds over Postgres followers and Scylla timelines.
 *
 * @property followers the follow graph.
 * @property feed the timeline store.
 * @property registry receives `lab12_feed_rows_written_total` and `lab12_fanout_seconds`.
 */
class FeedService(
    private val followers: Followers,
    private val feed: ScyllaFeed,
    private val registry: MeterRegistry,
) {

    /**
     * Posts as [authorId]; stops after [maxRows] timeline rows so a trial run stays bounded.
     */
    suspend fun post(authorId: Long, mode: FeedMode, maxRows: Long): PostResult {
        val postedAt = Uuids.timeBased()
        val postId = UUID.randomUUID()
        val start = System.nanoTime()
        if (mode == FeedMode.HYBRID && followers.isCelebrity(authorId)) {
            feed.saveAuthorPost(authorId, postedAt, postId)
            return PostResult(false, 0, millisSince(start))
        }
        val rows = writeTimelines(authorId, postedAt, postId, maxRows)
        val elapsed = System.nanoTime() - start
        Timer.builder("lab12.fanout").register(registry).record(elapsed, TimeUnit.NANOSECONDS)
        return PostResult(true, rows, TimeUnit.NANOSECONDS.toMillis(elapsed))
    }

    /**
     * Reads a feed newest-first; in [FeedMode.HYBRID] it merges the followed celebrities' recent posts.
     */
    suspend fun read(userId: Long, mode: FeedMode, limit: Int): List<FeedEntry> {
        val own = feed.timeline(userId, limit)
        if (mode == FeedMode.FANOUT) return own
        val celebrities = followers.celebritiesOf(userId).map { feed.authorPosts(it, limit) }
        return mergeFeeds(listOf(own) + celebrities, limit)
    }

    private suspend fun writeTimelines(authorId: Long, postedAt: UUID, postId: UUID, maxRows: Long): Long {
        val written = registry.counter("lab12.feed.rows.written")
        var after = 0L
        var total = 0L
        while (total < maxRows) {
            val page = followers.page(authorId, after, minOf(PAGE_SIZE.toLong(), maxRows - total).toInt())
            if (page.isEmpty()) break
            feed.fanOut(page, postedAt, postId, authorId)
            written.increment(page.size.toDouble())
            after = page.last()
            total += page.size
        }
        return total
    }

    private fun millisSince(start: Long): Long = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start)
}

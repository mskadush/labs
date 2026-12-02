package labs.lab12.outbound

import java.util.UUID

/**
 * One post in a feed.
 *
 * @property postedAt time-based UUID; its timestamp orders the feed.
 * @property postId the post.
 * @property authorId who wrote it.
 */
data class FeedEntry(val postedAt: UUID, val postId: UUID, val authorId: Long)

/**
 * Merges newest-first lists into one newest-first list of at most [limit] entries.
 */
fun mergeFeeds(lists: List<List<FeedEntry>>, limit: Int): List<FeedEntry> =
    lists.flatten().sortedByDescending { it.postedAt.timestamp() }.take(limit)

package labs.lab12.outbound

import com.datastax.oss.driver.api.core.CqlSession
import com.datastax.oss.driver.api.core.cql.BoundStatement
import com.datastax.oss.driver.api.core.cql.Row
import com.datastax.oss.driver.api.core.cql.SimpleStatement
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.future.await
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import labs.lab12.config.Lab12Config
import java.net.InetSocketAddress
import java.util.UUID

private const val MAX_IN_FLIGHT = 512

private val SCHEMA = listOf(
    "CREATE KEYSPACE IF NOT EXISTS feed WITH replication = " +
        "{'class': 'NetworkTopologyStrategy', 'replication_factor': 1}",
    "CREATE TABLE IF NOT EXISTS feed.timeline (user_id bigint, posted_at timeuuid, post_id uuid, " +
        "author_id bigint, PRIMARY KEY ((user_id), posted_at)) WITH CLUSTERING ORDER BY (posted_at DESC)",
    "CREATE TABLE IF NOT EXISTS feed.author_posts (author_id bigint, posted_at timeuuid, post_id uuid, " +
        "PRIMARY KEY ((author_id), posted_at)) WITH CLUSTERING ORDER BY (posted_at DESC)",
)

private const val INSERT_TIMELINE =
    "INSERT INTO feed.timeline (user_id, posted_at, post_id, author_id) VALUES (?, ?, ?, ?)"
private const val INSERT_AUTHOR = "INSERT INTO feed.author_posts (author_id, posted_at, post_id) VALUES (?, ?, ?)"
private const val SELECT_TIMELINE = "SELECT posted_at, post_id, author_id FROM feed.timeline WHERE user_id = ? LIMIT ?"
private const val SELECT_AUTHOR = "SELECT posted_at, post_id FROM feed.author_posts WHERE author_id = ? LIMIT ?"

/**
 * Feed storage in ScyllaDB through the DataStax driver; every call awaits the driver's async API.
 *
 * The session opens on first use, so the service starts without Scylla running.
 *
 * @property config supplies the contact point and datacenter.
 * @property io the dispatcher the blocking connect runs on.
 */
class ScyllaFeed(
    private val config: Lab12Config,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : AutoCloseable {
    private val mutex = Mutex()
    private var open: CqlSession? = null

    /**
     * Writes one timeline row per user for the same post; at most 512 writes are in flight.
     */
    suspend fun fanOut(userIds: List<Long>, postedAt: UUID, postId: UUID, authorId: Long) {
        val session = session()
        val insert = session.prepareAsync(SimpleStatement.newInstance(INSERT_TIMELINE)).await()
        val gate = Semaphore(MAX_IN_FLIGHT)
        coroutineScope {
            userIds.forEach { userId ->
                launch {
                    gate.withPermit { session.executeAsync(insert.bind(userId, postedAt, postId, authorId)).await() }
                }
            }
        }
    }

    /**
     * Stores a post under its author, for readers that merge celebrity posts in at read time.
     */
    suspend fun saveAuthorPost(authorId: Long, postedAt: UUID, postId: UUID) {
        val session = session()
        val insert = session.prepareAsync(SimpleStatement.newInstance(INSERT_AUTHOR)).await()
        session.executeAsync(insert.bind(authorId, postedAt, postId)).await()
    }

    /**
     * Reads the newest [limit] rows of one user's timeline: one partition, already sorted.
     */
    suspend fun timeline(userId: Long, limit: Int): List<FeedEntry> =
        read(SELECT_TIMELINE, userId, limit) { FeedEntry(it.uuid(0), it.uuid(1), it.getLong(2)) }

    /**
     * Reads the newest [limit] posts of one author.
     */
    suspend fun authorPosts(authorId: Long, limit: Int): List<FeedEntry> =
        read(SELECT_AUTHOR, authorId, limit) { FeedEntry(it.uuid(0), it.uuid(1), authorId) }

    private suspend fun read(cql: String, key: Long, limit: Int, map: (Row) -> FeedEntry): List<FeedEntry> {
        val session = session()
        val select = session.prepareAsync(SimpleStatement.newInstance(cql)).await()
        val bound: BoundStatement = select.bind(key, limit)
        val result = session.executeAsync(bound).await()
        return result.currentPage().map(map)
    }

    private fun Row.uuid(index: Int): UUID = checkNotNull(getUuid(index))

    private suspend fun session(): CqlSession = mutex.withLock { open ?: connect().also { open = it } }

    private suspend fun connect(): CqlSession = withContext(io) {
        val (host, port) = config.scyllaContact.split(":")
        val builder = CqlSession.builder()
        builder.addContactPoint(InetSocketAddress(host, port.toInt()))
        builder.withLocalDatacenter(config.scyllaDatacenter)
        val session = builder.build()
        SCHEMA.forEach { session.execute(it) }
        session
    }

    override fun close() {
        open?.close()
    }
}

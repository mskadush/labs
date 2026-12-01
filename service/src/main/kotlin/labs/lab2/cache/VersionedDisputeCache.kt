package labs.lab2.cache

import io.lettuce.core.RedisClient
import io.lettuce.core.ScriptOutputType
import io.lettuce.core.api.async.RedisAsyncCommands
import kotlinx.coroutines.future.await
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import labs.lab2.Dispute

/**
 * Cache-aside on a Redis hash `dispute:{id}` with fields `v` and `body`.
 *
 * The update writes a marker (the new `v`, no body) and a put lands only if its version is newer, so a slow reader
 * cannot write the old row back. With [markerOnUpdate] false the update deletes the key and the race returns.
 *
 * @property client the Lettuce client, shut down on close.
 * @property commands Lettuce async commands.
 * @property ttlSeconds hash expiry, markers included.
 * @property markerOnUpdate true for the fix, false for delete-on-update.
 */
class VersionedDisputeCache(
    private val client: RedisClient,
    private val commands: RedisAsyncCommands<String, String>,
    private val ttlSeconds: Long,
    private val markerOnUpdate: Boolean,
) : DisputeCache {

    override suspend fun get(id: Long): Dispute? {
        val raw = commands.hget(key(id), "body").await()
        return raw?.let { Json.decodeFromString<Dispute>(it) }
    }

    override suspend fun put(dispute: Dispute) {
        val keys = arrayOf(key(dispute.id))
        val reply = commands.eval<Long>(
            PUT_IF_NEWER,
            ScriptOutputType.INTEGER,
            keys,
            dispute.version.toString(),
            Json.encodeToString(dispute),
            ttlSeconds.toString(),
        )
        reply.await()
    }

    override suspend fun evict(updated: Dispute) {
        if (markerOnUpdate) {
            val keys = arrayOf(key(updated.id))
            val reply = commands.eval<Long>(
                MARK_VERSION,
                ScriptOutputType.INTEGER,
                keys,
                updated.version.toString(),
                ttlSeconds.toString(),
            )
            reply.await()
        } else {
            commands.del(key(updated.id)).await()
        }
    }

    override fun close() = client.shutdown()

    private fun key(id: Long) = "dispute:$id"

    private companion object {
        // The book's script, plus one clause: a marker holds the current version with no body, and the first
        // read at that version must be allowed to fill it, so equal versions land when the body is missing.
        val PUT_IF_NEWER = """
            local cur = redis.call('HGET', KEYS[1], 'v')
            if (not cur) or tonumber(cur) < tonumber(ARGV[1])
               or (tonumber(cur) == tonumber(ARGV[1]) and redis.call('HEXISTS', KEYS[1], 'body') == 0) then
              redis.call('HSET', KEYS[1], 'v', ARGV[1], 'body', ARGV[2])
              redis.call('EXPIRE', KEYS[1], ARGV[3]) return 1
            end
            return 0
        """.trimIndent()

        // Marker write: advance v only, and drop any older body.
        val MARK_VERSION = """
            local cur = redis.call('HGET', KEYS[1], 'v')
            if (not cur) or tonumber(cur) < tonumber(ARGV[1]) then
              redis.call('HSET', KEYS[1], 'v', ARGV[1])
              redis.call('HDEL', KEYS[1], 'body')
              redis.call('EXPIRE', KEYS[1], ARGV[2]) return 1
            end
            return 0
        """.trimIndent()
    }
}

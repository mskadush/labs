package labs.lab2.cache

import io.lettuce.core.RedisClient
import io.lettuce.core.SetArgs
import io.lettuce.core.api.async.RedisAsyncCommands
import kotlinx.coroutines.future.await
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import labs.lab2.Dispute

/**
 * Shared cache on a plain Redis string per dispute, evicted by DEL after commit.
 *
 * It closes the cross-instance staleness, not the write-back race: a slow read can still put the old row back.
 *
 * @property client the Lettuce client, shut down on close.
 * @property commands Lettuce async commands.
 * @property ttlSeconds key expiry.
 */
class RedisDisputeCache(
    private val client: RedisClient,
    private val commands: RedisAsyncCommands<String, String>,
    private val ttlSeconds: Long,
) : DisputeCache {

    override suspend fun get(id: Long): Dispute? =
        commands.get(key(id))
            .await()
            ?.let { Json.decodeFromString<Dispute>(it) }

    override suspend fun put(dispute: Dispute) {
        commands.set(key(dispute.id), Json.encodeToString(dispute), SetArgs.Builder.ex(ttlSeconds))
            .await()
    }

    override suspend fun evict(updated: Dispute) {
        commands.del(key(updated.id))
            .await()
    }

    override fun close() = client.shutdown()

    private fun key(id: Long) = "dispute::$id"
}

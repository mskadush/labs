package labs.lab6

import io.lettuce.core.RedisClient
import io.lettuce.core.SetArgs
import io.lettuce.core.api.StatefulRedisConnection
import io.lettuce.core.api.sync.RedisCommands
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * Idempotency keys and intake status in Redis, over one shared Lettuce connection.
 *
 * Commands are blocking, so every call runs on the IO dispatcher.
 *
 * @property ttlSeconds lifetime of every key written here.
 */
class IntakeStore(
    private val client: RedisClient,
    private val ttlSeconds: Long,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : AutoCloseable {
    private val connection: StatefulRedisConnection<String, String> = client.connect()
    private val redis: RedisCommands<String, String> get() = connection.sync()

    /**
     * Claims [idemKey] for [candidate] and returns the ref now stored; the claim is new when it equals [candidate].
     */
    suspend fun claim(idemKey: String, candidate: UUID): UUID = withContext(io) {
        val won = redis.set("idem:$idemKey", candidate.toString(), SetArgs.Builder.nx().ex(ttlSeconds))
        if (won != null) candidate else UUID.fromString(redis.get("idem:$idemKey"))
    }

    /**
     * Marks [ref] PENDING.
     */
    suspend fun pending(ref: UUID): Unit = write(ref, IntakeStatus(PENDING))

    /**
     * Records the final outcome of [ref].
     */
    suspend fun finish(ref: UUID, outcome: IntakeStatus): Unit = write(ref, outcome)

    /**
     * Reads the status of [ref]; null when unknown or expired.
     */
    suspend fun status(ref: UUID): IntakeStatus? = withContext(io) {
        val fields = redis.hgetall("intake:$ref")
        fields["status"]?.let { IntakeStatus(it, fields["disputeId"]?.toLong(), fields["reason"]) }
    }

    private suspend fun write(ref: UUID, value: IntakeStatus): Unit = withContext(io) {
        val key = "intake:$ref"
        val fields = buildMap {
            put("status", value.status)
            value.disputeId?.let { put("disputeId", it.toString()) }
            value.reason?.let { put("reason", it) }
        }
        redis.hset(key, fields)
        redis.expire(key, ttlSeconds)
    }

    override fun close() {
        connection.close()
        client.shutdown()
    }

    /**
     * The status names stored in Redis.
     */
    companion object {
        /**
         * Accepted, not yet processed.
         */
        const val PENDING = "PENDING"

        /**
         * A dispute row exists.
         */
        const val OPENED = "OPENED"

        /**
         * The request was refused.
         */
        const val REJECTED = "REJECTED"
    }
}

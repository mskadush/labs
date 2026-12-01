package labs.lab9.outbound

import io.lettuce.core.Range
import io.lettuce.core.RedisClient
import io.lettuce.core.XAddArgs
import io.lettuce.core.pubsub.RedisPubSubAdapter
import io.lettuce.core.pubsub.api.sync.RedisPubSubCommands
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import labs.lab9.Delivery
import java.util.concurrent.TimeUnit

/**
 * Every Redis key and channel Lab 9 touches: `conn:{id}`, `events:{id}`, `gw:{id}` and `user:{id}`.
 *
 * Calls block on the Lettuce connection, so each one hops to the IO dispatcher.
 */
class RedisStore(url: String, private val io: CoroutineDispatcher = Dispatchers.IO) : AutoCloseable {
    private val client = RedisClient.create(url)
    private val connection = client.connect()
    private val commands = connection.sync()
    private val pipeline = connection.async()

    /**
     * Appends to `events:{consumerId}`, capped near 100 entries; returns the stream id.
     */
    suspend fun append(consumerId: Long, data: String, emittedAt: Long): String = withContext(io) {
        commands.xadd(
            eventsKey(consumerId),
            XAddArgs().maxlen(STREAM_MAX).approximateTrimming(),
            mapOf("data" to data, "emittedAt" to emittedAt.toString()),
        )
    }

    /**
     * The entries after [afterId], oldest first.
     */
    suspend fun replay(consumerId: Long, afterId: String): List<Delivery> = withContext(io) {
        val range = Range.from(Range.Boundary.excluding(afterId), Range.Boundary.unbounded<String>())
        commands.xrange(eventsKey(consumerId), range).map { entry ->
            Delivery(consumerId, entry.id, entry.body.getValue("emittedAt").toLong(), entry.body.getValue("data"))
        }
    }

    /**
     * The gateways that list this consumer as connected.
     */
    suspend fun gatewaysOf(consumerId: Long): Set<String> = withContext(io) {
        commands.smembers(connKey(consumerId))
    }

    /**
     * Adds the gateway to `conn:{consumerId}` and renews the key's TTL.
     */
    suspend fun register(consumerId: Long, gatewayId: String): Boolean = withContext(io) {
        commands.sadd(connKey(consumerId), gatewayId)
        commands.expire(connKey(consumerId), CONN_TTL_SECONDS)
    }

    /**
     * Removes the gateway from `conn:{consumerId}`.
     */
    suspend fun unregister(consumerId: Long, gatewayId: String): Long = withContext(io) {
        commands.srem(connKey(consumerId), gatewayId)
    }

    /**
     * Heartbeat for many consumers at once, pipelined; also heals a registry Redis lost.
     */
    suspend fun renewAll(consumerIds: Collection<Long>, gatewayId: String): Unit = withContext(io) {
        val futures = consumerIds.flatMap { id ->
            listOf(pipeline.sadd(connKey(id), gatewayId), pipeline.expire(connKey(id), CONN_TTL_SECONDS))
        }
        futures.forEach { it.get(AWAIT_SECONDS, TimeUnit.SECONDS) }
    }

    /**
     * Sends [message] to a pub/sub [channel].
     */
    suspend fun send(channel: String, message: String): Long = withContext(io) {
        commands.publish(channel, message)
    }

    /**
     * Opens a subscriber connection that hands every received [Delivery] to [onDelivery].
     */
    fun subscriber(onDelivery: (Delivery) -> Unit): Subscriber {
        val pubSub = client.connectPubSub()
        pubSub.addListener(object : RedisPubSubAdapter<String, String>() {
            override fun message(channel: String, message: String) = onDelivery(Delivery.decode(message))
        })
        return Subscriber(pubSub.sync(), io)
    }

    override fun close() {
        connection.close()
        client.shutdown()
    }

    /**
     * Subscribe and unsubscribe on one pub/sub connection.
     *
     * @property commands the Lettuce pub/sub commands.
     */
    class Subscriber(
        private val commands: RedisPubSubCommands<String, String>,
        private val io: CoroutineDispatcher,
    ) {
        /**
         * Starts receiving [channel].
         */
        suspend fun subscribe(channel: String): Unit = withContext(io) { commands.subscribe(channel) }

        /**

         * Stops receiving [channel].

         */
        suspend fun unsubscribe(channel: String): Unit = withContext(io) { commands.unsubscribe(channel) }
    }

    /**
     * Key and channel names.
     */
    companion object {
        private const val STREAM_MAX = 100L
        private const val CONN_TTL_SECONDS = 30L
        private const val AWAIT_SECONDS = 10L

        /**

         * The channel one gateway listens on.

         */
        fun gatewayChannel(gatewayId: String) = "gw:$gatewayId"

        /**

         * The channel one consumer's streams listen on in per-user mode.

         */
        fun userChannel(consumerId: Long) = "user:$consumerId"

        private fun eventsKey(consumerId: Long) = "events:$consumerId"

        private fun connKey(consumerId: Long) = "conn:$consumerId"
    }
}

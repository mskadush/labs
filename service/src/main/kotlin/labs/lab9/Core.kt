package labs.lab9

import io.micrometer.core.instrument.Counter
import io.micrometer.core.instrument.MeterRegistry
import labs.lab9.outbound.RedisStore

/**
 * Appends a status change to the consumer's stream, then pushes it to the gateways holding that consumer.
 *
 * The stream id doubles as the SSE event id, so a reconnect can ask for everything after it.
 */
class Core(private val config: Lab9Config, private val redis: RedisStore, meters: MeterRegistry) {
    /**
     * Flipped at runtime so one run can walk through blind, registry and per-user routing.
     */
    @Volatile
    var routing: Routing = config.routing

    private val published = Counter.builder("dispute_events_published").register(meters)

    /**
     * Records [event] for [consumerId] and fans it out; returns the stream id.
     */
    suspend fun publish(consumerId: Long, event: DisputeChanged): String {
        val emittedAt = System.currentTimeMillis()
        val id = redis.append(consumerId, event.toData(), emittedAt)
        val message = Delivery(consumerId, id, emittedAt, event.toData()).encode()
        channelsFor(consumerId).forEach { redis.send(it, message) }
        published.increment()
        return id
    }

    private suspend fun channelsFor(consumerId: Long): List<String> = when (routing) {
        Routing.BLIND -> listOf(RedisStore.gatewayChannel(config.blindGateway))
        Routing.REGISTRY -> redis.gatewaysOf(consumerId).map(RedisStore::gatewayChannel)
        Routing.USER -> listOf(RedisStore.userChannel(consumerId))
    }
}

/**
 * A dispute moved to a new status.
 *
 * @property disputeId which dispute.
 * @property status its new status.
 */
data class DisputeChanged(val disputeId: Long, val status: String) {
    /**
     * The SSE data line.
     */
    fun toData(): String = "$disputeId:$status"
}

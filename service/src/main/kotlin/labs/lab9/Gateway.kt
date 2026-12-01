package labs.lab9

import io.ktor.sse.ServerSentEvent
import io.micrometer.core.instrument.Counter
import io.micrometer.core.instrument.Gauge
import io.micrometer.core.instrument.MeterRegistry
import io.micrometer.core.instrument.Timer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import labs.lab9.outbound.RedisStore
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration.Companion.seconds

/**
 * Holds this process's open SSE streams and feeds them from Redis.
 *
 * It listens on `gw:{gatewayId}` only, or on `user:{id}` per connected consumer in per-user mode.
 */
class Gateway(
    private val config: Lab9Config,
    private val redis: RedisStore,
    meters: MeterRegistry,
    scope: CoroutineScope,
) {
    /**
     * Flipped at runtime so one run can compare replay off and on.
     */
    @Volatile
    var replayEnabled: Boolean = config.replay

    private val open = AtomicInteger()
    private val streams = ConcurrentHashMap<Long, CopyOnWriteArraySet<Stream>>()
    private val subscriber = redis.subscriber(::route)
    private val delivered = Counter.builder("sse_events_delivered").register(meters)
    private val dropped = Counter.builder("sse_events_dropped").register(meters)
    private val latency = Timer.builder("sse_delivery_latency").publishPercentileHistogram().register(meters)

    private class Stream(val outbox: Channel<Delivery> = Channel(OUTBOX_SIZE))

    init {
        Gauge.builder("sse_connections", open, AtomicInteger::toDouble).register(meters)
        if (config.channels == Channels.GATEWAY) {
            scope.launch { subscriber.subscribe(RedisStore.gatewayChannel(config.gatewayId)) }
        }
        scope.launch {
            while (true) {
                delay(HEARTBEAT_SECONDS.seconds)
                redis.renewAll(streams.keys.toList(), config.gatewayId)
            }
        }
    }

    /**
     * Serves one stream: replay after [lastEventId], then live events, until the client goes away.
     */
    suspend fun serve(consumerId: Long, lastEventId: String?, send: suspend (ServerSentEvent) -> Unit) {
        val stream = attach(consumerId)
        try {
            var last = lastEventId?.let(StreamId::parse)
            if (replayEnabled && lastEventId != null) {
                for (missed in redis.replay(consumerId, lastEventId)) {
                    send(ServerSentEvent(data = missed.data, id = missed.eventId))
                    delivered.increment()
                    last = StreamId.parse(missed.eventId)
                }
            }
            for (event in stream.outbox) {
                // Replay and the live buffer overlap; the stream id says which one was already sent.
                val id = StreamId.parse(event.eventId)
                if (last != null && id <= last) continue
                send(ServerSentEvent(data = event.data, id = event.eventId))
                delivered.increment()
                latency.record(maxOf(0L, System.currentTimeMillis() - event.emittedAt), TimeUnit.MILLISECONDS)
                last = id
            }
        } finally {
            withContext(NonCancellable) { detach(consumerId, stream) }
        }
    }

    private suspend fun attach(consumerId: Long): Stream {
        val stream = Stream()
        var first = false
        streams.compute(consumerId) { _, current ->
            first = current == null
            (current ?: CopyOnWriteArraySet()).also { it.add(stream) }
        }
        open.incrementAndGet()
        if (first && config.channels == Channels.USER) {
            subscriber.subscribe(RedisStore.userChannel(consumerId))
        }
        redis.register(consumerId, config.gatewayId)
        return stream
    }

    private suspend fun detach(consumerId: Long, stream: Stream) {
        var last = false
        streams.computeIfPresent(consumerId) { _, current ->
            current.remove(stream)
            current.takeIf { it.isNotEmpty() }.also { last = it == null }
        }
        open.decrementAndGet()
        stream.outbox.close()
        if (last) {
            redis.unregister(consumerId, config.gatewayId)
            if (config.channels == Channels.USER) subscriber.unsubscribe(RedisStore.userChannel(consumerId))
        }
    }

    // Runs on the Lettuce event loop, so it only queues; a full outbox means a stalled client.
    private fun route(delivery: Delivery) {
        streams[delivery.consumerId]?.forEach { stream ->
            if (stream.outbox.trySend(delivery).isFailure) dropped.increment()
        }
    }

    private companion object {
        const val OUTBOX_SIZE = 1024
        const val HEARTBEAT_SECONDS = 10L
    }
}

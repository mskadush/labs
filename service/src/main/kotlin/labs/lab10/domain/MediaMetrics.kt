package labs.lab10.domain

import io.micrometer.core.instrument.Gauge
import io.micrometer.core.instrument.MeterRegistry
import io.micrometer.core.instrument.Timer
import java.time.Duration
import java.util.concurrent.atomic.AtomicLong
import kotlin.time.Duration.Companion.seconds
import kotlin.time.toJavaDuration

/**
 * The lab's four panels as Micrometer meters.
 *
 * The queue gauge reads a cached count, because a gauge callback must not query the database.
 *
 * @property registry where the meters register.
 */
class MediaMetrics(private val registry: MeterRegistry) {
    private val depth = MediaKind.entries.associate { kind ->
        val count = AtomicLong()
        Gauge
            .builder("media.jobs.queued", count) { it.get().toDouble() }
            .tag("queue", kind.queue)
            .register(registry)
        kind.queue to count
    }

    /**
     * Stores the latest QUEUED count per queue; a queue missing from [counts] is empty.
     */
    fun setDepth(counts: Map<String, Long>) = depth.forEach { (queue, count) -> count.set(counts[queue] ?: 0) }

    /**
     * Counts one finished attempt as `media_jobs_total{queue,outcome}`.
     */
    fun jobFinished(queue: String, outcome: String) {
        registry.counter("media.jobs", "queue", queue, "outcome", outcome).increment()
    }

    /**
     * Records elapsed seconds from queueing to READY as `media_time_to_ready_seconds{kind}`.
     */
    fun ready(kind: MediaKind, elapsed: Double) {
        Timer
            .builder("media.time.to.ready")
            .tag("kind", kind.name.lowercase())
            .publishPercentileHistogram()
            .minimumExpectedValue(Duration.ofMillis(MIN_MILLIS))
            .maximumExpectedValue(Duration.ofMinutes(MAX_MINUTES))
            .register(registry)
            .record(elapsed.seconds.toJavaDuration())
    }

    /**
     * Adds stored bytes to `media_bytes_total{rendition}`.
     */
    fun stored(rendition: String, bytes: Long) {
        registry.counter("media.bytes", "rendition", rendition).increment(bytes.toDouble())
    }

    /**
     * Histogram bounds.
     */
    private companion object {
        const val MIN_MILLIS = 100L
        const val MAX_MINUTES = 60L
    }
}

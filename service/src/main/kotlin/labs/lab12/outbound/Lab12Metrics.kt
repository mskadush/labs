package labs.lab12.outbound

import io.micrometer.core.instrument.MeterRegistry
import io.micrometer.core.instrument.Timer
import java.util.concurrent.TimeUnit

/**
 * A result and how long it took.
 *
 * @property value what the block returned.
 * @property millis wall-clock milliseconds.
 */
data class Timed<T>(val value: T, val millis: Long)

/**
 * Times Lab 12 queries into `lab12_query_seconds{lab,variant}`, the series every panel reads.
 *
 * @property registry the Micrometer registry.
 */
class Lab12Metrics(private val registry: MeterRegistry) {

    /**
     * Runs [block] and records its duration under [lab] and [variant].
     */
    suspend fun <T> timed(lab: String, variant: String, block: suspend () -> T): Timed<T> {
        val start = System.nanoTime()
        val value = block()
        val elapsed = System.nanoTime() - start
        Timer.builder("lab12.query")
            .tag("lab", lab)
            .tag("variant", variant)
            .publishPercentileHistogram()
            .register(registry)
            .record(elapsed, TimeUnit.NANOSECONDS)
        return Timed(value, TimeUnit.NANOSECONDS.toMillis(elapsed))
    }
}

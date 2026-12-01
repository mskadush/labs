package labs.lab2

import io.micrometer.core.instrument.MeterRegistry
import kotlinx.coroutines.delay
import labs.lab2.cache.DisputeCache

/**
 * Read-through cache over the store, with the experiment's slow-read hook.
 *
 * Hits and misses count as `cache_gets_total{result}`, the series the hit-ratio panel reads.
 *
 * @property store the database side.
 * @property cache the cache under test.
 * @property registry Micrometer registry for the hit and miss counters.
 */
class DisputeService(
    private val store: DisputeStore,
    private val cache: DisputeCache,
    private val registry: MeterRegistry,
) {
    private val hits = registry.counter("cache.gets", "cache", "dispute", "result", "hit")
    private val misses = registry.counter("cache.gets", "cache", "dispute", "result", "miss")

    /**
     * Reads through the cache; [slowMillis] waits between the database read and the cache put (header `X-Slow`).
     */
    suspend fun get(id: Long, slowMillis: Long = 0): Dispute? {
        cache.get(id)?.let {
            hits.increment()
            return it
        }
        misses.increment()
        val loaded = store.find(id) ?: return null
        if (slowMillis > 0) delay(slowMillis)
        cache.put(loaded)
        return loaded
    }

    /**
     * Updates in the database transaction, then evicts once it has committed.
     */
    suspend fun changeStatus(id: Long, status: String): Dispute? {
        val updated = store.changeStatus(id, status)
        if (updated != null) cache.evict(updated)
        return updated
    }
}

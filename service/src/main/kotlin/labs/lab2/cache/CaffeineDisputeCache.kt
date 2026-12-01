package labs.lab2.cache

import com.github.benmanes.caffeine.cache.Caffeine
import labs.lab2.Dispute
import java.time.Duration

/**
 * In-process cache: the book's `maximumSize=100000,expireAfterWrite=60s`. Correct for one instance, stale for three.
 *
 * @param ttl expire-after-write.
 */
class CaffeineDisputeCache(ttl: Duration) : DisputeCache {
    private val entries = Caffeine
        .newBuilder()
        .maximumSize(MAX_SIZE)
        .expireAfterWrite(ttl)
        .build<Long, Dispute>()

    override suspend fun get(id: Long): Dispute? = entries.getIfPresent(id)

    override suspend fun put(dispute: Dispute) = entries.put(dispute.id, dispute)

    override suspend fun evict(updated: Dispute) = entries.invalidate(updated.id)

    private companion object {
        const val MAX_SIZE = 100_000L
    }
}

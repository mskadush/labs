package labs.lab2.cache

import labs.lab2.Dispute

/**
 * Where a dispute copy lives between reads. The experiments swap implementations by `cache.mode`.
 */
interface DisputeCache {
    /**
     * Returns the cached copy, or null on a miss.
     */
    suspend fun get(id: Long): Dispute?

    /**
     * Stores a copy read from the database; the read path calls this after its (possibly slow) load.
     */
    suspend fun put(dispute: Dispute)

    /**
     * Called after the update committed, with the row as it now is.
     */
    suspend fun evict(updated: Dispute)

    /**
     * Releases connections.
     */
    fun close() = Unit
}

/**
 * No cache: every read goes to Postgres. The baseline for the "database load avoided" panel.
 */
object NoCache : DisputeCache {
    override suspend fun get(id: Long): Dispute? = null

    override suspend fun put(dispute: Dispute) = Unit

    override suspend fun evict(updated: Dispute) = Unit
}

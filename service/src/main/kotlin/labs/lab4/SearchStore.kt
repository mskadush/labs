package labs.lab4

/**
 * The Lab 4 reads and the one write the update load uses.
 */
interface SearchStore {
    /**
     * Searches dispute notes, naively with ILIKE or with the `search` tsvector column.
     */
    suspend fun searchNotes(q: String, mode: SearchMode, limit: Int): List<DisputeHit>

    /**
     * Fuzzy-matches merchant names with pg_trgm; [threshold] overrides `pg_trgm.similarity_threshold` for this call.
     */
    suspend fun searchMerchants(q: String, limit: Int, threshold: Double?): List<MerchantHit>

    /**
     * Sets a dispute's status the way Lab 2's update does and returns the rows changed.
     */
    suspend fun updateStatus(id: Long, status: String): Int
}

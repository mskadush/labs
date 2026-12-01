package labs.lab4

import kotlinx.serialization.Serializable

/**
 * One dispute matched by `/disputes/search`.
 *
 * @property id dispute id.
 * @property rank `ts_rank` of the match, 0 for the naive ILIKE mode.
 * @property notes the free text that matched.
 */
@Serializable
data class DisputeHit(val id: Long, val rank: Double, val notes: String)

/**
 * One merchant matched by `/merchants/search`.
 *
 * @property id merchant id.
 * @property name merchant name.
 * @property similarity trigram similarity to the query, 0 to 1.
 */
@Serializable
data class MerchantHit(val id: Long, val name: String, val similarity: Double)

/**
 * How `/disputes/search` matches: the naive scan or the tsvector index.
 */
enum class SearchMode {
    /**
     * The naive `ILIKE '%q%'` scan.
     */
    ILIKE,

    /**
     * The `search` tsvector column and its GIN index.
     */
    FTS,
}

package labs.lab11

import java.time.Instant

/**
 * One row of the merchant dispute list.
 *
 * @property id dispute id.
 * @property consumerId consumer who opened it.
 * @property status OPEN, WITH_MERCHANT, RESOLVED or CLOSED.
 * @property createdAt when it was opened.
 */
data class DisputeRow(val id: Long, val consumerId: Long, val status: String, val createdAt: Instant)

/**
 * Outcome of a write that the one-open-dispute rule can refuse.
 */
enum class WriteResult {
    /**
     * The write went through.
     */
    DONE,

    /**
     * The engine's unique rule refused a second open dispute.
     */
    DUPLICATE_OPEN,

    /**
     * No row had that id.
     */
    NOT_FOUND,
}

/**
 * What the Lab 11 routes need from the engine under test.
 *
 * Three implementations exist: plain JDBC for Postgres and CockroachDB, JDBC with MySQL syntax, and MongoDB.
 */
interface DisputeStore {
    /**
     * Up to 50 disputes of a merchant in a status and a time window, oldest first.
     */
    suspend fun findForMerchant(merchantId: Long, status: String, from: Instant, to: Instant): List<DisputeRow>

    /**
     * One dispute by id, or null.
     */
    suspend fun get(id: Long): DisputeRow?

    /**
     * Inserts an OPEN dispute; the one-open rule refuses a second open one per consumer and transaction.
     */
    suspend fun open(transactionId: Long, consumerId: Long, merchantId: Long): WriteResult

    /**
     * Sets a dispute's status; reopening a closed row fails while another open one exists.
     */
    suspend fun setStatus(id: Long, status: String): WriteResult
}

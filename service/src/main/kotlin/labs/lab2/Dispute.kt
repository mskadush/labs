package labs.lab2

import kotlinx.serialization.Serializable

/**
 * One dispute row as the API and the caches carry it.
 *
 * @property id primary key.
 * @property transactionId the disputed transaction.
 * @property consumerId who raised it.
 * @property merchantId who it is against.
 * @property status OPEN, WITH_MERCHANT, RESOLVED or CLOSED.
 * @property notes free text, may be absent.
 * @property version bumped by every status change; the versioned cache compares it.
 */
@Serializable
data class Dispute(
    val id: Long,
    val transactionId: Long,
    val consumerId: Long,
    val merchantId: Long,
    val status: String,
    val notes: String?,
    val version: Int,
)

/**
 * The POST body of `/disputes/{id}/status`.
 *
 * @property status the new status.
 */
@Serializable
data class StatusChange(val status: String)

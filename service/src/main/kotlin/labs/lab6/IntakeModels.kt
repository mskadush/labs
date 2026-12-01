package labs.lab6

import kotlinx.serialization.Serializable

/**
 * The request body of both dispute endpoints.
 *
 * @property consumerId the disputing consumer; also the Kafka key.
 * @property transactionId the disputed transaction.
 */
@Serializable
data class NewDispute(val consumerId: Long, val transactionId: Long)

/**
 * The Kafka payload: a request plus the identity minted for it.
 *
 * @property ref the intake reference, the request's own identity.
 * @property consumerId the disputing consumer.
 * @property transactionId the disputed transaction.
 */
@Serializable
data class IntakeMessage(val ref: String, val consumerId: Long, val transactionId: Long)

/**
 * The 202 response body.
 *
 * @property ref the intake reference to poll.
 */
@Serializable
data class Accepted(val ref: String)

/**
 * The state of one intake request, as `GET /intake/{ref}` returns it.
 *
 * @property status PENDING, OPENED or REJECTED.
 * @property disputeId set when OPENED.
 * @property reason set when REJECTED.
 */
@Serializable
data class IntakeStatus(val status: String, val disputeId: Long? = null, val reason: String? = null)

/**
 * One consumer and transaction pair, as the sample endpoint returns it.
 *
 * @property consumerId the owning consumer.
 * @property transactionId the transaction.
 */
@Serializable
data class SampleRow(val consumerId: Long, val transactionId: Long)

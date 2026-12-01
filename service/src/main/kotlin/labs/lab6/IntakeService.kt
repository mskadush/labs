package labs.lab6

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

/**
 * Accepts a request once per idempotency key and queues it for the workers.
 */
class IntakeService(private val store: IntakeStore, private val producer: IntakeProducer) {

    /**
     * Returns the ref for [idemKey]; the message is sent only by the call that claimed the key.
     *
     * Returns after the broker acknowledged the send, so a 202 never outruns the queue.
     */
    suspend fun accept(idemKey: String, request: NewDispute): UUID {
        val candidate = UUID.randomUUID()
        val ref = store.claim(idemKey, candidate)
        if (ref != candidate) return ref
        store.pending(ref)
        val message = IntakeMessage(ref.toString(), request.consumerId, request.transactionId)
        producer.send(request.consumerId.toString(), Json.encodeToString(message))
        return ref
    }

    /**
     * The status of [ref], or null when it is unknown.
     */
    suspend fun status(ref: UUID): IntakeStatus? = store.status(ref)
}

package labs.lab6

import org.apache.kafka.clients.producer.KafkaProducer
import org.apache.kafka.clients.producer.ProducerConfig
import org.apache.kafka.clients.producer.ProducerRecord
import org.apache.kafka.common.serialization.StringSerializer
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * The idempotent, acks=all producer for the intake topic.
 *
 * @property topic the intake topic.
 */
class IntakeProducer(bootstrap: String, private val topic: String) : AutoCloseable {
    private val producer = KafkaProducer<String, String>(
        mapOf(
            ProducerConfig.BOOTSTRAP_SERVERS_CONFIG to bootstrap,
            ProducerConfig.ACKS_CONFIG to "all",
            ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG to true,
            ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG to StringSerializer::class.java.name,
            ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG to StringSerializer::class.java.name,
        ),
    )

    /**
     * Sends [value] keyed by [key] and returns once the broker has acknowledged it.
     */
    suspend fun send(key: String, value: String) = suspendCancellableCoroutine { continuation ->
        producer.send(ProducerRecord(topic, key, value)) { _, failure ->
            if (failure == null) continuation.resume(Unit) else continuation.resumeWithException(failure)
        }
    }

    override fun close() = producer.close()
}

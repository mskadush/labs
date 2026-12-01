package labs.lab6

import io.micrometer.core.instrument.MeterRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import org.apache.kafka.clients.consumer.ConsumerConfig
import org.apache.kafka.clients.consumer.ConsumerRebalanceListener
import org.apache.kafka.clients.consumer.ConsumerRecord
import org.apache.kafka.clients.consumer.KafkaConsumer
import org.apache.kafka.clients.consumer.OffsetAndMetadata
import org.apache.kafka.common.TopicPartition
import org.apache.kafka.common.errors.WakeupException
import org.apache.kafka.common.serialization.StringDeserializer
import org.slf4j.LoggerFactory
import java.time.Duration
import java.util.concurrent.Executors

/**
 * Consumers of the intake topic that turn each message into a dispute.
 *
 * Offsets are committed only after the row is written, so a crash redelivers the uncommitted tail.
 */
class IntakeWorkers(
    private val config: IntakeConfig,
    private val writer: DisputeWriter,
    private val store: IntakeStore,
    private val registry: MeterRegistry,
) : AutoCloseable {
    private val log = LoggerFactory.getLogger(IntakeWorkers::class.java)
    private val threads = Executors.newFixedThreadPool(config.workers.coerceAtLeast(1))
    private val scope = CoroutineScope(threads.asCoroutineDispatcher())
    private val consumers = mutableListOf<KafkaConsumer<String, String>>()
    private val jobs = mutableListOf<Job>()

    /**
     * Starts [IntakeConfig.workers] consumers in one group.
     */
    fun start() {
        repeat(config.workers) {
            val consumer = newConsumer()
            consumers += consumer
            jobs += scope.launch { run(consumer) }
        }
    }

    private fun newConsumer() = KafkaConsumer<String, String>(
        mapOf(
            ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG to config.bootstrap,
            ConsumerConfig.GROUP_ID_CONFIG to config.groupId,
            ConsumerConfig.AUTO_OFFSET_RESET_CONFIG to "earliest",
            ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG to false,
            ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG to StringDeserializer::class.java.name,
            ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG to StringDeserializer::class.java.name,
        ),
    )

    private suspend fun run(consumer: KafkaConsumer<String, String>) {
        val uncommitted = mutableMapOf<TopicPartition, OffsetAndMetadata>()
        consumer.subscribe(
            listOf(config.topic),
            object : ConsumerRebalanceListener {
                override fun onPartitionsRevoked(partitions: Collection<TopicPartition>) {
                    commit(consumer, uncommitted)
                }

                override fun onPartitionsAssigned(partitions: Collection<TopicPartition>) = Unit
            },
        )
        var sinceCommit = 0
        try {
            while (scope.isActive) {
                for (record in consumer.poll(POLL)) {
                    if (!handle(record)) {
                        consumer.seek(TopicPartition(record.topic(), record.partition()), record.offset())
                        delay(RETRY_MILLIS)
                        break
                    }
                    uncommitted[TopicPartition(record.topic(), record.partition())] =
                        OffsetAndMetadata(record.offset() + 1)
                    if (++sinceCommit >= config.commitEvery) {
                        commit(consumer, uncommitted)
                        sinceCommit = 0
                    }
                }
            }
        } catch (_: WakeupException) {
            log.warn("worker stopping")
        } finally {
            consumer.close()
        }
    }

    private fun commit(
        consumer: KafkaConsumer<String, String>,
        offsets: MutableMap<TopicPartition, OffsetAndMetadata>,
    ) {
        if (offsets.isEmpty()) return
        consumer.commitSync(offsets.toMap())
        offsets.clear()
    }

    private suspend fun handle(record: ConsumerRecord<String, String>): Boolean = try {
        val message = Json.decodeFromString<IntakeMessage>(record.value())
        val ref = java.util.UUID.fromString(message.ref)
        val (outcome, status) = when (val result = writer.openQueued(message)) {
            is WriteResult.Opened -> "opened" to IntakeStatus(IntakeStore.OPENED, result.disputeId)
            is WriteResult.Redelivered -> "redelivered" to IntakeStatus(IntakeStore.OPENED, result.disputeId)
            is WriteResult.Rejected -> "rejected" to IntakeStatus(IntakeStore.REJECTED, reason = result.reason)
        }
        store.finish(ref, status)
        registry.counter("intake_outcomes", "outcome", outcome).increment()
        true
    } catch (_: IllegalArgumentException) {
        registry.counter("intake_outcomes", "outcome", "malformed").increment()
        true
    } catch (failure: java.sql.SQLException) {
        log.warn("write failed, will retry", failure)
        false
    }

    override fun close() {
        consumers.forEach { it.wakeup() }
        jobs.forEach { it.cancel() }
        threads.shutdown()
    }

    private companion object {
        val POLL: Duration = Duration.ofMillis(500)
        const val RETRY_MILLIS = 1000L
    }
}

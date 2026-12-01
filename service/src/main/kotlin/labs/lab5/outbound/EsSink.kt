package labs.lab5.outbound

import io.micrometer.core.instrument.MeterRegistry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import org.apache.kafka.clients.consumer.Consumer
import org.apache.kafka.clients.consumer.ConsumerRecords
import org.slf4j.LoggerFactory
import java.time.Duration
import java.util.concurrent.atomic.AtomicInteger

/**
 * The book's fallback for the Confluent Elasticsearch sink: a plain Kafka consumer that bulk-indexes into
 * Elasticsearch, document id from the record key, offsets committed only after Elasticsearch accepted the batch.
 *
 * Pause keeps polling with every partition paused, so the group stays alive and lag grows, like `PUT /pause`.
 *
 * @property consumer the Kafka consumer; only this class's loop touches it.
 * @property es the Elasticsearch client.
 * @property topic the topic to read.
 * @property io the dispatcher blocking Kafka calls run on.
 */
class EsSink(
    private val consumer: Consumer<String, String>,
    private val es: EsClient,
    private val topic: String,
    registry: MeterRegistry,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private val log = LoggerFactory.getLogger(EsSink::class.java)
    private val pausedFlag = AtomicInteger(0).also { registry.gauge("lab5_sink_paused", it) }
    private val indexed = registry.counter("lab5_sink_indexed")

    /**
     * Whether the sink is paused.
     */
    val paused: Boolean get() = pausedFlag.get() == 1

    /**
     * Stops indexing; the consumer keeps polling so the group stays alive and lag builds.
     */
    fun pause() = pausedFlag.set(1)

    /**
     * Resumes indexing from the last committed offset.
     */
    fun resume() = pausedFlag.set(0)

    /**
     * Subscribes and loops until cancelled, then closes the consumer.
     */
    suspend fun run() {
        consumer.subscribe(listOf(topic))
        try {
            while (currentCoroutineContext().isActive) step()
        } finally {
            consumer.close()
        }
    }

    /**
     * One poll, index and commit round. A failed batch is rewound and retried after a pause.
     */
    suspend fun step() {
        if (paused) consumer.pause(consumer.assignment()) else consumer.resume(consumer.paused())
        val records = withContext(io) { consumer.poll(POLL) }
        if (records.isEmpty) return
        val changes = records.filter { it.key() != null }.map { Change(it.key(), it.value()) }
        try {
            if (changes.isNotEmpty()) es.bulk(bulkBody(es.index, changes))
            withContext(io) { consumer.commitSync() }
            indexed.increment(changes.size.toDouble())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log.warn("bulk failed, will retry: {}", e.message)
            rewind(records)
            delay(RETRY_MS)
        }
    }

    private fun rewind(records: ConsumerRecords<String, String>) {
        records.partitions().forEach { consumer.seek(it, records.records(it).first().offset()) }
    }

    private companion object {
        val POLL: Duration = Duration.ofMillis(500)
        const val RETRY_MS = 2000L
    }
}

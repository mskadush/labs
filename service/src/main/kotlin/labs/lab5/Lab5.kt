package labs.lab5

import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationStopped
import io.ktor.server.routing.routing
import io.micrometer.core.instrument.MeterRegistry
import kotlinx.coroutines.launch
import labs.lab5.config.Lab5Config
import labs.lab5.inbound.lab5Routes
import labs.lab5.outbound.DisputeStore
import labs.lab5.outbound.EsClient
import labs.lab5.outbound.EsSink
import labs.outbound.persistence.Database
import org.apache.kafka.clients.consumer.ConsumerConfig
import org.apache.kafka.clients.consumer.KafkaConsumer
import org.apache.kafka.common.serialization.StringDeserializer
import java.util.Properties

private const val MAX_POLL_RECORDS = 1000

/**
 * Wires Lab 5: the routes always, the Elasticsearch sink consumer only when `lab5.enabled` is true.
 */
fun Application.lab5(database: Database, registry: MeterRegistry) {
    val config = Lab5Config.from(environment.config)
    val http = HttpClient(CIO)
    val es = EsClient(http, config.esUrl, config.index)
    val sink = if (config.enabled) {
        EsSink(KafkaConsumer(consumerProperties(config)), es, config.topic, registry)
    } else {
        null
    }
    sink?.let { launch { it.run() } }
    monitor.subscribe(ApplicationStopped) { http.close() }
    routing { lab5Routes(DisputeStore(database), es, sink) }
}

private fun consumerProperties(config: Lab5Config): Properties = Properties().apply {
    put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, config.bootstrap)
    put(ConsumerConfig.GROUP_ID_CONFIG, config.group)
    put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, "false")
    put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest")
    put(ConsumerConfig.MAX_POLL_RECORDS_CONFIG, MAX_POLL_RECORDS)
    put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer::class.java.name)
    put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer::class.java.name)
}

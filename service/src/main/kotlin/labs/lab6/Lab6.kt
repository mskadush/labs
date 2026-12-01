package labs.lab6

import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationStopped
import io.ktor.server.routing.routing
import io.lettuce.core.RedisClient
import io.lettuce.core.RedisURI
import io.micrometer.core.instrument.MeterRegistry
import labs.outbound.persistence.Database

/**
 * Wires the lab 6 intake queue: Redis store, Kafka producer, workers and routes.
 */
fun Application.lab6(database: Database, registry: MeterRegistry) {
    val config = IntakeConfig.from(environment.config)
    val store = IntakeStore(
        RedisClient.create(RedisURI.create(config.redisHost, config.redisPort)),
        config.keyTtlSeconds,
    )
    val producer = IntakeProducer(config.bootstrap, config.topic)
    val writer = DisputeWriter(database, config.idempotentInsert)
    val workers = IntakeWorkers(config, writer, store, registry).also { it.start() }
    monitor.subscribe(ApplicationStopped) {
        workers.close()
        producer.close()
        store.close()
    }
    routing { intakeRoutes(IntakeService(store, producer), writer) }
}

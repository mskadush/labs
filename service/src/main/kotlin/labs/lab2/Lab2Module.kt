package labs.lab2

import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationStopped
import io.ktor.server.routing.routing
import io.lettuce.core.RedisClient
import io.lettuce.core.api.async.RedisAsyncCommands
import io.micrometer.core.instrument.MeterRegistry
import labs.lab2.cache.CaffeineDisputeCache
import labs.lab2.cache.DisputeCache
import labs.lab2.cache.NoCache
import labs.lab2.cache.RedisDisputeCache
import labs.lab2.cache.VersionedDisputeCache
import labs.lab2.inbound.disputeRoutes
import labs.outbound.persistence.Database
import java.time.Duration

/**
 * Wires Lab 2: the cache chosen by `cache.mode`, the service and the two dispute routes.
 */
fun Application.lab2Module(database: Database, registry: MeterRegistry) {
    val config = CacheConfig.from(environment.config)
    val cache = buildCache(config)
    monitor.subscribe(ApplicationStopped) { cache.close() }
    val service = DisputeService(JdbcDisputeStore(database), cache, registry)
    routing { disputeRoutes(service) }
}

/**
 * Builds the cache for [CacheConfig.mode]; an unknown mode fails startup.
 */
fun buildCache(config: CacheConfig): DisputeCache = when (config.mode) {
    "none" -> NoCache

    "caffeine" -> CaffeineDisputeCache(Duration.ofSeconds(config.ttlSeconds))

    "redis" -> redisCache(config) { client, commands -> RedisDisputeCache(client, commands, config.ttlSeconds) }

    "versioned", "versioned-delete" -> redisCache(config) { client, commands ->
        VersionedDisputeCache(client, commands, config.ttlSeconds, markerOnUpdate = config.mode == "versioned")
    }

    else -> throw UnsupportedOperationException("cache.mode: none, caffeine, redis, versioned or versioned-delete")
}

private fun redisCache(
    config: CacheConfig,
    build: (RedisClient, RedisAsyncCommands<String, String>) -> DisputeCache,
): DisputeCache {
    val client = RedisClient.create(config.redisUrl)
    val connection = client.connect()
    val commands = connection.async()
    return build(client, commands)
}

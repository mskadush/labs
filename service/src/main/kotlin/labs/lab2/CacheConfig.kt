package labs.lab2

import io.ktor.server.config.ApplicationConfig

/**
 * Which cache the dispute read path uses, from the `cache` section of `application.conf`.
 *
 * @property mode none, caffeine, redis, versioned or versioned-delete.
 * @property ttlSeconds expiry of every cached copy.
 * @property redisUrl Lettuce URI of the shared Redis; unused by none and caffeine.
 */
data class CacheConfig(val mode: String, val ttlSeconds: Long, val redisUrl: String) {
    companion object {
        /**
         * Reads the `cache` section; a missing key fails startup.
         */
        fun from(config: ApplicationConfig): CacheConfig = CacheConfig(
            mode = config.property("cache.mode")
                .getString(),
            ttlSeconds = config.property("cache.ttlSeconds")
                .getString()
                .toLong(),
            redisUrl = config.property("cache.redisUrl")
                .getString(),
        )
    }
}

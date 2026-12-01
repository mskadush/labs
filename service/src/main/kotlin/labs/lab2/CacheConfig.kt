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
    /**
     * Holds the section reader.
     */
    companion object {
        private fun ApplicationConfig.string(path: String): String = property(path).getString()

        /**
         * Reads the `cache` section; a missing key fails startup.
         */
        fun from(config: ApplicationConfig): CacheConfig = CacheConfig(
            mode = config.string("cache.mode"),
            ttlSeconds = config.string("cache.ttlSeconds").toLong(),
            redisUrl = config.string("cache.redisUrl"),
        )
    }
}

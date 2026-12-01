package labs.lab6

import io.ktor.server.config.ApplicationConfig

/**
 * The `lab6` section of `application.conf`.
 *
 * @property bootstrap Kafka bootstrap servers.
 * @property topic intake topic name.
 * @property groupId consumer group of the workers.
 * @property workers consumers in this instance; 0 makes it API-only.
 * @property commitEvery records processed between offset commits; 1 commits every record.
 * @property idempotentInsert whether the insert uses `ON CONFLICT (intake_ref)`.
 * @property redisHost Redis host.
 * @property redisPort Redis port.
 * @property keyTtlSeconds lifetime of idempotency keys and intake status.
 */
data class IntakeConfig(
    val bootstrap: String,
    val topic: String,
    val groupId: String,
    val workers: Int,
    val commitEvery: Int,
    val idempotentInsert: Boolean,
    val redisHost: String,
    val redisPort: Int,
    val keyTtlSeconds: Long,
) {
    /**
     * Reads the section from the application config.
     */
    companion object {
        /**
         * Reads the `lab6` section; a missing key fails startup.
         */
        fun from(config: ApplicationConfig): IntakeConfig = IntakeConfig(
            bootstrap = config.property("lab6.kafka.bootstrap").getString(),
            topic = config.property("lab6.kafka.topic").getString(),
            groupId = config.property("lab6.kafka.groupId").getString(),
            workers = config.property("lab6.workers").getString().toInt(),
            commitEvery = config.property("lab6.commitEvery").getString().toInt(),
            idempotentInsert = config.property("lab6.idempotentInsert").getString().toBoolean(),
            redisHost = config.property("lab6.redis.host").getString(),
            redisPort = config.property("lab6.redis.port").getString().toInt(),
            keyTtlSeconds = config.property("lab6.keyTtlSeconds").getString().toLong(),
        )
    }
}

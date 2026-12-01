package labs.lab9

import io.ktor.server.config.ApplicationConfig

/**
 * What this process does in Lab 9: nothing, serve SSE streams, or publish status changes.
 */
enum class Lab9Role {
    /**
     * Does nothing.
     */
    OFF,

    /**
     * Serves SSE streams.
     */
    GATEWAY,

    /**
     * Publishes status changes.
     */
    CORE,
}

/**
 * Where a gateway listens, and where the core publishes.
 */
enum class Channels {
    /**
     * One channel per gateway.
     */
    GATEWAY,

    /**
     * One channel per connected consumer.
     */
    USER,
}

/**
 * How the core picks the channels for one event.
 */
enum class Routing {
    /**
     * Always the one configured gateway.
     */
    BLIND,

    /**
     * The gateways listed in `conn:{id}`.
     */
    REGISTRY,

    /**
     * The consumer's own channel.
     */
    USER,
}

/**
 * The `lab9` section of `application.conf`.
 *
 * @property role what this process does.
 * @property gatewayId name of this gateway, used in `gw:{id}` and `conn:{consumerId}`.
 * @property redisUrl Redis connection url.
 * @property channels gateway subscription mode: one channel per gateway, or one per connected consumer.
 * @property routing how the core chooses channels.
 * @property blindGateway the one gateway the core targets in blind mode.
 * @property replay whether a reconnect replays the stream after `Last-Event-ID`.
 */
data class Lab9Config(
    val role: Lab9Role,
    val gatewayId: String,
    val redisUrl: String,
    val channels: Channels,
    val routing: Routing,
    val blindGateway: String,
    val replay: Boolean,
) {
    /**
     * Factory helpers.
     */
    companion object {
        /**
         * Reads the `lab9` section; a missing key or an unknown enum value fails startup.
         */
        fun from(config: ApplicationConfig): Lab9Config = Lab9Config(
            role = enumValueOf<Lab9Role>(config.property("lab9.role").getString().uppercase()),
            gatewayId = config.property("lab9.gatewayId").getString(),
            redisUrl = config.property("lab9.redisUrl").getString(),
            channels = enumValueOf<Channels>(config.property("lab9.channels").getString().uppercase()),
            routing = enumValueOf<Routing>(config.property("lab9.routing").getString().uppercase()),
            blindGateway = config.property("lab9.blindGateway").getString(),
            replay = config.property("lab9.replay").getString().toBoolean(),
        )
    }
}

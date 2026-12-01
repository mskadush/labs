package labs.lab5.config

import io.ktor.server.config.ApplicationConfig

/**
 * The `lab5` section of `application.conf`.
 *
 * @property enabled whether the Elasticsearch sink consumer runs in this process.
 * @property bootstrap Kafka bootstrap servers, as seen from the host.
 * @property topic the Debezium topic of the disputes table.
 * @property group consumer group; named like the Connect sink's so the book's lag PromQL matches.
 * @property esUrl Elasticsearch base URL.
 * @property index Elasticsearch index; the topic name, as the Confluent sink would name it.
 */
data class Lab5Config(
    val enabled: Boolean,
    val bootstrap: String,
    val topic: String,
    val group: String,
    val esUrl: String,
    val index: String,
) {
    /**
     * Reads the section from the Ktor config.
     */
    companion object {
        /**
         * Reads the `lab5` section; a missing key fails startup.
         */
        fun from(config: ApplicationConfig): Lab5Config = Lab5Config(
            enabled = config.property("lab5.enabled").getString().toBoolean(),
            bootstrap = config.property("lab5.bootstrap").getString(),
            topic = config.property("lab5.topic").getString(),
            group = config.property("lab5.group").getString(),
            esUrl = config.property("lab5.esUrl").getString(),
            index = config.property("lab5.index").getString(),
        )
    }
}

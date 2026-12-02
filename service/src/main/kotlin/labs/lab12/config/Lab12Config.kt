package labs.lab12.config

import io.ktor.server.config.ApplicationConfig

/**
 * The `lab12` section of `application.conf`, one block per store.
 *
 * @property clickhouseUrl ClickHouse HTTP interface base URL.
 * @property clickhouseUser ClickHouse user.
 * @property clickhousePassword ClickHouse password.
 * @property neo4jUri Neo4j Bolt URI.
 * @property neo4jUser Neo4j user.
 * @property neo4jPassword Neo4j password, read from the `NEO4J_PASSWORD` alias.
 * @property scyllaContact Scylla contact point as `host:port`.
 * @property scyllaDatacenter local datacenter name the driver pins to.
 * @property vectorsUrl JDBC url of the pgvector database.
 * @property vectorsUser pgvector database user.
 * @property vectorsPassword pgvector password, read from the `DB_PASSWORD` alias.
 */
data class Lab12Config(
    val clickhouseUrl: String,
    val clickhouseUser: String,
    val clickhousePassword: String,
    val neo4jUri: String,
    val neo4jUser: String,
    val neo4jPassword: String,
    val scyllaContact: String,
    val scyllaDatacenter: String,
    val vectorsUrl: String,
    val vectorsUser: String,
    val vectorsPassword: String,
) {
    /**
     * Reads the section from the Ktor config.
     */
    companion object {
        /**
         * Reads the `lab12` section; a missing key fails startup.
         */
        fun from(config: ApplicationConfig): Lab12Config = Lab12Config(
            clickhouseUrl = config.property("lab12.clickhouse.url").getString(),
            clickhouseUser = config.property("lab12.clickhouse.user").getString(),
            clickhousePassword = config.property("lab12.clickhouse.password").getString(),
            neo4jUri = config.property("lab12.neo4j.uri").getString(),
            neo4jUser = config.property("lab12.neo4j.user").getString(),
            neo4jPassword = config.property("lab12.neo4j.password").getString(),
            scyllaContact = config.property("lab12.scylla.contact").getString(),
            scyllaDatacenter = config.property("lab12.scylla.datacenter").getString(),
            vectorsUrl = config.property("lab12.vectors.url").getString(),
            vectorsUser = config.property("lab12.vectors.user").getString(),
            vectorsPassword = config.property("lab12.vectors.password").getString(),
        )
    }
}

package labs.lab11

import io.ktor.server.config.ApplicationConfig

/**
 * The engine under test, named by `lab11.engine`.
 *
 * @property key the config key of the engine's block.
 */
enum class Engine(val key: String) {
    /**
     * Postgres over the Postgres JDBC driver.
     */
    PG("pg"),

    /**
     * MySQL over MySQL Connector/J.
     */
    MYSQL("mysql"),

    /**
     * CockroachDB over the Postgres JDBC driver.
     */
    CRDB("crdb"),

    /**
     * MongoDB over the Kotlin coroutine driver.
     */
    MONGO("mongo"),
}

/**
 * The selected engine's block of `application.conf`; only that block is read.
 */
sealed interface StoreConfig {
    /**
     * A JDBC engine.
     *
     * @property engine which of PG, MYSQL or CRDB.
     * @property url JDBC url.
     * @property user database user.
     * @property password database password, read from the `LAB11_PASSWORD` alias.
     * @property poolSize maximum Hikari pool size.
     */
    data class Jdbc(val engine: Engine, val url: String, val user: String, val password: String, val poolSize: Int) :
        StoreConfig

    /**
     * MongoDB.
     *
     * @property uri connection string.
     * @property database database name.
     */
    data class Mongo(val uri: String, val database: String) : StoreConfig

    /**
     * Reads the config.
     */
    companion object {
        /**
         * Reads `lab11.engine`, then that engine's block; an unknown engine or a missing key fails startup.
         */
        fun from(config: ApplicationConfig): StoreConfig {
            val name = config.property("lab11.engine").getString()
            val engine = requireNotNull(Engine.entries.firstOrNull { it.key == name }) {
                "lab11.engine: pg, mysql, crdb or mongo"
            }
            val block = config.config("lab11.${engine.key}")
            return when (engine) {
                Engine.MONGO -> Mongo(
                    uri = block.property("uri").getString(),
                    database = block.property("database").getString(),
                )

                Engine.PG, Engine.MYSQL, Engine.CRDB -> Jdbc(
                    engine = engine,
                    url = block.property("url").getString(),
                    user = block.property("user").getString(),
                    password = block.property("password").getString(),
                    poolSize = block.property("poolSize").getString().toInt(),
                )
            }
        }
    }
}

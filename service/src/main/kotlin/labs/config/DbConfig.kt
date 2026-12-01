package labs.config

import io.ktor.server.config.ApplicationConfig

/**
 * The `db` section of `application.conf`.
 *
 * @property url JDBC url of the Postgres database.
 * @property user database user.
 * @property password database password, read from the `DB_PASSWORD` alias.
 * @property poolSize maximum Hikari pool size.
 */
data class DbConfig(val url: String, val user: String, val password: String, val poolSize: Int) {
    /**
     * Reads the section from the Ktor config.
     */
    companion object {
        /**
         * Reads the `db` section; a missing key fails startup.
         */
        fun from(config: ApplicationConfig): DbConfig = DbConfig(
            url = config.property("db.url").getString(),
            user = config.property("db.user").getString(),
            password = config.property("db.password").getString(),
            poolSize = config.property("db.poolSize").getString().toInt(),
        )
    }
}

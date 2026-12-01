package labs.lab7

import io.ktor.server.config.ApplicationConfig

/**
 * The `lab7` section of `application.conf`, present only when the lab is switched on.
 *
 * @property citusUrl JDBC url of the Citus coordinator.
 * @property citusUser coordinator user.
 * @property citusPassword coordinator password, read from the `CITUS_DB_PASSWORD` alias.
 * @property citusPoolSize maximum size of the coordinator pool.
 */
data class Lab7Config(val citusUrl: String, val citusUser: String, val citusPassword: String, val citusPoolSize: Int) {
    /**
     * Reader for the `lab7` section.
     */
    companion object {
        /**
         * Returns null when `lab7.enabled` is false; Lab 7 then adds nothing to the service.
         */
        fun from(config: ApplicationConfig): Lab7Config? {
            if (!config.property("lab7.enabled").getString().toBoolean()) return null
            return Lab7Config(
                citusUrl = config.property("lab7.citus.url").getString(),
                citusUser = config.property("lab7.citus.user").getString(),
                citusPassword = config.property("lab7.citus.password").getString(),
                citusPoolSize = config.property("lab7.citus.poolSize").getString().toInt(),
            )
        }
    }
}

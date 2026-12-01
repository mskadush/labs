package labs.inbound.http

import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import labs.outbound.persistence.Database

/**
 * Lab 0 smoke endpoint: one cheap query, so k6 traffic shows up in the base panels.
 */
fun Route.pingRoutes(database: Database) {
    get("/ping") {
        val one = database.query { connection ->
            connection.createStatement().use { statement ->
                statement.executeQuery("SELECT 1").use { rows -> rows.next().let { rows.getInt(1) } }
            }
        }
        call.respondText("ok $one")
    }
}

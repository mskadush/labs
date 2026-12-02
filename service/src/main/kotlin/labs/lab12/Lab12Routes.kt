package labs.lab12

import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import labs.outbound.persistence.Database
import org.slf4j.LoggerFactory

private val log = LoggerFactory.getLogger("labs.lab12.Lab12Routes")

/**
 * Lab 12 endpoints that give Loki and Tempo something to show.
 *
 * `/lab12/disputes` is the unindexed merchant query of Lab 1 step 1, so its trace is nearly all database span.
 * `/lab12/duplicate` always fails with a duplicate key, so Loki gets ERROR lines.
 */
fun Route.lab12Routes(database: Database) {
    get("/lab12/disputes") {
        val merchantId = call.request.queryParameters["merchant_id"]?.toLongOrNull() ?: 1L
        val count = database.query { connection ->
            connection.prepareStatement("SELECT count(*) FROM disputes WHERE merchant_id = ?").use { statement ->
                statement.setLong(1, merchantId)
                statement.executeQuery().use { rows -> rows.next().let { rows.getLong(1) } }
            }
        }
        // WARN is the lowest level the service logs; the line proves trace_id reaches Loki.
        log.warn("listed disputes merchant_id={} count={}", merchantId, count)
        call.respondText("disputes $count")
    }
    get("/lab12/duplicate") {
        val disputeId = call.request.queryParameters["dispute_id"]?.toLongOrNull() ?: 1L
        throw DuplicateKeyException(disputeId)
    }
}

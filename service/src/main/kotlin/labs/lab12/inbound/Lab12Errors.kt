package labs.lab12.inbound

import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.response.respondText
import labs.lab12.outbound.ClickHouseRejectedException

/**
 * Answers 502 when ClickHouse refuses a query, since the fault is upstream and not an unhandled error.
 */
fun Application.lab12Errors() {
    install(StatusPages) {
        exception<ClickHouseRejectedException> { call, cause ->
            call.respondText(cause.message.orEmpty(), status = HttpStatusCode.BadGateway)
        }
    }
}

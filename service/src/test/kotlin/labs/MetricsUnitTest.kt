package labs

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.string.shouldContain
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import labs.inbound.http.metricsRoute

val MetricsUnitTest by testSuite {

    test("the scrape endpoint exposes the ktor request histogram") {
        testApplication {
            application {
                val registry = installMetrics()
                routing {
                    get("/x") { call.respondText("x") }
                    metricsRoute(registry)
                }
            }
            client.get("/x")
            client.get("/metrics").bodyAsText() shouldContain "ktor_http_server_requests_seconds_bucket"
        }
    }
}

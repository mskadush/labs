package labs.lab14

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe
import io.ktor.client.request.get
import io.ktor.http.HttpStatusCode
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication

val HealthRoutesUnitTest by testSuite {

    test("health answers 200 normally and 500 when failing") {
        testApplication {
            application { routing { healthRoutes(failing = false) } }
            client.get("/actuator/health").status shouldBe HttpStatusCode.OK
        }
        testApplication {
            application { routing { healthRoutes(failing = true) } }
            client.get("/actuator/health").status shouldBe HttpStatusCode.InternalServerError
        }
    }
}

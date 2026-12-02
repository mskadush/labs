package labs.lab14

import io.ktor.http.HttpStatusCode
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get

/**
 * Lab 14 health endpoint, the path the Swarm, Nomad and Kubernetes checks probe.
 *
 * With [failing] set the endpoint answers 500, which is how the bad-rollout image breaks on purpose.
 */
fun Route.healthRoutes(failing: Boolean) {
    get("/actuator/health") {
        if (failing) {
            call.respondText("DOWN", status = HttpStatusCode.InternalServerError)
        } else {
            call.respondText("UP")
        }
    }
}

package labs.lab10

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.HttpStatusCode
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import labs.lab10.inbound.http.s3HookRoute
import java.util.UUID

val S3HookRouteUnitTest by testSuite {
    val id = UUID.fromString("0f3c1e0e-6a53-4b4e-9d57-0c5f3b1f6a11")

    test("the webhook route decodes a bucket event and hands the post id on") {
        val seen = mutableListOf<UUID>()
        val body = buildJsonObject {
            putJsonArray("Records") {
                addJsonObject { putJsonObject("s3") { putJsonObject("object") { put("key", "uploads/$id") } } }
            }
        }.toString()
        testApplication {
            application { routing { s3HookRoute { seen.add(it) } } }
            client.post("/hooks/s3") { setBody(body) }.status shouldBe HttpStatusCode.OK
        }
        seen shouldBe listOf(id)
    }

    test("an unreadable body is rejected") {
        testApplication {
            application { routing { s3HookRoute { } } }
            client.post("/hooks/s3") { setBody("not json") }.status shouldBe HttpStatusCode.UnprocessableEntity
        }
    }
}

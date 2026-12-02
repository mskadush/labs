package labs.lab10

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import labs.lab10.inbound.http.S3Event
import java.util.UUID

private val json = Json { ignoreUnknownKeys = true }
private val id = UUID.fromString("0f3c1e0e-6a53-4b4e-9d57-0c5f3b1f6a11")

private fun event(vararg keys: String) = buildJsonObject {
    put("EventName", "s3:ObjectCreated:Put")
    putJsonArray("Records") {
        keys.forEach { key ->
            addJsonObject {
                putJsonObject("s3") {
                    putJsonObject("bucket") { put("name", "media") }
                    putJsonObject("object") { put("key", key) }
                }
            }
        }
    }
}.toString()

val S3EventUnitTest by testSuite {

    test("an object under uploads/ names its post") {
        json.decodeFromString<S3Event>(event("uploads/$id")).uploadedPostIds() shouldBe listOf(id)
    }

    test("other prefixes and non-uuid names are skipped") {
        val parsed = json.decodeFromString<S3Event>(event("$id/w640.webp", "uploads/not-a-uuid"))
        parsed.uploadedPostIds().shouldBeEmpty()
    }

    test("a body without records yields nothing") {
        val body = buildJsonObject { put("EventName", "s3:TestEvent") }.toString()
        json.decodeFromString<S3Event>(body).uploadedPostIds().shouldBeEmpty()
    }
}

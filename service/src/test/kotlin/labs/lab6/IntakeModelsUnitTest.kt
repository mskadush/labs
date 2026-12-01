package labs.lab6

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

val IntakeModelsUnitTest by testSuite {

    test("an intake message survives the Kafka round trip") {
        val message = IntakeMessage("6f1c2c9e-0c53-4a54-9b8e-1f1f0c0f9d11", 7, 42)
        Json.decodeFromString<IntakeMessage>(Json.encodeToString(message)) shouldBe message
    }

    test("a rejected status carries its reason and no dispute id") {
        val text = Json.encodeToString(IntakeStatus("REJECTED", reason = DisputeWriter.ALREADY_OPEN))
        Json.decodeFromString<IntakeStatus>(text) shouldBe IntakeStatus("REJECTED", null, "already open")
    }
}

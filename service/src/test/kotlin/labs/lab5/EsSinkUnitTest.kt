package labs.lab5

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpStatusCode
import io.micrometer.core.instrument.simple.SimpleMeterRegistry
import labs.lab5.outbound.Change
import labs.lab5.outbound.EsClient
import labs.lab5.outbound.EsSink
import labs.lab5.outbound.bulkBody
import labs.lab5.outbound.documentId
import org.apache.kafka.clients.consumer.ConsumerRecord
import org.apache.kafka.clients.consumer.MockConsumer
import org.apache.kafka.clients.consumer.OffsetResetStrategy
import org.apache.kafka.common.TopicPartition

private const val TOPIC = "lab.public.disputes"

val EsSinkUnitTest by testSuite {

    test("the key id becomes the document id, object or bare") {
        documentId("""{"id":42}""") shouldBe "42"
        documentId("7") shouldBe "7"
    }

    test("a bulk body indexes rows and deletes tombstones by id") {
        val changes = listOf(Change("""{"id":1}""", """{"id":1,"status":"OPEN"}"""), Change("""{"id":2}""", null))
        val body = bulkBody("ix", changes)
        body shouldBe """{"index":{"_index":"ix","_id":"1"}}
{"id":1,"status":"OPEN"}
{"delete":{"_index":"ix","_id":"2"}}
"""
    }

    test("pause stops indexing and resume indexes the backlog") {
        val bodies = mutableListOf<String>()
        val engine = MockEngine { request ->
            bodies += String(request.body.toByteArray())
            respond("""{"errors":false,"items":[]}""", HttpStatusCode.OK)
        }
        val tp = TopicPartition(TOPIC, 0)
        val consumer = MockConsumer<String, String>(OffsetResetStrategy.EARLIEST)
        consumer.assign(listOf(tp))
        consumer.updateBeginningOffsets(mapOf(tp to 0L))
        val sink = EsSink(consumer, EsClient(HttpClient(engine), "http://es", TOPIC), TOPIC, SimpleMeterRegistry())

        sink.pause()
        consumer.addRecord(ConsumerRecord(TOPIC, 0, 0L, """{"id":5}""", """{"id":5,"status":"OPEN"}"""))
        sink.step()
        bodies.size shouldBe 0

        sink.resume()
        sink.step()
        bodies.size shouldBe 1
        bodies.single() shouldContain """"_id":"5""""
    }
}

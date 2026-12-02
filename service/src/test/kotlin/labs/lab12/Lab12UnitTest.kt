package labs.lab12

import com.datastax.oss.driver.api.core.uuid.Uuids
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpStatusCode
import io.micrometer.core.instrument.simple.SimpleMeterRegistry
import kotlinx.coroutines.runBlocking
import labs.lab12.outbound.ClickHouseClient
import labs.lab12.outbound.ClickHouseRejectedException
import labs.lab12.outbound.FeedEntry
import labs.lab12.outbound.Lab12Metrics
import labs.lab12.outbound.mergeFeeds
import labs.lab12.outbound.parseRows
import labs.lab12.outbound.recall
import labs.lab12.outbound.scalarLong
import java.util.UUID

private fun entry(author: Long) = FeedEntry(Uuids.timeBased(), UUID.randomUUID(), author)

val Lab12UnitTest by testSuite {

    test("recall is the share of the exact top k that the index also returns") {
        recall(listOf(1, 2, 3, 4), listOf(1, 2, 9, 8)) shouldBe 0.5
        recall(listOf(1, 2), listOf(2, 1)) shouldBe 1.0
        recall(emptyList(), listOf(1)) shouldBe 1.0
    }

    test("merged feeds are newest first and capped") {
        val old = entry(1)
        Thread.sleep(2)
        val mid = entry(2)
        Thread.sleep(2)
        val new = entry(3)
        mergeFeeds(listOf(listOf(old), listOf(new, mid)), 2) shouldBe listOf(new, mid)
    }

    test("ClickHouse JSON rows parse and a quoted UInt64 reads as a number") {
        val rows = parseRows("""{"meta":[],"data":[{"count()":"42"}],"rows":1}""")
        rows.scalarLong() shouldBe 42L
    }

    test("the ClickHouse client posts the SQL and returns the scalar") {
        val seen = mutableListOf<String>()
        val engine = MockEngine { request ->
            seen += String(request.body.toByteArray())
            respond("""{"data":[{"n":"7"}]}""", HttpStatusCode.OK)
        }
        runBlocking { ClickHouseClient(HttpClient(engine), "http://ch", "u", "p").scalar("SELECT 7") } shouldBe 7L
        seen.single() shouldBe "SELECT 7"
    }

    test("a ClickHouse error reply is rejected") {
        val engine = MockEngine { respond("Code: 60", HttpStatusCode.NotFound) }
        val client = ClickHouseClient(HttpClient(engine), "http://ch", "u", "p")
        val rejected = runCatching { runBlocking { client.scalar("x") } }
        (rejected.exceptionOrNull() is ClickHouseRejectedException) shouldBe true
    }

    test("timed records the query under its lab and variant") {
        val registry = SimpleMeterRegistry()
        val result = runBlocking { Lab12Metrics(registry).timed("c", "pg") { 5 } }
        result.value shouldBe 5
        val search = registry.find("lab12.query").tag("lab", "c").tag("variant", "pg")
        val timer = search.timer()
        timer?.count() shouldBe 1L
    }
}

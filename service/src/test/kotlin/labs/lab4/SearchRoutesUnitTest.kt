package labs.lab4

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication

private class FakeStore : SearchStore {
    var lastMode: SearchMode? = null
    var lastThreshold: Double? = null

    override suspend fun searchNotes(q: String, mode: SearchMode, limit: Int): List<DisputeHit> {
        lastMode = mode
        return listOf(DisputeHit(7, 0.5, "refund $q"))
    }

    override suspend fun searchMerchants(q: String, limit: Int, threshold: Double?): List<MerchantHit> {
        lastThreshold = threshold
        return listOf(MerchantHit(1, "Sky Air 1", 0.6))
    }

    override suspend fun updateStatus(id: Long, status: String): Int = 1
}

val SearchRoutesUnitTest by testSuite {

    test("the pattern escapes LIKE wildcards so user text matches literally") {
        likePattern("50%_off\\") shouldBe "%50\\%\\_off\\\\%"
    }

    test("dispute search defaults to full text and ilike mode is opt in") {
        val store = FakeStore()
        testApplication {
            application { routing { searchRoutes(store) } }
            client.get("/disputes/search?q=flight").bodyAsText() shouldContain "\"id\":7"
            store.lastMode shouldBe SearchMode.FTS
            client.get("/disputes/search?q=flight&mode=ilike")
            store.lastMode shouldBe SearchMode.ILIKE
        }
    }

    test("a missing q is a 400 and the merchant threshold is passed through") {
        val store = FakeStore()
        testApplication {
            application { routing { searchRoutes(store) } }
            client.get("/disputes/search").status shouldBe HttpStatusCode.BadRequest
            client.get("/merchants/search?q=skyln&threshold=0.2").bodyAsText() shouldContain "Sky Air 1"
            store.lastThreshold shouldBe 0.2
        }
    }

    test("the status update route reports the rows changed") {
        testApplication {
            application { routing { searchRoutes(FakeStore()) } }
            client.post("/lab4/disputes/5/status?to=RESOLVED").bodyAsText() shouldBe "updated 1"
        }
    }
}

package labs.lab11

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import java.time.Instant

private object FakeStore : DisputeStore {
    override suspend fun findForMerchant(merchantId: Long, status: String, from: Instant, to: Instant) =
        listOf(DisputeRow(merchantId, 7, status, Instant.EPOCH))

    override suspend fun get(id: Long) = if (id == 1L) DisputeRow(1, 7, "OPEN", Instant.EPOCH) else null

    override suspend fun open(transactionId: Long, consumerId: Long, merchantId: Long) = WriteResult.DUPLICATE_OPEN

    override suspend fun setStatus(id: Long, status: String) = WriteResult.DONE
}

val Lab11RoutesUnitTest by testSuite {

    test("the list route prints one line per row") {
        testApplication {
            application { routing { lab11Routes(FakeStore) } }
            val response = client.get(
                "/merchants/42/disputes?status=OPEN&from=2026-01-01T00:00:00Z&to=2026-02-01T00:00:00Z",
            )
            response.status shouldBe HttpStatusCode.OK
            response.bodyAsText() shouldContain "42,7,OPEN,1970-01-01T00:00:00Z"
        }
    }

    test("a second open dispute answers 409") {
        testApplication {
            application { routing { lab11Routes(FakeStore) } }
            client.post("/disputes?transactionId=1&consumerId=2&merchantId=3").status shouldBe HttpStatusCode.Conflict
        }
    }

    test("reading an unknown dispute answers 404") {
        testApplication {
            application { routing { lab11Routes(FakeStore) } }
            client.get("/disputes/1").status shouldBe HttpStatusCode.OK
            client.get("/disputes/2").status shouldBe HttpStatusCode.NotFound
        }
    }
}

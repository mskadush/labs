package labs.lab1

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

    override suspend fun open(transactionId: Long, consumerId: Long, merchantId: Long) = WriteResult.DUPLICATE_OPEN

    override suspend fun setStatus(id: Long, status: String) = WriteResult.DONE
}

val DisputeRoutesUnitTest by testSuite {

    test("the list route passes the query to the finder and prints one line per row") {
        testApplication {
            application {
                routing { lab1Routes(FakeStore) }
            }
            val response = client.get(
                "/merchants/42/disputes?status=OPEN&from=2026-01-01T00:00:00Z&to=2026-02-01T00:00:00Z",
            )
            response.status shouldBe HttpStatusCode.OK
            response.bodyAsText() shouldContain "42,7,OPEN,1970-01-01T00:00:00Z"
        }
    }

    test("a second open dispute answers 409") {
        testApplication {
            application { routing { lab1Routes(FakeStore) } }
            client.post("/disputes?transactionId=1&consumerId=2&merchantId=3").status shouldBe HttpStatusCode.Conflict
        }
    }
}

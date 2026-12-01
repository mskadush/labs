package labs.lab2

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe
import io.micrometer.core.instrument.simple.SimpleMeterRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import labs.lab2.cache.CaffeineDisputeCache
import java.time.Duration

private class FakeStore : DisputeStore {
    @Volatile
    private var row = Dispute(1, 1, 1, 1, "OPEN", null, 0)

    override suspend fun find(id: Long): Dispute = row

    override suspend fun changeStatus(id: Long, status: String): Dispute =
        row.copy(status = status, version = row.version + 1).also { row = it }
}

val DisputeServiceUnitTest by testSuite {

    test("an update evicts the cached copy") {
        val service = DisputeService(FakeStore(), CaffeineDisputeCache(Duration.ofSeconds(60)), SimpleMeterRegistry())
        service.get(1)?.status shouldBe "OPEN"
        service.changeStatus(1, "RESOLVED")
        service.get(1)?.status shouldBe "RESOLVED"
    }

    test("a slow read puts the old row back after the eviction") {
        val service = DisputeService(FakeStore(), CaffeineDisputeCache(Duration.ofSeconds(60)), SimpleMeterRegistry())
        withContext(Dispatchers.Default) {
            val slow = async { service.get(1, slowMillis = 300) }
            delay(100)
            service.changeStatus(1, "RESOLVED")
            slow.await()
        }
        service.get(1)?.status shouldBe "OPEN"
    }
}

package labs.lab9

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe

val Lab9UnitTest by testSuite {

    test("a delivery survives the pub/sub wire form, even with the separator in the data") {
        val delivery = Delivery(42, "1700000000000-3", 1700000000123, "7:OPEN|x")
        Delivery.decode(delivery.encode()) shouldBe delivery
    }

    test("stream ids order by millis, then sequence") {
        (StreamId.parse("9-0") < StreamId.parse("10-0")) shouldBe true
        (StreamId.parse("10-2") > StreamId.parse("10-1")) shouldBe true
        StreamId.parse("10") shouldBe StreamId(10, 0)
    }
}

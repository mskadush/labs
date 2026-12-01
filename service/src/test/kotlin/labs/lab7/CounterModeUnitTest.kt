package labs.lab7

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe

val CounterModeUnitTest by testSuite {

    test("a mode parses by name, ignoring case") {
        CounterMode.parse("Slots") shouldBe CounterMode.SLOTS
    }

    test("an unknown mode is null") {
        CounterMode.parse("sharded").shouldBeNull()
    }
}

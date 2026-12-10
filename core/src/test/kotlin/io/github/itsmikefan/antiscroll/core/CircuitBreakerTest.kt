package io.github.itsmikefan.antiscroll.core

import kotlin.test.*

class CircuitBreakerTest {
    private var now = 0L
    private val breaker = CircuitBreaker({ now })

    @Test
    fun thirdBounceWithinTwentySecondsTrips() {
        assertFalse(breaker.onBounce())
        now += 8_000
        assertFalse(breaker.onBounce())
        now += 8_000
        assertTrue(breaker.onBounce())
        now += 1_000
        assertFalse(breaker.onBounce()) // starts counting again after a trip
    }

    @Test
    fun spreadOutBouncesDoNotTrip() {
        repeat(5) {
            assertFalse(breaker.onBounce())
            now += 11_000
        }
    }

    @Test
    fun safeScreenRightAfterABounceTrips() {
        assertFalse(breaker.onSafeScreen()) // no bounce yet
        breaker.onBounce()
        now += 500
        assertTrue(breaker.onSafeScreen())
        breaker.onBounce()
        now += 5_000
        assertFalse(breaker.onSafeScreen()) // user navigated there later on purpose
    }
}

package com.u1.slicer

import org.junit.Assert.*
import org.junit.Test

class LongOpPromotionTest {
    @Test fun promotionAlwaysPrecedesStopDecision() {
        for (stop in listOf(false, true)) {
            var calls = 0
            assertEquals(stop, LongOpService.promoteOrStop(stop, { calls++ }, { false }, { fail() }))
            assertEquals(1, calls)
            val denial = IllegalStateException()
            var logged = false
            assertTrue(LongOpService.promoteOrStop(stop, { throw denial }, { it === denial }, { logged = true }))
            assertTrue(logged)
        }
    }

    @Test fun unrelatedFailuresPropagate() {
        val failure = IllegalStateException()
        assertSame(failure, assertThrows(IllegalStateException::class.java) {
            LongOpService.promoteOrStop(false, { throw failure }, { false }, { fail() })
        })
    }
}

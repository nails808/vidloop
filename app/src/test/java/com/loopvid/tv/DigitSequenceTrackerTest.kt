package com.loopvid.tv

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DigitSequenceTrackerTest {
    @Test
    fun `completes after 1 3 3 7 within timeout`() {
        val tracker = DigitSequenceTracker()
        assertFalse(tracker.onDigit(1, 0))
        assertFalse(tracker.onDigit(3, 500))
        assertFalse(tracker.onDigit(3, 1_000))
        assertTrue(tracker.onDigit(7, 1_500))
    }

    @Test
    fun `timeout resets progress`() {
        val tracker = DigitSequenceTracker(timeoutMs = 3_000)
        assertFalse(tracker.onDigit(1, 0))
        assertFalse(tracker.onDigit(3, 3_001))
        assertFalse(tracker.onDigit(3, 3_500))
        assertFalse(tracker.onDigit(7, 4_000))
    }

    @Test
    fun `wrong digit resets progress`() {
        val tracker = DigitSequenceTracker()
        assertFalse(tracker.onDigit(1, 0))
        assertFalse(tracker.onDigit(3, 100))
        assertFalse(tracker.onDigit(2, 200))
        assertFalse(tracker.onDigit(3, 300))
        assertFalse(tracker.onDigit(7, 400))
    }

    @Test
    fun `wrong digit equal to first digit starts a new attempt`() {
        val tracker = DigitSequenceTracker()
        assertFalse(tracker.onDigit(1, 0))
        assertFalse(tracker.onDigit(3, 100))
        assertFalse(tracker.onDigit(1, 200))
        assertFalse(tracker.onDigit(3, 300))
        assertFalse(tracker.onDigit(3, 400))
        assertTrue(tracker.onDigit(7, 500))
    }

    @Test
    fun `completion resets so sequence can be entered again`() {
        val tracker = DigitSequenceTracker()
        listOf(1, 3, 3, 7).forEachIndexed { index, digit ->
            val isLast = index == 3
            assertEqualsBool(isLast, tracker.onDigit(digit, index * 100L))
        }
        assertFalse(tracker.onDigit(1, 1_000))
        assertFalse(tracker.onDigit(3, 1_100))
        assertFalse(tracker.onDigit(3, 1_200))
        assertTrue(tracker.onDigit(7, 1_300))
    }

    private fun assertEqualsBool(expected: Boolean, actual: Boolean) {
        if (expected != actual) throw AssertionError("expected=$expected actual=$actual")
    }
}

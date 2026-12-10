package com.loopvid.tv

import android.view.KeyEvent

/** Maps TV remote digit keys (including numpad keys) to digits 0-9. */
internal fun digitForKeyCode(keyCode: Int): Int? = when (keyCode) {
    KeyEvent.KEYCODE_0, KeyEvent.KEYCODE_NUMPAD_0 -> 0
    KeyEvent.KEYCODE_1, KeyEvent.KEYCODE_NUMPAD_1 -> 1
    KeyEvent.KEYCODE_2, KeyEvent.KEYCODE_NUMPAD_2 -> 2
    KeyEvent.KEYCODE_3, KeyEvent.KEYCODE_NUMPAD_3 -> 3
    KeyEvent.KEYCODE_4, KeyEvent.KEYCODE_NUMPAD_4 -> 4
    KeyEvent.KEYCODE_5, KeyEvent.KEYCODE_NUMPAD_5 -> 5
    KeyEvent.KEYCODE_6, KeyEvent.KEYCODE_NUMPAD_6 -> 6
    KeyEvent.KEYCODE_7, KeyEvent.KEYCODE_NUMPAD_7 -> 7
    KeyEvent.KEYCODE_8, KeyEvent.KEYCODE_NUMPAD_8 -> 8
    KeyEvent.KEYCODE_9, KeyEvent.KEYCODE_NUMPAD_9 -> 9
    else -> null
}

/**
 * Detects the hidden 1-3-3-7 mode toggle.
 *
 * A gap longer than [timeoutMs] between digits, or a wrong digit, resets
 * progress. A wrong digit that is itself the first digit starts a new attempt.
 */
internal class DigitSequenceTracker(
    private val timeoutMs: Long = DEFAULT_TIMEOUT_MS,
) {
    private var matchedCount = 0
    private var lastDigitAtMs = 0L

    /** Returns true exactly once when the full sequence has been entered. */
    fun onDigit(digit: Int, nowMs: Long): Boolean {
        if (matchedCount > 0 && nowMs - lastDigitAtMs > timeoutMs) {
            reset()
        }
        lastDigitAtMs = nowMs

        matchedCount = when {
            digit == SEQUENCE[matchedCount] -> matchedCount + 1
            digit == SEQUENCE[0] -> 1
            else -> 0
        }

        return if (matchedCount == SEQUENCE.size) {
            reset()
            true
        } else {
            false
        }
    }

    fun reset() {
        matchedCount = 0
    }

    private companion object {
        const val DEFAULT_TIMEOUT_MS = 3_000L
        val SEQUENCE = intArrayOf(1, 3, 3, 7)
    }
}

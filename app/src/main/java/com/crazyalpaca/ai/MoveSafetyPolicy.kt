package com.crazyalpaca.ai

/**
 * Final safety gate before an accessibility gesture is dispatched.
 * Live automation only taps when the current observed board + tray already
 * contain a complete matching triple.
 */
internal object MoveSafetyPolicy {
    fun shouldTap(expectedMatches: Int, observedTraySize: Int): Boolean =
        expectedMatches >= 3 && observedTraySize in 0..7
}

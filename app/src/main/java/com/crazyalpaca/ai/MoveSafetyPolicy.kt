package com.crazyalpaca.ai

/**
 * Final guard immediately before dispatching an accessibility gesture.
 * The planner must prove a complete triple from this scan; additionally,
 * the selected physical tile must be exposed, confidently recognized and
 * have finite screen coordinates.
 */
internal object MoveSafetyPolicy {
    fun shouldTap(move: GameSolver.Move, observedTraySize: Int): Boolean {
        val tile = move.tile
        return move.expectedMatches >= 3 &&
            tile.tripleVerified &&
            observedTraySize in 0..7 &&
            tile.available &&
            tile.confidence >= GameSolver.MIN_CONFIDENCE &&
            tile.screenX.isFinite() &&
            tile.screenY.isFinite() &&
            tile.screenX >= 0f &&
            tile.screenY >= 0f
    }

    // Kept for focused count-policy unit tests; production uses the Move overload.
    fun shouldTap(expectedMatches: Int, observedTraySize: Int): Boolean =
        expectedMatches >= 3 && observedTraySize in 0..7
}

package com.crazyalpaca.ai

/**
 * Strict triple-only planner.
 *
 * A tap is returned only when the current screenshot proves that the tile
 * belongs to a set that can be completed using the currently exposed board
 * tiles plus the live tray. No pair-building, singleton setup, or guessing.
 * The scanner must take a fresh screenshot after every tap.
 */
class GameSolver {
    data class Tile(
        val id: Int, val name: String, val row: Int, val column: Int,
        val confidence: Float, val available: Boolean = true,
        val screenX: Float = Float.NaN, val screenY: Float = Float.NaN
    )
    data class Move(val tile: Tile, val expectedMatches: Int, val score: Float)

    fun findBestMove(
        board: List<Tile>,
        tray: List<String> = emptyList(),
        orderTarget: String? = null
    ): Move? {
        if (tray.size > TRAY_CAPACITY) return null

        val visible = board.filter {
            it.available && it.confidence >= MIN_CONFIDENCE &&
                it.name.isNotBlank() && !it.name.startsWith(UNKNOWN_PREFIX) &&
                it.screenX.isFinite() && it.screenY.isFinite()
        }
        if (visible.isEmpty()) return null

        val boardCounts = visible.groupingBy { normalize(it.name) }.eachCount()
        val rackCounts = tray.filterNot { it.startsWith(UNKNOWN_PREFIX) }
            .groupingBy { normalize(it) }.eachCount()
        val occupied = tray.size

        // Candidate must be completable entirely from tiles visible right now
        // and matching items already in the tray. Check remaining tray capacity
        // for every intermediate tap, not just the final matching tap.
        val candidates = boardCounts.keys.mapNotNull { type ->
            if (type == UNKNOWN_TYPE) return@mapNotNull null
            val inTray = rackCounts[type] ?: 0
            val onBoard = boardCounts[type] ?: 0
            val needed = (3 - inTray).coerceAtLeast(0)
            if (needed == 0 || onBoard < needed) return@mapNotNull null
            if (occupied + needed > TRAY_CAPACITY) return@mapNotNull null
            Triple(type, inTray, onBoard)
        }
        if (candidates.isEmpty()) return null

        val preferred = normalize(orderTarget ?: "")

        // Phase 1: clear complete triples that are all visible on the board.
        // Never start a pair or singleton from another type while any such
        // board triple remains. Only after this list is empty do we consider
        // completing a triple with tiles already sitting in the tray.
        val visibleTriples = candidates.filter { it.third >= 3 }
        val pool = if (visibleTriples.isNotEmpty()) visibleTriples else candidates
        val chosenType = pool.maxWithOrNull(
            compareBy<Triple<String, Int, Int>> { if (it.third >= 3) 1 else 0 }
                .thenBy { it.second }
                .thenBy { it.third }
                .thenBy { if (it.first == preferred) 1 else 0 }
                .thenBy { if (it.first == DIAMOND_TYPE) 1 else 0 }
        )?.first ?: return null

        val chosen = visible.asSequence()
            .filter { normalize(it.name) == chosenType }
            .maxByOrNull { it.confidence } ?: return null

        return Move(
            tile = chosen,
            expectedMatches = (rackCounts[chosenType] ?: 0) + (boardCounts[chosenType] ?: 0),
            score = 10000f + (rackCounts[chosenType] ?: 0) * 100f +
                (boardCounts[chosenType] ?: 0)
        )
    }

    /** Kept for the controller lifecycle; the strict planner is stateless. */
    fun reset() = Unit

    private fun normalize(value: String): String =
        value.trim().lowercase().ifBlank { UNKNOWN_TYPE }

    companion object {
        const val MIN_CONFIDENCE = 0.78f
        private const val TRAY_CAPACITY = 7
        private const val UNKNOWN_PREFIX = "__unknown_tray_"
        private const val UNKNOWN_TYPE = "__unknown__"
        private const val DIAMOND_TYPE = "diamond"
    }
}

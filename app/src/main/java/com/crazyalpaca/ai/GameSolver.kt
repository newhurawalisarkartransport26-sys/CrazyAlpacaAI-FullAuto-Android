package com.crazyalpaca.ai

class GameSolver {
    data class Tile(
        val id: Int,
        val name: String,
        val row: Int,
        val column: Int,
        val confidence: Float,
        val available: Boolean = true,
        val screenX: Float = Float.NaN,
        val screenY: Float = Float.NaN
    )
    data class Move(val tile: Tile, val expectedMatches: Int, val score: Float)
    private val selectedTiles = mutableListOf<Tile>()

    fun findBestMove(board: List<Tile>, tray: List<String> = emptyList()): Move? {
        val available = board.filter {
            it.available && it.confidence >= MIN_CONFIDENCE &&
                it.screenX.isFinite() && it.screenY.isFinite()
        }
        if (available.isEmpty()) return null

        val trayCounts = tray.groupingBy { it }.eachCount()
        val boardCounts = available.groupingBy { it.name }.eachCount()

        // First take only moves that can finish a triple immediately.
        val immediate = available.mapNotNull { tile ->
            val inTray = trayCounts[tile.name] ?: 0
            val onBoard = boardCounts[tile.name] ?: 0
            val safe = when {
                inTray >= 2 -> true
                inTray == 1 && onBoard >= 2 -> true
                inTray == 0 && onBoard >= 3 -> true
                else -> false
            }
            if (!safe) return@mapNotNull null
            val score = when {
                inTray >= 2 -> 120f
                inTray == 1 -> 105f
                else -> 95f
            } * tile.confidence.coerceIn(0f, 1f) + onBoard * 3f
            Move(tile, inTray + onBoard, score)
        }.maxByOrNull { it.score }

        if (immediate != null) return immediate

        // If no triple is exposed, stage only a small number of pairs. This
        // allows newly uncovered tiles to complete them while preserving at
        // least two free tray slots instead of blindly filling all seven.
        if (tray.size >= MAX_STAGING_TRAY_SIZE) return null
        return available.mapNotNull { tile ->
            val inTray = trayCounts[tile.name] ?: 0
            val onBoard = boardCounts[tile.name] ?: 0
            val canStage = (inTray == 0 && onBoard >= 2) ||
                (inTray == 1 && onBoard >= 1)
            if (!canStage) return@mapNotNull null

            val base = if (inTray == 1) 72f else 55f
            val score = base + onBoard * 4f +
                tile.confidence.coerceIn(0f, 1f) * 10f - tray.size * 2f
            Move(tile, inTray + onBoard, score)
        }.maxByOrNull { it.score }
    }

    fun recordSelection(tile: Tile) { selectedTiles.add(tile) }
    fun getSelectedTiles(): List<Tile> = selectedTiles.toList()
    fun reset() { selectedTiles.clear() }

    companion object {
        const val MIN_CONFIDENCE = 0.88f
        private const val MAX_STAGING_TRAY_SIZE = 5
    }
}

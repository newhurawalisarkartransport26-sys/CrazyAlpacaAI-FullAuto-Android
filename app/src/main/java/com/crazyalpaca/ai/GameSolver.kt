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

        return available.mapNotNull { tile ->
            val inTray = trayCounts[tile.name] ?: 0
            val onBoard = boardCounts[tile.name] ?: 0
            // Only select when this move can complete a triple. This avoids
            // speculative taps that could fill the seven-slot tray.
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
    }

    fun recordSelection(tile: Tile) { selectedTiles.add(tile) }
    fun getSelectedTiles(): List<Tile> = selectedTiles.toList()
    fun reset() { selectedTiles.clear() }

    companion object { const val MIN_CONFIDENCE = 0.88f }
}

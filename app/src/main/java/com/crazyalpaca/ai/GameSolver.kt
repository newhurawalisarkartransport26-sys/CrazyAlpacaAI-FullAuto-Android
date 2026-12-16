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

    data class Move(
        val tile: Tile,
        val expectedMatches: Int,
        val score: Float
    )

    private val selectedTiles = mutableListOf<Tile>()

    fun findBestMove(board: List<Tile>, tray: List<String> = emptyList()): Move? {
        val availableTiles = board.filter {
            it.available && it.confidence >= MIN_CONFIDENCE &&
                it.screenX.isFinite() && it.screenY.isFinite()
        }
        if (availableTiles.isEmpty()) return null

        val trayCounts = tray.groupingBy { it }.eachCount()
        val boardCounts = availableTiles.groupingBy { it.name }.eachCount()

        return availableTiles.mapNotNull { tile ->
            val currentCount = trayCounts[tile.name] ?: 0
            val boardCount = boardCounts[tile.name] ?: 0
            val projectedCount = currentCount + boardCount.coerceAtMost(3)
            // Prefer moves that complete a set immediately. If a set cannot
            // be completed, avoid filling a nearly-full tray with a new type.
            val score = when {
                currentCount >= 2 -> 120f
                currentCount == 1 && boardCount >= 2 -> 105f
                boardCount >= 3 -> 95f
                currentCount == 0 && boardCount == 2 -> 55f
                currentCount == 0 && boardCount == 1 -> 10f
                else -> 25f
            } * tile.confidence.coerceIn(0f, 1f)
            if (projectedCount >= 3 || currentCount < 2) {
                Move(tile, projectedCount, score)
            } else null
        }.maxByOrNull { it.score }
    }

    fun recordSelection(tile: Tile) {
        selectedTiles.add(tile)
    }

    fun getSelectedTiles(): List<Tile> = selectedTiles.toList()

    fun reset() {
        selectedTiles.clear()
    }

    companion object {
        const val MIN_CONFIDENCE = 0.88f
    }
}

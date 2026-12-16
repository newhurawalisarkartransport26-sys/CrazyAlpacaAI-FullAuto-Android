
package com.crazyalpaca.ai

class GameSolver {

    data class Tile(
        val id: Int,
        val name: String,
        val row: Int,
        val column: Int,
        val confidence: Float,
        val available: Boolean = true
    )

    data class Move(
        val tile: Tile,
        val expectedMatches: Int,
        val score: Float
    )

    private val selectedTiles = mutableListOf<Tile>()

    fun findBestMove(
        board: List<Tile>,
        tray: List<String> = emptyList()
    ): Move? {

        val availableTiles = board.filter {
            it.available
        }

        if (availableTiles.isEmpty()) return null

        val trayCounts = tray.groupingBy {
            it
        }.eachCount()

        return availableTiles
            .map { tile ->

                val currentCount =
                    trayCounts[tile.name] ?: 0

                val expectedMatches =
                    currentCount + 1

                val score = when (expectedMatches) {
                    3 -> 100f
                    2 -> 60f
                    else -> 20f
                } * tile.confidence.coerceIn(0f, 1f)

                Move(
                    tile = tile,
                    expectedMatches = expectedMatches,
                    score = score
                )
            }
            .maxByOrNull {
                it.score
            }
    }

    fun recordSelection(tile: Tile) {
        selectedTiles.add(tile)
    }

    fun getSelectedTiles(): List<Tile> {
        return selectedTiles.toList()
    }

    fun reset() {
        selectedTiles.clear()
    }
}

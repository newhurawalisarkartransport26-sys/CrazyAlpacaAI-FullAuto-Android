package com.crazyalpaca.ai

class AlpacaSolver {

    fun findBestMove(board: GameBoard): GameTile? {

        val tiles = board.visibleTiles()

        if (tiles.isEmpty()) return null

        // Prioritize a tile type that has the
        // largest number of visible matches.
        val counts = board.countByType()

        val bestType = counts.maxByOrNull {
            it.value
        }?.key ?: return null

        return tiles.firstOrNull {
            it.type == bestType
        }
    }

    fun getMatchCount(board: GameBoard): Int {
        return board.countByType()
            .values
            .count { it >= 3 }
    }
}

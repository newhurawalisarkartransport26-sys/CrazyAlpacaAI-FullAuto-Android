package com.crazyalpaca.ai

import android.graphics.Bitmap

/**
 * Compatibility recognizer for callers using the original Alpaca API.
 * Uses the same exposed-face detector as the live automatic solver.
 */
class BoardRecognizer {
    private val detector = BoardDetector()
    private val recognizer = TileRecognizer()

    fun analyze(bitmap: Bitmap): GameBoard {
        val cells = detector.detectVisibleTiles(bitmap)
        return try {
            val matches = recognizer.recognizeBatch(cells.map { it.image })
            val tiles = cells.mapIndexedNotNull { index, cell ->
                val match = matches[index] ?: return@mapIndexedNotNull null
                GameTile(
                    id = cell.bounds.centerY() * 4096 + cell.bounds.centerX(),
                    type = match.name,
                    x = cell.bounds.exactCenterX(),
                    y = cell.bounds.exactCenterY(),
                    visible = true
                )
            }
            GameBoard(tiles, bitmap.width, bitmap.height)
        } finally {
            detector.releaseCells(cells)
        }
    }

    fun getScreenSize(bitmap: Bitmap): Pair<Int, Int> {
        return Pair(bitmap.width, bitmap.height)
    }
}

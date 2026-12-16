
package com.crazyalpaca.ai

import android.graphics.Bitmap
import android.graphics.Rect
import kotlin.math.roundToInt

class BoardDetector {

    data class BoardCell(
        val row: Int,
        val column: Int,
        val bounds: Rect,
        val image: Bitmap
    )

    data class BoardRegion(
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float,
        val rows: Int,
        val columns: Int
    )

    fun detectCells(
        screenshot: Bitmap,
        region: BoardRegion
    ): List<BoardCell> {

        require(region.rows > 0)
        require(region.columns > 0)

        require(
            region.left >= 0f &&
            region.top >= 0f &&
            region.right <= 1f &&
            region.bottom <= 1f &&
            region.left < region.right &&
            region.top < region.bottom
        )

        val boardLeft =
            (screenshot.width * region.left).roundToInt()

        val boardTop =
            (screenshot.height * region.top).roundToInt()

        val boardRight =
            (screenshot.width * region.right).roundToInt()

        val boardBottom =
            (screenshot.height * region.bottom).roundToInt()

        val cellWidth =
            (boardRight - boardLeft).toFloat() /
                region.columns

        val cellHeight =
            (boardBottom - boardTop).toFloat() /
                region.rows

        val cells = mutableListOf<BoardCell>()

        for (row in 0 until region.rows) {
            for (column in 0 until region.columns) {

                val left = (
                    boardLeft + column * cellWidth
                ).roundToInt()

                val top = (
                    boardTop + row * cellHeight
                ).roundToInt()

                val right = (
                    boardLeft + (column + 1) * cellWidth
                ).roundToInt()

                val bottom = (
                    boardTop + (row + 1) * cellHeight
                ).roundToInt()

                val bounds = Rect(
                    left,
                    top,
                    right,
                    bottom
                )

                val image = Bitmap.createBitmap(
                    screenshot,
                    left,
                    top,
                    bounds.width(),
                    bounds.height()
                )

                cells.add(
                    BoardCell(
                        row,
                        column,
                        bounds,
                        image
                    )
                )
            }
        }

        return cells
    }

    fun releaseCells(cells: List<BoardCell>) {
        cells.forEach {
            if (!it.image.isRecycled) {
                it.image.recycle()
            }
        }
    }
}

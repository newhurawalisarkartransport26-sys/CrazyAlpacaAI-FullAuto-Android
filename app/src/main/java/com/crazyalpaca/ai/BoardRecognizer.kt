package com.crazyalpaca.ai

import android.graphics.Bitmap

class BoardRecognizer {

    fun analyze(bitmap: Bitmap): GameBoard {

        // Initial placeholder.
        // Actual tile recognition will be
        // implemented using image processing.

        return GameBoard(
            tiles = emptyList(),
            screenWidth = bitmap.width,
            screenHeight = bitmap.height
        )
    }

    fun getScreenSize(bitmap: Bitmap): Pair<Int, Int> {
        return Pair(bitmap.width, bitmap.height)
    }
}

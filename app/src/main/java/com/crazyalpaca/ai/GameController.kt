
package com.crazyalpaca.ai

import android.graphics.Bitmap

class GameController {

    private val boardDetector = BoardDetector()
    private val tileRecognizer = TileRecognizer()
    private val gameSolver = GameSolver()
    private val autoPlayer = AutoPlayer()

    fun start() {
        autoPlayer.start()
    }

    fun stop() {
        autoPlayer.stop()
        gameSolver.reset()
    }

    fun isRunning(): Boolean {
        return autoPlayer.isRunning()
    }

    fun captureCurrentScreen(): Bitmap? {
        if (!isRunning()) return null

        return ScreenCaptureService.getLatestFrame()
    }

    fun learnTile(
        name: String,
        image: Bitmap
    ) {
        tileRecognizer.addTemplate(name, image)
    }

    fun detectBoard(
        screenshot: Bitmap,
        rows: Int,
        columns: Int,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float
    ): List<BoardDetector.BoardCell> {

        val region = BoardDetector.BoardRegion(
            left = left,
            top = top,
            right = right,
            bottom = bottom,
            rows = rows,
            columns = columns
        )

        return boardDetector.detectCells(
            screenshot,
            region
        )
    }

    fun getRecognizedTile(
        image: Bitmap
    ): TileRecognizer.RecognitionResult? {

        return tileRecognizer.recognize(image)
    }

    fun getBestMove(
        tiles: List<GameSolver.Tile>,
        tray: List<String>
    ): GameSolver.Move? {

        return gameSolver.findBestMove(
            tiles,
            tray
        )
    }

    fun getAutoPlayer(): AutoPlayer {
        return autoPlayer
    }

    fun getRecognizer(): TileRecognizer {
        return tileRecognizer
    }
}

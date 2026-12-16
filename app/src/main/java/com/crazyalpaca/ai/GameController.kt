package com.crazyalpaca.ai

import android.graphics.Bitmap

class GameController {

    private val boardDetector = BoardDetector()
    private val tileRecognizer = TileRecognizer()
    private val gameSolver = GameSolver()
    private val autoPlayer = AutoPlayer()

    fun start() = autoPlayer.start()

    fun stop() {
        autoPlayer.stop()
        gameSolver.reset()
    }

    fun isRunning(): Boolean = autoPlayer.isRunning()

    fun captureCurrentScreen(): Bitmap? {
        if (!isRunning()) return null
        return ScreenCaptureService.getLatestFrame()
    }

    fun learnTile(name: String, image: Bitmap) {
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
        val region = BoardDetector.BoardRegion(left, top, right, bottom, rows, columns)
        return boardDetector.detectCells(screenshot, region)
    }

    fun getRecognizedTile(image: Bitmap): TileRecognizer.RecognitionResult? =
        tileRecognizer.recognize(image)

    /**
     * Converts a calibrated screenshot grid into solver candidates.
     * A tile is included only when its visual match passes the strict
     * confidence and ambiguity checks in TileRecognizer.
     */
    fun analyzeBoard(
        screenshot: Bitmap,
        config: GameConfig,
        tray: List<String> = emptyList()
    ): List<GameSolver.Tile> {
        val cells = detectBoard(
            screenshot, config.boardRows, config.boardColumns,
            config.boardLeft, config.boardTop, config.boardRight, config.boardBottom
        )
        return try {
            cells.mapNotNull { cell ->
                val match = tileRecognizer.recognize(cell.image) ?: return@mapNotNull null
                GameSolver.Tile(
                    id = cell.row * config.boardColumns + cell.column,
                    name = match.name,
                    row = cell.row,
                    column = cell.column,
                    confidence = match.confidence,
                    screenX = cell.bounds.exactCenterX(),
                    screenY = cell.bounds.exactCenterY()
                )
            }
        } finally {
            boardDetector.releaseCells(cells)
        }
    }

    fun getBestMove(
        tiles: List<GameSolver.Tile>,
        tray: List<String>
    ): GameSolver.Move? = gameSolver.findBestMove(tiles, tray)

    fun executeMove(
        move: GameSolver.Move,
        callback: ((Boolean) -> Unit)? = null
    ) {
        autoPlayer.executeMove(move, callback)
    }

    fun getAutoPlayer(): AutoPlayer = autoPlayer
    fun getRecognizer(): TileRecognizer = tileRecognizer
}

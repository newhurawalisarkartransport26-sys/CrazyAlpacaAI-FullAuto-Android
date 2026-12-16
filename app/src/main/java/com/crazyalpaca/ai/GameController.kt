package com.crazyalpaca.ai

import android.graphics.Bitmap

class GameController {
    private val boardDetector = BoardDetector()
    private val tileRecognizer = TileRecognizer()
    private val gameSolver = GameSolver()
    private val autoPlayer = AutoPlayer()

    fun start() = autoPlayer.start()
    fun stop() { autoPlayer.stop(); gameSolver.reset() }
    fun isRunning(): Boolean = autoPlayer.isRunning()
    fun captureCurrentScreen(): Bitmap? = if (isRunning()) ScreenCaptureService.getLatestFrame() else null
    fun learnTile(name: String, image: Bitmap) = tileRecognizer.addTemplate(name, image)

    fun detectBoard(screenshot: Bitmap, rows: Int, columns: Int, left: Float, top: Float, right: Float, bottom: Float): List<BoardDetector.BoardCell> {
        return boardDetector.detectCells(screenshot, BoardDetector.BoardRegion(left, top, right, bottom, rows, columns))
    }

    fun getRecognizedTile(image: Bitmap): TileRecognizer.RecognitionResult? = tileRecognizer.recognize(image)

    fun analyzeBoard(screenshot: Bitmap, config: GameConfig): List<GameSolver.Tile> {
        val cells = detectBoard(screenshot, config.boardRows, config.boardColumns,
            config.boardLeft, config.boardTop, config.boardRight, config.boardBottom)
        return try {
            val matches = if (tileRecognizer.templateCount() > 0)
                cells.map { if (tileRecognizer.isTilePresent(it.image)) tileRecognizer.recognize(it.image) else null }
            else tileRecognizer.recognizeBatch(cells.map { it.image })
            cells.mapIndexedNotNull { index, cell ->
                val match = matches[index] ?: return@mapIndexedNotNull null
                GameSolver.Tile(cell.row * config.boardColumns + cell.column,
                    match.name, cell.row, cell.column, match.confidence, match.available,
                    cell.bounds.exactCenterX(), cell.bounds.exactCenterY())
            }
        } finally {
            boardDetector.releaseCells(cells)
        }
    }

    fun getBestMove(tiles: List<GameSolver.Tile>, tray: List<String>): GameSolver.Move? =
        gameSolver.findBestMove(tiles, tray)
    fun executeMove(move: GameSolver.Move, callback: ((Boolean) -> Unit)? = null) =
        autoPlayer.executeMove(move, callback)
    fun getAutoPlayer(): AutoPlayer = autoPlayer
    fun getRecognizer(): TileRecognizer = tileRecognizer
}

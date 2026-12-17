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
        // The real board is staggered and layered, not a 6x5/8x7 rectangle.
        // Detect only exposed cream tile faces and tap their measured centres.
        val cells = boardDetector.detectVisibleTiles(screenshot)
        return try {
            // Always build/update the same visual identity clusters used by
            // readTray(). Mixing named templates for board tiles with visual_N
            // identities for tray tiles makes a real triple look like unrelated
            // pieces, so the solver then chooses apparently random moves.
            val matches = tileRecognizer.recognizeBatch(cells.map { it.image })

            cells.mapIndexedNotNull { index, cell ->
                val match = matches[index] ?: return@mapIndexedNotNull null
                val stableId = cell.bounds.centerY() * 4096 + cell.bounds.centerX()
                GameSolver.Tile(
                    stableId,
                    match.name,
                    cell.row,
                    cell.column,
                    match.confidence,
                    true,
                    cell.bounds.exactCenterX(),
                    cell.bounds.exactCenterY()
                )
            }
        } finally {
            boardDetector.releaseCells(cells)
        }
    }

    fun readTray(screenshot: Bitmap): List<String>? {
        val cells = boardDetector.detectTrayTiles(screenshot)
        if (cells.isEmpty()) return emptyList()
        return try {
            val names = cells.map { tileRecognizer.recognizeKnown(it.image) }
            if (names.any { it == null }) null else names.filterNotNull().map { it.name }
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

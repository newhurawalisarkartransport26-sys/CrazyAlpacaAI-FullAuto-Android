package com.crazyalpaca.ai

import android.graphics.Bitmap

class GameController {
    private val boardDetector = BoardDetector()
    private val tileRecognizer = TileRecognizer()
    private val gameSolver = GameSolver()
    private val nbDragonSearch = NbDragonBacktrackingEngine()
    private val searchStrategies = NbDragonBacktrackingEngine.Strategy.values().toList()
    @Volatile private var searchStrategy = NbDragonBacktrackingEngine.Strategy.PAIR_FIRST
    private val autoPlayer = AutoPlayer()
    private val powerUpManager = PowerUpManager()

    fun start() = autoPlayer.start()
    fun stop() { autoPlayer.stop(); gameSolver.reset() }
    fun isRunning(): Boolean = autoPlayer.isRunning()
    fun captureCurrentScreen(): Bitmap? = if (isRunning()) ScreenCaptureService.getLatestFrame() else null

    fun captureCurrentFrame(): ScreenCaptureService.FrameSnapshot? =
        if (isRunning()) ScreenCaptureService.getLatestFrameSnapshot() else null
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
        if (cells.isEmpty()) return if (boardDetector.isTrayVisible(screenshot)) emptyList() else null
        return try {
            // Unknown icons still occupy a rack slot. Use a unique sentinel
            // so they count toward capacity but can never match a board tile.
            cells.mapIndexed { index, tile ->
                tileRecognizer.recognizeKnown(tile.image)?.name ?: "__unknown_tray_$index"
            }
        } finally {
            boardDetector.releaseCells(cells)
        }
    }

    fun readOrderTarget(screenshot: Bitmap): String? {
        val cell = boardDetector.detectOrderTile(screenshot) ?: return null
        return try {
            tileRecognizer.recognizeKnown(cell.image, threshold = 0.64f)?.name
        } finally {
            boardDetector.releaseCells(listOf(cell))
        }
    }

    fun choosePowerAction(screenshot: Bitmap, traySize: Int): PowerUpManager.Action? {
        val inventory = powerUpManager.readInventory(screenshot) ?: return null
        return powerUpManager.choose(inventory, traySize, safeMoveExists = false)
    }

    fun executePowerAction(
        action: PowerUpManager.Action,
        screenWidth: Int,
        screenHeight: Int,
        callback: ((Boolean) -> Unit)? = null
    ) {
        val point = powerUpManager.tapPoint(action, screenWidth, screenHeight)
        autoPlayer.tapTile(point.first, point.second, callback)
    }

    fun getBestMove(
        tiles: List<GameSolver.Tile>,
        tray: List<String>,
        orderTarget: String? = null
    ): GameSolver.Move? = nbDragonSearch.plan(tiles, tray, searchStrategy).firstMove

    fun cycleSearchStrategy(): String {
        val next = (searchStrategies.indexOf(searchStrategy) + 1) % searchStrategies.size
        searchStrategy = searchStrategies[next]
        return searchStrategy.name.replace('_', ' ')
    }
    fun executeMove(move: GameSolver.Move, callback: ((Boolean) -> Unit)? = null) =
        autoPlayer.executeMove(move, callback)
    fun getAutoPlayer(): AutoPlayer = autoPlayer
    fun getRecognizer(): TileRecognizer = tileRecognizer
}

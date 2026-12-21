package com.crazyalpaca.ai

import android.graphics.Bitmap

class GameController {
    private val boardDetector = BoardDetector()
    private val tileRecognizer = TileRecognizer()
    private val gameSolver = GameSolver()
    private val hybridSearch = HybridSearchEngine()
    private val searchStrategies = NbDragonBacktrackingEngine.Strategy.values().toList()
    @Volatile private var searchStrategy = NbDragonBacktrackingEngine.Strategy.PAIR_FIRST
    private val autoPlayer = AutoPlayer()
    private val powerUpManager = PowerUpManager()

    fun start() = autoPlayer.start()
    fun stop() {
        autoPlayer.stop()
        gameSolver.reset()
        hybridSearch.reset()
    }
    fun isRunning(): Boolean = autoPlayer.isRunning()
    fun captureCurrentScreen(): Bitmap? = if (isRunning()) ScreenCaptureService.getLatestFrame() else null

    fun captureCurrentFrame(): ScreenCaptureService.FrameSnapshot? =
        if (isRunning()) ScreenCaptureService.getLatestFrameSnapshot() else null
    fun detectBoard(screenshot: Bitmap, rows: Int, columns: Int, left: Float, top: Float, right: Float, bottom: Float): List<BoardDetector.BoardCell> {
        return boardDetector.detectCells(screenshot, BoardDetector.BoardRegion(left, top, right, bottom, rows, columns))
    }

    fun analyzeBoard(screenshot: Bitmap, config: GameConfig): List<GameSolver.Tile> {
        // The real board is staggered and layered, not a 6x5/8x7 rectangle.
        // Detect only exposed cream tile faces and tap their measured centres.
        val cells = boardDetector.detectVisibleTiles(screenshot)
        return try {
            // Build/update image-only visual identities used by readTray().
            // No hand-labelled object names are required for matching triples.
            val matches = tileRecognizer.recognizeBatch(cells.map { it.image })

            // A classifier label alone is NOT proof of a triple. Independently
            // compare every pair of crops within each proposed identity group.
            // When multiple board copies contribute to a triple, require their crops to match.
            val verifiedNames = matches.indices.mapNotNull { i ->
                val name = matches[i]?.name ?: return@mapNotNull null
                val peers = matches.indices.filter { j -> matches[j]?.name == name }
                if (peers.size < 2) return@mapNotNull null
                val pairwiseVerified = peers.all { a ->
                    peers.all { b ->
                        a == b || tileRecognizer.areVisuallySame(cells[a].image, cells[b].image)
                    }
                }
                if (pairwiseVerified) name else null
            }.toSet()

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
                    cell.bounds.exactCenterY(),
                    match.name in verifiedNames
                )
            }
        } finally {
            tileRecognizer.clearFrameCache()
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
    ): GameSolver.Move? = hybridSearch.findBestMove(tiles, tray, searchStrategy, orderTarget)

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

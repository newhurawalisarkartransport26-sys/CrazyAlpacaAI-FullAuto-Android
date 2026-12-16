package com.crazyalpaca.ai

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.os.SystemClock

class GameScanner(private val controller: GameController, private val config: GameConfig) {
    interface ScanListener {
        fun onScreenCaptured(bitmap: Bitmap)
        fun onScanError(message: String)
        fun onAutoMove(message: String) {}
    }

    private val handler = Handler(Looper.getMainLooper())
    private var scanning = false
    private var autoPlay = false
    private var listener: ScanListener? = null
    private val trayMemory = mutableListOf<String>()
    private var lastMoveId: Int? = null
    private var lastMoveAtMs: Long = 0L

    private val scanRunnable = object : Runnable {
        override fun run() {
            if (!scanning) return
            try {
                val frame = controller.captureCurrentScreen()
                if (frame != null) {
                    try {
                        listener?.onScreenCaptured(frame)
                        if (autoPlay) processAutoMove(frame)
                    } finally {
                        // captureCurrentScreen() returns a fresh bitmap copy;
                        // release it after this scan to avoid long-session OOM.
                        if (!frame.isRecycled) frame.recycle()
                    }
                } else {
                    listener?.onScanError("Screen capture unavailable")
                }
            } catch (e: Exception) {
                listener?.onScanError("Scan error: " + (e.message ?: e.javaClass.simpleName))
            }
            if (scanning) handler.postDelayed(this, config.scanIntervalMs)
        }
    }

    private fun processAutoMove(frame: Bitmap) {
        if (AlpacaAccessibilityService.instance == null) {
            listener?.onAutoMove("AUTO PAUSED • enable Accessibility")
            return
        }
        if (trayMemory.size >= config.trayCapacity) {
            listener?.onAutoMove("PAUSED • tray safety limit reached")
            stop()
            return
        }

        val tiles = controller.analyzeBoard(frame, config)
        val move = controller.getBestMove(tiles, trayMemory)
        if (move == null) {
            lastMoveId = null
            lastMoveAtMs = 0L
            val groups = tiles.groupingBy { it.name }.eachCount()
                .filterValues { it >= 2 }
                .entries
                .sortedByDescending { it.value }
                .take(3)
                .joinToString { "${it.key}:${it.value}" }
            listener?.onAutoMove(
                "NO SAFE MOVE • recognised ${tiles.size} • pairs/triples: " +
                    if (groups.isBlank()) "none" else groups
            )
            return
        }

        // A tile at the same grid position may be replaced by a newly revealed
        // tile after a successful tap. Do not permanently lock that position.
        val now = SystemClock.elapsedRealtime()
        if (move.tile.id == lastMoveId && now - lastMoveAtMs < SAME_CELL_COOLDOWN_MS) {
            return
        }
        lastMoveId = move.tile.id
        lastMoveAtMs = now

        listener?.onAutoMove(
            "TAPPING ${move.tile.name} • confidence ${(move.tile.confidence * 100).toInt()}%"
        )
        controller.executeMove(move) { success ->
            if (success) {
                trayMemory.add(move.tile.name)
                if (trayMemory.count { it == move.tile.name } >= 3) {
                    repeat(3) { trayMemory.remove(move.tile.name) }
                }
                listener?.onAutoMove(
                    "TAP SENT • ${move.tile.name} • tray estimate ${trayMemory.size}/${config.trayCapacity}"
                )
            } else {
                listener?.onAutoMove("TAP FAILED • check Accessibility permission")
                // Allow retry after a short delay rather than permanently blocking the cell.
                lastMoveAtMs = SystemClock.elapsedRealtime() - SAME_CELL_COOLDOWN_MS
            }
        }
    }

    fun setListener(scanListener: ScanListener) { listener = scanListener }

    fun start(auto: Boolean = false) {
        if (!config.isValid()) {
            listener?.onScanError("Invalid board configuration")
            return
        }
        if (scanning) {
            autoPlay = auto
            listener?.onAutoMove(
                if (auto) "FULL AUTO ENABLED • analysing board"
                else "SCAN ONLY • auto tap disabled"
            )
            return
        }
        scanning = true
        autoPlay = auto
        trayMemory.clear()
        lastMoveId = null
        lastMoveAtMs = 0L
        controller.start()
        listener?.onAutoMove(if (auto) "FULL AUTO STARTED" else "SCAN ONLY STARTED")
        handler.post(scanRunnable)
    }

    fun stop() {
        scanning = false
        autoPlay = false
        handler.removeCallbacks(scanRunnable)
        controller.stop()
        listener?.onAutoMove("STOPPED")
    }

    fun isScanning(): Boolean = scanning

    companion object {
        // Gives the game time to animate a tap while allowing newly revealed
        // tiles in the same grid cell to be selected on later scans.
        private const val SAME_CELL_COOLDOWN_MS = 1600L
    }
}

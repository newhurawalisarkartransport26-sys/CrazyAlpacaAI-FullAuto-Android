package com.crazyalpaca.ai

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper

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

    private val scanRunnable = object : Runnable {
        override fun run() {
            if (!scanning) return
            try {
                val frame = controller.captureCurrentScreen()
                if (frame != null) {
                    listener?.onScreenCaptured(frame)
                    if (autoPlay) processAutoMove(frame)
                } else listener?.onScanError("Screen capture unavailable")
            } catch (e: Exception) {
                listener?.onScanError(e.message ?: "Scanning error")
            }
            if (scanning) handler.postDelayed(this, config.scanIntervalMs)
        }
    }

    private fun processAutoMove(frame: Bitmap) {
        if (AlpacaAccessibilityService.instance == null) {
            listener?.onAutoMove("Enable accessibility service first")
            return
        }
        if (trayMemory.size >= config.trayCapacity) {
            listener?.onAutoMove("Paused: tray safety limit reached")
            stop()
            return
        }
        val tiles = controller.analyzeBoard(frame, config)
        val move = controller.getBestMove(tiles, trayMemory)
        if (move == null) {
            listener?.onAutoMove("No safe move • detected " + tiles.size + " tiles")
            lastMoveId = null
            return
        }
        if (move.tile.id == lastMoveId) return
        lastMoveId = move.tile.id
        controller.executeMove(move) { success ->
            if (success) {
                trayMemory.add(move.tile.name)
                if (trayMemory.count { it == move.tile.name } >= 3) {
                    repeat(3) { trayMemory.remove(move.tile.name) }
                }
                listener?.onAutoMove("Tapped " + move.tile.name +
                    " • tray " + trayMemory.size + "/" + config.trayCapacity)
            } else {
                listener?.onAutoMove("Tap failed; stopped for safety")
                stop()
            }
        }
    }

    fun setListener(scanListener: ScanListener) { listener = scanListener }

    fun start(auto: Boolean = false) {
        if (!config.isValid()) {
            listener?.onScanError("Invalid board configuration")
            return
        }

        // Allow switching from scan-only to full-auto without restarting capture.
        if (scanning) {
            autoPlay = auto
            if (auto) {
                listener?.onAutoMove("FULL AUTO ENABLED • analysing board")
            } else {
                listener?.onAutoMove("SCAN ONLY • auto tap disabled")
            }
            return
        }

        scanning = true
        autoPlay = auto
        trayMemory.clear()
        lastMoveId = null
        controller.start()
        if (auto) listener?.onAutoMove("FULL AUTO STARTED • analysing board")
        handler.post(scanRunnable)
    }

    fun stop() {
        scanning = false
        autoPlay = false
        handler.removeCallbacks(scanRunnable)
        controller.stop()
    }

    fun isScanning(): Boolean = scanning
}

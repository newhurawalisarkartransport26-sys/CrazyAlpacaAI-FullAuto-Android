package com.crazyalpaca.ai

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.graphics.Color
import kotlin.math.abs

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
    private var moveInFlight = false
    private var lastPowerAtMs = 0L
    private var speedLevel = 0
    private var currentScanIntervalMs = config.scanIntervalMs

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
            if (scanning) handler.postDelayed(this, currentScanIntervalMs)
        }
    }

    private fun processAutoMove(frame: Bitmap) {
        if (moveInFlight) return
        if (AlpacaAccessibilityService.instance == null) {
            listener?.onAutoMove("AUTO PAUSED • enable Accessibility")
            return
        }
        val tiles = controller.analyzeBoard(frame, config)

        // Re-read the real tray from the same captured frame. This corrects
        // memory after a restart and detects triples clearing from the tray.
        val observedTray = controller.readTray(frame)
        if (observedTray == null) {
            // Do not guess from tap history when the live tray cannot be read.
            // A wrong tray count can silently fill all seven slots.
            listener?.onAutoMove("TRAY UNREADABLE • NO TAP • rechecking")
            return
        }
        trayMemory.clear()
        trayMemory.addAll(observedTray)

        if (trayMemory.size >= config.trayCapacity) {
            // Keep scanning while full so a clear or manual correction can be
            // detected on the next frame. Never send another risky tap.
            listener?.onAutoMove("TRAY FULL • waiting for a clear • ${trayMemory.size}/${config.trayCapacity}")
            return
        }

        val orderTarget = controller.readOrderTarget(frame)
        val move = controller.getBestMove(tiles, trayMemory, orderTarget)
        if (move == null) {
            // Use only the two recovery powers whose purpose can be inferred
            // from their on-screen icons: lift a tray item when crowded, or
            // shuffle when the board has no safe move. Never auto-fire hammer.
            val now = SystemClock.elapsedRealtime()
            val power = controller.choosePowerAction(frame, trayMemory.size)
            if (power != null && now - lastPowerAtMs >= POWER_COOLDOWN_MS) {
                lastPowerAtMs = now
                moveInFlight = true
                val label = if (power == PowerUpManager.Action.LIFT) "LIFT" else "MIX"
                listener?.onAutoMove("USING $label POWER • tray ${trayMemory.size}/7")
                controller.executePowerAction(power, frame.width, frame.height) { success ->
                    if (success) {
                        handler.postDelayed({
                            moveInFlight = false
                            listener?.onAutoMove("$label POWER SENT • rescanning board")
                        }, POWER_SETTLE_DELAY_MS)
                    } else {
                        moveInFlight = false
                        listener?.onAutoMove("$label POWER TAP FAILED • paused for safety")
                    }
                }
                return
            }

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
        if (move.tile.id == lastMoveId && now - lastMoveAtMs < sameCellCooldownMs()) {
            return
        }
        lastMoveId = move.tile.id
        lastMoveAtMs = now

        val beforePatch = captureVerificationPatch(
            frame, move.tile.screenX, move.tile.screenY
        )
        listener?.onAutoMove(
            "TAPPING ${move.tile.name} • confidence ${(move.tile.confidence * 100).toInt()}%"
        )
        moveInFlight = true
        controller.executeMove(move) { success ->
            if (success) {
                // dispatchGesture only confirms Android sent a gesture. Confirm
                // that the board/tray actually changed before updating tray state.
                handler.postDelayed({
                    if (!scanning || !autoPlay) {
                        moveInFlight = false
                        return@postDelayed
                    }
                    val afterFrame = controller.captureCurrentScreen()
                    if (afterFrame == null) {
                        listener?.onAutoMove("TAP SENT • waiting for screen update")
                        moveInFlight = false
                        return@postDelayed
                    }
                    try {
                        val changed = verificationDifference(
                            beforePatch,
                            captureVerificationPatch(
                                afterFrame, move.tile.screenX, move.tile.screenY
                            )
                        )
                        if (changed >= MIN_CONFIRMED_CHANGE) {
                            trayMemory.add(move.tile.name)
                            if (trayMemory.count { it == move.tile.name } >= 3) {
                                repeat(3) { trayMemory.remove(move.tile.name) }
                            }
                            listener?.onAutoMove(
                                "TILE CONFIRMED • ${move.tile.name} • tray ${trayMemory.size}/${config.trayCapacity}"
                            )
                        } else {
                            listener?.onAutoMove("TAP NOT CONFIRMED • checking tile position")
                            lastMoveAtMs = SystemClock.elapsedRealtime() - SAME_CELL_COOLDOWN_MS
                        }
                    } finally {
                        if (!afterFrame.isRecycled) afterFrame.recycle()
                        moveInFlight = false
                    }
                }, tapConfirmDelayMs())
            } else {
                moveInFlight = false
                listener?.onAutoMove("TAP FAILED • check Accessibility permission")
                lastMoveAtMs = SystemClock.elapsedRealtime() - SAME_CELL_COOLDOWN_MS
            }
        }
    }


    private fun captureVerificationPatch(bitmap: Bitmap, tileX: Float, tileY: Float): IntArray {
        val values = ArrayList<Int>(4000)
        val localLeft = (tileX - 58f).toInt().coerceAtLeast(0)
        val localRight = (tileX + 58f).toInt().coerceAtMost(bitmap.width)
        val localTop = (tileY - 68f).toInt().coerceAtLeast(0)
        val localBottom = (tileY + 68f).toInt().coerceAtMost(bitmap.height)
        var y = localTop
        while (y < localBottom) {
            var x = localLeft
            while (x < localRight) {
                values.add(bitmap.getPixel(x, y))
                x += 6
            }
            y += 6
        }

        // The seven-slot tray is below the board. A successful third tile may
        // disappear immediately, so compare both the tile area and the tray.
        val trayTop = (bitmap.height * 0.70f).toInt()
        val trayBottom = (bitmap.height * 0.84f).toInt().coerceAtMost(bitmap.height)
        val trayLeft = (bitmap.width * 0.08f).toInt()
        val trayRight = (bitmap.width * 0.92f).toInt().coerceAtMost(bitmap.width)
        y = trayTop
        while (y < trayBottom) {
            var x = trayLeft
            while (x < trayRight) {
                values.add(bitmap.getPixel(x, y))
                x += 10
            }
            y += 10
        }
        return values.toIntArray()
    }

    private fun verificationDifference(before: IntArray, after: IntArray): Float {
        if (before.isEmpty() || before.size != after.size) return 0f
        var changed = 0
        for (i in before.indices) {
            val a = before[i]
            val b = after[i]
            val distance = abs(Color.red(a) - Color.red(b)) +
                abs(Color.green(a) - Color.green(b)) +
                abs(Color.blue(a) - Color.blue(b))
            if (distance >= PIXEL_CHANGE_THRESHOLD) changed++
        }
        return changed.toFloat() / before.size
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
        // Preserve the observed tray history when the user pauses and resumes.
        // Clearing this on every START made the solver believe an already-populated
        // in-game tray was empty, causing unsafe picks and eventual false pauses.
        lastMoveId = null
        lastMoveAtMs = 0L
        moveInFlight = false
        controller.start()
        listener?.onAutoMove(if (auto) "FULL AUTO STARTED" else "SCAN ONLY STARTED")
        handler.post(scanRunnable)
    }

    fun stop() {
        scanning = false
        autoPlay = false
        moveInFlight = false
        handler.removeCallbacks(scanRunnable)
        controller.stop()
        listener?.onAutoMove("STOPPED")
    }

    fun isScanning(): Boolean = scanning

    fun cycleSpeed(): String {
        speedLevel = (speedLevel + 1) % 3
        currentScanIntervalMs = when (speedLevel) {
            1 -> 180L
            2 -> 110L
            else -> config.scanIntervalMs
        }
        val label = getSpeedLabel()
        if (scanning) {
            handler.removeCallbacks(scanRunnable)
            handler.post(scanRunnable)
        }
        listener?.onAutoMove("SPEED • $label")
        return label
    }

    fun getSpeedLabel(): String = when (speedLevel) {
        1 -> "FAST 2X"
        2 -> "TURBO 3X"
        else -> "NORMAL 1X"
    }

    private fun tapConfirmDelayMs(): Long = when (speedLevel) {
        1 -> 170L
        2 -> 210L
        else -> TAP_CONFIRM_DELAY_MS
    }

    private fun sameCellCooldownMs(): Long = when (speedLevel) {
        1 -> 260L
        2 -> 180L
        else -> SAME_CELL_COOLDOWN_MS
    }

    companion object {
        // Gives the game time to animate a tap while allowing newly revealed
        // tiles in the same grid cell to be selected on later scans.
        private const val SAME_CELL_COOLDOWN_MS = 450L
        private const val TAP_CONFIRM_DELAY_MS = 220L
        private const val PIXEL_CHANGE_THRESHOLD = 70
        private const val MIN_CONFIRMED_CHANGE = 0.006f
        private const val POWER_COOLDOWN_MS = 3500L
        private const val POWER_SETTLE_DELAY_MS = 900L
    }
}

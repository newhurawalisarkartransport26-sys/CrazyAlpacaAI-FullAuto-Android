package com.crazyalpaca.ai

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.graphics.Color
import kotlin.math.abs

class GameScanner(private val controller: GameController, private val config: GameConfig) {
    interface ScanListener {
        fun onScreenCaptured(width: Int, height: Int)
        fun onScanError(message: String)
        fun onAutoMove(message: String) {}
    }

    // Keep image analysis and search off Android's UI thread.
    private val workerThread = android.os.HandlerThread("CrazyAlpacaVision").apply { start() }
    private val handler = Handler(workerThread.looper)
    private val mainHandler = Handler(Looper.getMainLooper())
    @Volatile private var scanning = false
    @Volatile private var autoPlay = false
    @Volatile private var sessionId = 0L
    @Volatile private var listener: ScanListener? = null
    private val trayMemory = mutableListOf<String>()
    @Volatile private var lastMoveId: Int? = null
    @Volatile private var lastMoveAtMs: Long = 0L
    @Volatile private var lastUnverifiedMoveId: Int? = null
    @Volatile private var lastUnverifiedStateKey: String? = null
    @Volatile private var moveInFlight = false
    private var lastPowerAtMs = 0L
    @Volatile private var speedLevel = 0
    @Volatile private var currentScanIntervalMs = config.scanIntervalMs
    private var lastScreenReportAtMs = 0L
    @Volatile private var lastStatusMessage: String? = null

    private val scanRunnable = object : Runnable {
        override fun run() {
            val activeSession = sessionId
            if (!scanning) return
            try {
                val snapshot = controller.captureCurrentFrame()
                if (snapshot != null) {
                    val frame = snapshot.bitmap
                    try {
                        emitScreenCaptured(frame.width, frame.height)
                        if (autoPlay && sessionId == activeSession) {
                            processAutoMove(frame, snapshot.sequence, activeSession)
                        }
                    } finally {
                        // Every snapshot owns a bitmap copy; release it after scanning.
                        if (!frame.isRecycled) frame.recycle()
                    }
                } else {
                    emitScanError("Screen capture unavailable")
                }
            } catch (e: Exception) {
                emitScanError("Scan error: " + (e.message ?: e.javaClass.simpleName))
            }
            if (scanning && sessionId == activeSession) {
                handler.postDelayed(this, currentScanIntervalMs)
            }
        }
    }

    private fun processAutoMove(frame: Bitmap, frameSequence: Long, activeSession: Long) {
        if (moveInFlight || !isCurrentSession(activeSession)) return
        if (AlpacaAccessibilityService.instance == null) {
            emitAutoMove("AUTO PAUSED • enable Accessibility")
            return
        }
        val tiles = controller.analyzeBoard(frame, config)
        if (tiles.isEmpty()) {
            // Never fire a power-up or guess a tap when the board detector
            // cannot confidently locate even one exposed tile.
            emitAutoMove("NO BOARD TILES DETECTED • NO TAP • rescanning")
            return
        }

        // Re-read the real tray from the same captured frame. This corrects
        // memory after a restart and detects triples clearing from the tray.
        val observedTray = controller.readTray(frame)
        if (observedTray == null) {
            // Do not guess from tap history when the live tray cannot be read.
            // A wrong tray count can silently fill all seven slots.
            emitAutoMove("TRAY UNREADABLE • NO TAP • rechecking")
            return
        }
        trayMemory.clear()
        trayMemory.addAll(observedTray)

        // If a previous gesture was not visually confirmed, never tap that
        // same unchanged board state again. Wait until the live board or tray
        // actually changes, rather than blindly repeating a possibly missed tap.
        val observedStateKey = buildStateKey(tiles, observedTray)
        if (lastUnverifiedMoveId != null) {
            if (lastUnverifiedStateKey == observedStateKey) {
                emitAutoMove("MOVE UNCONFIRMED • WAITING FOR BOARD CHANGE • NO RETAP")
                return
            }
            lastUnverifiedMoveId = null
            lastUnverifiedStateKey = null
        }

        // Ask the solver before using recovery powers: a full tray can
        // still be saved by tapping an exposed tile that completes a triple.
        // If no immediate triple exists, the solver safely returns null.
        val orderTarget = controller.readOrderTarget(frame)
        val move = controller.getBestMove(tiles, trayMemory, orderTarget)
        if (move == null) {
            // Strict triple-only mode: do not use lift/mix powers, do not tap
            // pairs, and do not fall back to a heuristic pick. Wait for a
            // verified set of three exposed matching tiles.
            lastMoveId = null
            lastMoveAtMs = 0L
            emitAutoMove("WAITING FOR VISIBLE TRIPLE • NO TAP • rescanning")
            return
        }

        // Last-line safety gate: never execute a speculative search move.
        // A move is tappable only when the currently recognized board + tray
        // contain at least three tiles of that exact visual identity. This
        // prevents the beam-search fallback from filling the seven-slot tray
        // with unrelated singletons when recognition has not found a triple.
        if (!MoveSafetyPolicy.shouldTap(move, observedTray.size)) {
            lastMoveId = null
            lastMoveAtMs = 0L
            emitAutoMove(
                "NO VERIFIED TRIPLE • ${move.tile.name} has ${move.expectedMatches}/3 • NO TAP • rescanning"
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

        // Honour STOP even if the user pressed it while this frame was being analysed.
        if (!isCurrentSession(activeSession)) return

        // Compact visual proof avoids a second expensive full-board recognition pass.
        val beforePatch = captureVerificationPatch(frame, move.tile.screenX, move.tile.screenY)
        emitAutoMove(
            "TAPPING ${move.tile.name} • confidence ${(move.tile.confidence * 100).toInt()}%"
        )
        moveInFlight = true
        controller.executeMove(move) { success ->
            if (success) {
                // dispatchGesture only confirms Android sent a gesture. Confirm
                // that the board/tray actually changed before updating tray state.
                handler.postDelayed({
                    verifyMoveOnFreshFrame(
                        move, beforePatch, frameSequence, activeSession, observedStateKey, 0
                    )
                }, tapConfirmDelayMs())
            } else {
                handler.post {
                    if (sessionId != activeSession) return@post
                    scanning = false
                    autoPlay = false
                    sessionId++
                    handler.removeCallbacks(scanRunnable)
                    moveInFlight = false
                    controller.stop()
                    emitAutoMove("AUTO STOPPED • TAP FAILED • check Accessibility")
                }
            }
        }
    }


    /**
     * Verify the actual game state on a post-tap frame. A pixel change alone
     * can be caused by animation; require the selected identity to leave the
     * exposed board or a real tray-state change before accepting the tap.
     */
    private fun verifyMoveOnFreshFrame(
        move: GameSolver.Move,
        beforePatch: IntArray,
        beforeSequence: Long,
        activeSession: Long,
        beforeStateKey: String,
        attempt: Int
    ) {
        if (sessionId != activeSession) return
        if (!scanning || !autoPlay) { moveInFlight = false; return }
        val snapshot = controller.captureCurrentFrame()
        if (snapshot == null || snapshot.sequence <= beforeSequence) {
            snapshot?.bitmap?.recycle()
            if (attempt < MAX_FRESH_FRAME_RETRIES) {
                handler.postDelayed({
                    verifyMoveOnFreshFrame(
                        move, beforePatch, beforeSequence, activeSession, beforeStateKey, attempt + 1
                    )
                }, FRESH_FRAME_RETRY_DELAY_MS)
            } else {
                lastUnverifiedMoveId = move.tile.id
                lastUnverifiedStateKey = beforeStateKey
                emitAutoMove("MOVE UNCONFIRMED • WAITING FOR BOARD CHANGE • NO RETAP")
                moveInFlight = false
            }
            return
        }
        val afterFrame = snapshot.bitmap
        try {
            // Verify only the tapped tile area and rack. The next normal cycle
            // still performs complete board/tray recognition before another tap.
            val afterPatch = captureVerificationPatch(afterFrame, move.tile.screenX, move.tile.screenY)
            val difference = verificationDifference(beforePatch, afterPatch)
            // A pixel change can be an animation, so the move is not cleared
            // from the pending state until the next full scan proves that the
            // board/tray identity signature changed.
            lastUnverifiedMoveId = move.tile.id
            lastUnverifiedStateKey = beforeStateKey
            if (difference >= MIN_CONFIRMED_CHANGE) {
                emitAutoMove("GESTURE SENT • WAITING FOR BOARD/TRAY UPDATE")
            } else {
                emitAutoMove("MOVE UNCONFIRMED • WAITING FOR BOARD CHANGE • NO RETAP")
            }
            lastMoveAtMs = SystemClock.elapsedRealtime()
        } finally {
            if (!afterFrame.isRecycled) afterFrame.recycle()
            moveInFlight = false
        }
    }

    private fun tryUseRecoveryPower(frame: Bitmap, traySize: Int): Boolean {
        val now = SystemClock.elapsedRealtime()
        if (now - lastPowerAtMs < POWER_COOLDOWN_MS) return false
        val power = controller.choosePowerAction(frame, traySize) ?: return false
        lastPowerAtMs = now
        moveInFlight = true
        val label = if (power == PowerUpManager.Action.LIFT) "LIFT" else "MIX"
        emitAutoMove("USING $label POWER • tray $traySize/7")
        controller.executePowerAction(power, frame.width, frame.height) { success ->
            if (success) {
                handler.postDelayed({
                    moveInFlight = false
                    emitAutoMove("$label POWER SENT • rescanning board")
                }, POWER_SETTLE_DELAY_MS)
            } else {
                moveInFlight = false
                emitAutoMove("$label POWER TAP FAILED • paused for safety")
            }
        }
        return true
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

    private fun buildStateKey(tiles: List<GameSolver.Tile>, tray: List<String>): String {
        val boardKey = tiles.sortedBy { it.id }.joinToString("|") { "${it.id}:${it.name}" }
        return "$boardKey#${tray.joinToString(",")}"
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

    private fun isCurrentSession(session: Long): Boolean =
        scanning && autoPlay && sessionId == session

    private fun emitScreenCaptured(width: Int, height: Int) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastScreenReportAtMs < 1_000L) return
        lastScreenReportAtMs = now
        mainHandler.post { listener?.onScreenCaptured(width, height) }
    }

    private fun emitScanError(message: String) {
        mainHandler.post { listener?.onScanError(message) }
    }

    @Synchronized
    private fun emitAutoMove(message: String) {
        // The scanner can run many times per second. Do not flood the UI with
        // the same WAITING/PAUSED status on every unchanged frame.
        if (lastStatusMessage == message) return
        lastStatusMessage = message
        mainHandler.post { listener?.onAutoMove(message) }
    }

    fun start(auto: Boolean = false) {
        if (!config.isValid()) {
            emitScanError("Invalid board configuration")
            return
        }
        if (scanning) {
            autoPlay = auto
            emitAutoMove(
                if (auto) "FULL AUTO ENABLED • analysing board"
                else "SCAN ONLY • auto tap disabled"
            )
            return
        }
        val newSession = sessionId + 1
        sessionId = newSession
        scanning = true
        autoPlay = auto
        // Preserve the observed tray history when the user pauses and resumes.
        // Clearing this on every START made the solver believe an already-populated
        // in-game tray was empty, causing unsafe picks and eventual false pauses.
        lastMoveId = null
        lastMoveAtMs = 0L
        lastUnverifiedMoveId = null
        lastUnverifiedStateKey = null
        moveInFlight = false
        handler.post {
            if (!scanning || sessionId != newSession) return@post
            controller.start()
            emitAutoMove(if (auto) "FULL AUTO STARTED" else "SCAN ONLY STARTED")
            handler.post(scanRunnable)
        }
    }

    fun stop() {
        sessionId++
        scanning = false
        autoPlay = false
        moveInFlight = false
        // Disable gesture dispatch immediately, even if a frame is being analysed.
        controller.getAutoPlayer().stop()
        handler.removeCallbacks(scanRunnable)
        handler.post {
            moveInFlight = false
            controller.stop()
            emitAutoMove("STOPPED")
        }
    }

    fun isScanning(): Boolean = scanning

    fun cycleSpeed(): String {
        speedLevel = (speedLevel + 1) % 4
        currentScanIntervalMs = when (speedLevel) {
            1 -> 180L
            2 -> 110L
            3 -> 70L
            else -> config.scanIntervalMs
        }
        val label = getSpeedLabel()
        if (scanning) {
            // Queue the rescan on the worker. This prevents overlapping an
            // in-progress frame with a second immediate scan after speed changes.
            handler.post {
                handler.removeCallbacks(scanRunnable)
                if (scanning) handler.post(scanRunnable)
            }
        }
        emitAutoMove("SPEED • $label")
        return label
    }

    fun cycleSearchStrategy(): String {
        val label = controller.cycleSearchStrategy()
        emitAutoMove("SEARCH STRATEGY • $label")
        return label
    }

    fun getSpeedLabel(): String = when (speedLevel) {
        1 -> "FAST 2X"
        2 -> "TURBO 3X"
        3 -> "ULTRA 10X"
        else -> "NORMAL 1X"
    }

    private fun tapConfirmDelayMs(): Long = when (speedLevel) {
        1 -> 110L
        2 -> 75L
        3 -> 50L
        else -> TAP_CONFIRM_DELAY_MS
    }

    private fun sameCellCooldownMs(): Long = when (speedLevel) {
        1 -> 180L
        2 -> 110L
        3 -> 65L
        else -> SAME_CELL_COOLDOWN_MS
    }

    companion object {
        // Gives the game time to animate a tap while allowing newly revealed
        // tiles in the same grid cell to be selected on later scans.
        private const val SAME_CELL_COOLDOWN_MS = 450L
        private const val TAP_CONFIRM_DELAY_MS = 140L
        private const val PIXEL_CHANGE_THRESHOLD = 70
        private const val MIN_CONFIRMED_CHANGE = 0.006f
        private const val POWER_COOLDOWN_MS = 3500L
        private const val POWER_SETTLE_DELAY_MS = 900L
        private const val MAX_FRESH_FRAME_RETRIES = 4
        private const val FRESH_FRAME_RETRY_DELAY_MS = 55L
    }
}

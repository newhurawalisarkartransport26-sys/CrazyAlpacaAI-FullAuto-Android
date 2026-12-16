
package com.crazyalpaca.ai

class AutoPlayer {

    @Volatile
    private var running = false

    fun start() {
        running = true
    }

    fun stop() {
        running = false
    }

    fun isRunning(): Boolean {
        return running
    }

    fun tapTile(
        x: Float,
        y: Float,
        callback: ((Boolean) -> Unit)? = null
    ) {
        if (!running) {
            callback?.invoke(false)
            return
        }

        val accessibility =
            AlpacaAccessibilityService.instance

        if (accessibility == null) {
            callback?.invoke(false)
            return
        }

        accessibility.tap(x, y) { success ->
            callback?.invoke(success)
        }
    }

    fun executeMove(
        move: GameSolver.Move,
        callback: ((Boolean) -> Unit)? = null
    ) {
        val bounds = move.tile

        // Coordinates must be supplied by the
        // calibrated board detector.

        callback?.invoke(false)
    }
}

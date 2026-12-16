package com.crazyalpaca.ai

class AutoPlayer {

    @Volatile
    private var running = false

    @Volatile
    private var tapInProgress = false

    fun start() {
        running = true
    }

    fun stop() {
        running = false
    }

    fun isRunning(): Boolean = running

    fun tapTile(
        x: Float,
        y: Float,
        callback: ((Boolean) -> Unit)? = null
    ) {
        if (!running || tapInProgress || !x.isFinite() || !y.isFinite()) {
            callback?.invoke(false)
            return
        }

        val accessibility = AlpacaAccessibilityService.instance
        if (accessibility == null) {
            callback?.invoke(false)
            return
        }

        tapInProgress = true
        accessibility.tap(x, y) { success ->
            tapInProgress = false
            callback?.invoke(success)
        }
    }

    fun executeMove(
        move: GameSolver.Move,
        callback: ((Boolean) -> Unit)? = null
    ) {
        if (move.tile.confidence < GameSolver.MIN_CONFIDENCE) {
            callback?.invoke(false)
            return
        }
        tapTile(move.tile.screenX, move.tile.screenY, callback)
    }
}

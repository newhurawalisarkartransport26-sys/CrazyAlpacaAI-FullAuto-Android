package com.crazyalpaca.ai

class AlpacaController(
    private val solver: AlpacaSolver
) {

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

    fun nextMove(board: GameBoard): GameTile? {
        if (!running) return null
        return solver.findBestMove(board)
    }
}

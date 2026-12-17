package com.crazyalpaca.ai

/**
 * Plans a short sequence of picks rather than greedily choosing the largest
 * visible group. The board is re-scanned after every tap, so newly exposed
 * tiles enter the next plan instead of being guessed in advance.
 */
class GameSolver {
    data class Tile(
        val id: Int,
        val name: String,
        val row: Int,
        val column: Int,
        val confidence: Float,
        val available: Boolean = true,
        val screenX: Float = Float.NaN,
        val screenY: Float = Float.NaN
    )

    data class Move(val tile: Tile, val expectedMatches: Int, val score: Float)

    private data class PlanState(
        val board: Map<String, Int>,
        val tray: Map<String, Int>,
        val traySize: Int,
        val cleared: Int,
        val firstType: String?,
        val depth: Int,
        val score: Float
    )

    private val selectedTiles = mutableListOf<Tile>()

    fun findBestMove(board: List<Tile>, tray: List<String> = emptyList()): Move? {
        val available = board.filter {
            it.available && it.confidence >= MIN_CONFIDENCE &&
                it.screenX.isFinite() && it.screenY.isFinite()
        }
        if (available.isEmpty() || tray.size >= TRAY_CAPACITY) return null

        val boardCounts = available.groupingBy { it.name }.eachCount()
        val trayCounts = tray.groupingBy { it }.eachCount()
        val start = PlanState(
            board = boardCounts,
            tray = trayCounts,
            traySize = tray.size,
            cleared = 0,
            firstType = null,
            depth = 0,
            score = evaluate(boardCounts, trayCounts, tray.size, 0)
        )

        // Beam search examines different pick orders. A triple clears as soon
        // as its third tile is selected, regardless of the order of other types.
        var beam = listOf(start)
        var best = start
        repeat(LOOKAHEAD_PICKS) {
            val next = mutableListOf<PlanState>()
            for (state in beam) {
                if (state.score > best.score) best = state
                for ((type, count) in state.board) {
                    if (count <= 0) continue
                    val newBoard = state.board.toMutableMap()
                    if (count == 1) newBoard.remove(type) else newBoard[type] = count - 1

                    val newTray = state.tray.toMutableMap()
                    val inTray = (newTray[type] ?: 0) + 1
                    var newSize = state.traySize + 1
                    var newCleared = state.cleared
                    if (inTray == 3) {
                        newTray.remove(type)
                        newSize -= 3
                        newCleared++
                    } else {
                        newTray[type] = inTray
                    }
                    if (newSize > MAX_SAFE_TRAY_SIZE) continue

                    val first = state.firstType ?: type
                    val score = evaluate(newBoard, newTray, newSize, newCleared)
                    next.add(
                        PlanState(
                            newBoard, newTray, newSize, newCleared,
                            first, state.depth + 1, score
                        )
                    )
                }
            }
            if (next.isEmpty()) return@repeat
            beam = next
                .distinctBy { stateKey(it) }
                .sortedByDescending { it.score }
                .take(BEAM_WIDTH)
            beam.firstOrNull()?.let { if (it.score > best.score) best = it }
        }

        // Complete an existing tray pair first. This is the safest move:
        // it clears three matching tiles immediately and frees tray capacity.
        // Next prefer a type that can become a triple using only visible tiles.
        val trayPair = trayCounts.entries
            .filter { it.value == 2 && (boardCounts[it.key] ?: 0) > 0 }
            .maxByOrNull { boardCounts[it.key] ?: 0 }?.key
        val oneInTray = trayCounts.entries
            .filter { it.value == 1 && (boardCounts[it.key] ?: 0) >= 2 }
            .maxByOrNull { boardCounts[it.key] ?: 0 }?.key
        val visibleTriple = boardCounts.entries
            .filter { it.value >= 3 }
            .maxByOrNull { it.value }?.key
        val plannedType = trayPair ?: oneInTray ?: visibleTriple
            ?: (beam.maxByOrNull { it.score } ?: best).firstType
            ?: return null
        val candidates = available.filter { it.name == plannedType }
        val trayCount = trayCounts[plannedType] ?: 0
        val boardCount = boardCounts[plannedType] ?: 0
        val projected = trayCount + boardCount
        val moveScore = evaluate(boardCounts, trayCounts, tray.size, 0)
        val chosen = candidates.maxByOrNull { tile ->
            // Prefer a confident, central exposed tile; every tap is followed
            // by a fresh scan, which discovers any tile revealed underneath.
            tile.confidence * 100f - distanceFromBoardCentre(tile, available) * 0.01f
        } ?: return null

        return Move(chosen, projected, moveScore)
    }

    private fun evaluate(
        board: Map<String, Int>,
        tray: Map<String, Int>,
        traySize: Int,
        cleared: Int
    ): Float {
        var potential = 0f
        for ((type, count) in board) {
            val total = count + (tray[type] ?: 0)
            potential += when {
                total >= 3 -> 22f + (total / 3) * 8f
                total == 2 -> 12f
                total == 1 -> 1.5f
                else -> 0f
            }
        }
        // Strongly penalize a crowded tray; reward plans that clear triples.
        return cleared * 120f + potential - traySize * 13f - traySize * traySize * 3.5f
    }

    private fun distanceFromBoardCentre(tile: Tile, board: List<Tile>): Float {
        val centreX = board.map { it.screenX }.average().toFloat()
        val centreY = board.map { it.screenY }.average().toFloat()
        return kotlin.math.abs(tile.screenX - centreX) +
            kotlin.math.abs(tile.screenY - centreY)
    }

    private fun stateKey(state: PlanState): String {
        val b = state.board.toSortedMap().entries.joinToString { "${it.key}:${it.value}" }
        val t = state.tray.toSortedMap().entries.joinToString { "${it.key}:${it.value}" }
        return "$b|$t|${state.traySize}|${state.depth}|${state.firstType}"
    }

    fun recordSelection(tile: Tile) { selectedTiles.add(tile) }
    fun getSelectedTiles(): List<Tile> = selectedTiles.toList()
    fun reset() { selectedTiles.clear() }

    companion object {
        const val MIN_CONFIDENCE = 0.82f
        private const val TRAY_CAPACITY = 7
        private const val MAX_SAFE_TRAY_SIZE = 5
        private const val LOOKAHEAD_PICKS = 8
        private const val BEAM_WIDTH = 80
    }
}

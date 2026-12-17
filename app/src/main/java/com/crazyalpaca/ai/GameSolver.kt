package com.crazyalpaca.ai

/** Risk-aware planner for the seven-slot triple-match rack. */
class GameSolver {
    data class Tile(
        val id: Int, val name: String, val row: Int, val column: Int,
        val confidence: Float, val available: Boolean = true,
        val screenX: Float = Float.NaN, val screenY: Float = Float.NaN
    )
    data class Move(val tile: Tile, val expectedMatches: Int, val score: Float)
    private data class PlanState(
        val board: Map<String, Int>, val tray: Map<String, Int>,
        val traySize: Int, val cleared: Int, val firstType: String?,
        val depth: Int, val score: Float
    )
    private val selectedTiles = mutableListOf<Tile>()

    fun findBestMove(board: List<Tile>, tray: List<String> = emptyList(), orderTarget: String? = null): Move? {
        val available = board.filter {
            it.available && it.confidence >= MIN_CONFIDENCE &&
                it.name.isNotBlank() && it.screenX.isFinite() && it.screenY.isFinite()
        }
        if (available.isEmpty() || tray.size >= TRAY_CAPACITY) return null

        val boardCounts = available.groupingBy { it.name }.eachCount()
        val trayCounts = tray.groupingBy { it }.eachCount()
        val initial = PlanState(boardCounts, trayCounts, tray.size, 0, null, 0,
            evaluate(boardCounts, trayCounts, tray.size, 0))

        // Explore different pick orders; every branch models an immediate triple clear.
        var beam = listOf(initial)
        var bestPlan: PlanState? = null
        repeat(LOOKAHEAD_PICKS) {
            val next = ArrayList<PlanState>()
            for (state in beam) {
                for ((type, count) in state.board) {
                    if (count <= 0) continue
                    val newBoard = state.board.toMutableMap()
                    if (count == 1) newBoard.remove(type) else newBoard[type] = count - 1
                    val newTray = state.tray.toMutableMap()
                    val inTray = (newTray[type] ?: 0) + 1
                    var newSize = state.traySize + 1
                    var cleared = state.cleared
                    if (inTray == 3) {
                        newTray.remove(type)
                        newSize -= 3
                        cleared++
                    } else newTray[type] = inTray
                    if (newSize > MAX_PLANNED_TRAY_SIZE) continue
                    val first = state.firstType ?: type
                    val candidate = PlanState(newBoard, newTray, newSize, cleared,
                        first, state.depth + 1,
                        evaluate(newBoard, newTray, newSize, cleared))
                    next.add(candidate)
                    if (bestPlan == null || candidate.score > bestPlan!!.score) bestPlan = candidate
                }
            }
            if (next.isEmpty()) return@repeat
            beam = next.distinctBy { stateKey(it) }
                .sortedByDescending { it.score }.take(BEAM_WIDTH)
        }

        // Tactical order: finish a rack pair, complete a rack singleton,
        // clear a visible triple, then build a pair before opening a singleton.
        val trayPair = trayCounts.entries.filter {
            it.value == 2 && (boardCounts[it.key] ?: 0) > 0
        }.maxByOrNull { (boardCounts[it.key] ?: 0) + if (it.key == "diamond") 1000 else 0 }?.key
        val traySingle = trayCounts.entries.filter {
            it.value == 1 && (boardCounts[it.key] ?: 0) >= 2
        }.maxByOrNull { (boardCounts[it.key] ?: 0) + if (it.key == "diamond") 1000 else 0 }?.key
        val boardTriple = boardCounts.entries.filter { it.value >= 3 }
            .maxByOrNull { it.value + if (it.key == "diamond") 1000 else 0 }?.key
        val boardPair = boardCounts.entries.filter { it.value == 2 }
            .maxByOrNull { it.value }?.key

        // The order-bar target is the actual quest objective. If the visible
        // board plus tray already contains a complete target triple, finish it
        // before clearing an unrelated group; this earns the next item reward.
        val objectiveCompletion = orderTarget?.takeIf {
            (trayCounts[it] ?: 0) + (boardCounts[it] ?: 0) >= 3 &&
                (boardCounts[it] ?: 0) > 0
        }

        // When the order target has at least two visible copies (including
        // one already in the rack), build that quest group before opening an
        // unrelated singleton. This is limited to a roomy rack; near capacity
        // the solver still insists on an immediate triple clear.
        val objectiveProgress = orderTarget?.takeIf {
            (boardCounts[it] ?: 0) > 0 &&
                (boardCounts[it] ?: 0) + (trayCounts[it] ?: 0) >= 2 &&
                tray.size <= 4
        }

        // Near a full rack, only take a move that completes a triple now.
        val immediateClear = objectiveCompletion ?: trayPair ?: traySingle ?: boardTriple
        if (tray.size >= 5 && immediateClear == null) return null

        val planned = objectiveCompletion ?: objectiveProgress ?: immediateClear
            ?: boardPair ?: bestPlan?.firstType ?: return null
        val candidates = available.filter { it.name == planned }
        val chosen = candidates.maxByOrNull { tile ->
            tile.confidence * 100f - distanceFromCentre(tile, available) * 0.02f
        } ?: return null
        val projected = (trayCounts[planned] ?: 0) + (boardCounts[planned] ?: 0)
        return Move(chosen, projected, evaluate(boardCounts, trayCounts, tray.size, 0))
    }

    private fun evaluate(board: Map<String, Int>, tray: Map<String, Int>,
        traySize: Int, cleared: Int): Float {
        var potential = 0f
        for ((type, count) in board) {
            val inTray = tray[type] ?: 0
            potential += when {
                inTray == 2 && count > 0 -> 48f + count * 3f
                inTray == 1 && count >= 2 -> 38f + count * 2f
                count >= 3 -> 34f + count * 3f
                count == 2 -> 20f
                count == 1 && inTray == 1 -> 11f
                count == 1 -> 0.25f
                else -> 0f
            }
        }
        return cleared * 260f + potential - traySize * 22f - traySize * traySize * 5f
    }

    private fun distanceFromCentre(tile: Tile, board: List<Tile>): Float {
        val cx = board.map { it.screenX }.average().toFloat()
        val cy = board.map { it.screenY }.average().toFloat()
        return kotlin.math.abs(tile.screenX - cx) + kotlin.math.abs(tile.screenY - cy)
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
        private const val MAX_PLANNED_TRAY_SIZE = 5
        private const val LOOKAHEAD_PICKS = 10
        private const val BEAM_WIDTH = 256
    }
}

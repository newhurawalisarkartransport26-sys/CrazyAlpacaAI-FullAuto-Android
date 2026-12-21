package com.crazyalpaca.ai

import kotlin.math.abs

/**
 * Crazy Alpaca V2 planner.
 *
 * Plans only from tiles that the current frame proves are exposed. It never
 * predicts hidden tiles: the caller rescans after every confirmed tap.
 * Unknown tray entries are occupancy blockers and can never form a match.
 */
class GameSolver {
    data class Tile(
        val id: Int, val name: String, val row: Int, val column: Int,
        val confidence: Float, val available: Boolean = true,
        val screenX: Float = Float.NaN, val screenY: Float = Float.NaN,
        val tripleVerified: Boolean = false
    )
    data class Move(val tile: Tile, val expectedMatches: Int, val score: Float)

    private data class State(
        val board: Map<String, Int>,
        val rack: Map<String, Int>,
        val first: String?,
        val triples: Int,
        val risk: Int,
        val depth: Int
    )

    private val selectedTiles = mutableListOf<Tile>()

    fun findBestMove(
        board: List<Tile>,
        tray: List<String> = emptyList(),
        orderTarget: String? = null
    ): Move? {
        val visible = board.filter {
            it.available && it.confidence >= MIN_CONFIDENCE &&
                it.name.isNotBlank() && !it.name.startsWith(UNKNOWN_PREFIX) &&
                it.screenX.isFinite() && it.screenY.isFinite()
        }
        if (visible.isEmpty() || tray.size > TRAY_CAPACITY) return null

        val boardCounts = visible.groupingBy { normalizeType(it.name) }.eachCount()
        val rackCounts = tray.groupingBy { normalizeType(it) }.eachCount()

        // Triple Match Solver principle: finish a currently completable set
        // before considering any other tile. Unknown tray slots still consume
        // capacity but are deliberately excluded from identity matching.
        val ready = boardCounts.keys.filter {
            it != UNKNOWN_TYPE && (boardCounts[it] ?: 0) + (rackCounts[it] ?: 0) >= 3
        }
        if (ready.isNotEmpty()) {
            val type = ready.maxWithOrNull(
                compareBy<String> { rackCounts[it] ?: 0 }
                    .thenBy { boardCounts[it] ?: 0 }
                    .thenBy { if (it == normalizeType(orderTarget ?: "")) 1 else 0 }
                    .thenBy { if (it == DIAMOND_TYPE) 1 else 0 }
            ) ?: return null
            return makeMove(type, visible, boardCounts, rackCounts, 10000f)
        }

        // Seven-slot safety: never add a tile when it would consume the last
        // free slot. At six occupied slots, wait for a real match or recovery.
        if (tray.size >= TRAY_CAPACITY - 1) return null

        // Pair-first heuristic from the triple-match DFS solver. Prefer a type
        // already represented twice across the live tray and exposed board.
        // This avoids creating a fresh singleton when an existing pair can be
        // advanced. If several pairs exist, favour the one already in the tray,
        // then the largest exposed group, then order target and diamond.
        val pairCandidates = boardCounts.keys.filter {
            it != UNKNOWN_TYPE && (boardCounts[it] ?: 0) + (rackCounts[it] ?: 0) == 2
        }
        if (pairCandidates.isNotEmpty()) {
            val pairType = pairCandidates.maxWithOrNull(
                compareBy<String> { rackCounts[it] ?: 0 }
                    .thenBy { boardCounts[it] ?: 0 }
                    .thenBy { if (it == normalizeType(orderTarget ?: "")) 1 else 0 }
                    .thenBy { if (it == DIAMOND_TYPE) 1 else 0 }
            ) ?: return null
            return makeMove(pairType, visible, boardCounts, rackCounts, 5000f)
        }

        val firstType = search(boardCounts, rackCounts, orderTarget) ?: return null
        val typeCount = (rackCounts[firstType] ?: 0) + (boardCounts[firstType] ?: 0)
        val score = 100f + typeCount * 10f +
            (if ((rackCounts[firstType] ?: 0) == 1) 35f else 0f) +
            (if (firstType == normalizeType(orderTarget ?: "")) 8f else 0f) +
            (if (firstType == DIAMOND_TYPE) 5f else 0f)
        return makeMove(firstType, visible, boardCounts, rackCounts, score)
    }

    private fun normalizeType(value: String): String =
        value.trim().lowercase().ifBlank { UNKNOWN_TYPE }

    private fun search(
        board: Map<String, Int>,
        rack: Map<String, Int>,
        target: String?
    ): String? {
        var beam = listOf(State(board, rack, null, 0, 0, 0))
        var best: State? = null

        repeat(SEARCH_DEPTH) {
            val expanded = ArrayList<State>()
            for (state in beam) {
                if (state.rack.values.sum() >= TRAY_CAPACITY) continue
                for ((type, count) in state.board.toSortedMap()) {
                    if (count <= 0) continue
                    val nextBoard = state.board.toMutableMap()
                    if (count == 1) nextBoard.remove(type) else nextBoard[type] = count - 1

                    val nextRack = state.rack.toMutableMap()
                    val newCount = (nextRack[type] ?: 0) + 1
                    var triples = state.triples
                    var risk = state.risk
                    if (newCount == 3) {
                        nextRack.remove(type)
                        triples++
                    } else {
                        nextRack[type] = newCount
                        val occupied = nextRack.values.sum()
                        // Never plan a move that fills the final slot.
                        if (occupied >= TRAY_CAPACITY) continue
                        if (newCount == 1) risk += 2
                    }
                    expanded.add(
                        State(
                            nextBoard, nextRack, state.first ?: type,
                            triples, risk, state.depth + 1
                        )
                    )
                }
            }
            if (expanded.isEmpty()) return@repeat
            beam = expanded
                .distinctBy { it.board.toSortedMap().toString() + "|" + it.rack.toSortedMap() }
                .sortedByDescending { evaluate(it, target) }
                .take(BEAM_WIDTH)
            val candidate = beam.maxByOrNull { evaluate(it, target) }
            if (candidate != null && (best == null ||
                    evaluate(candidate, target) > evaluate(best!!, target))) {
                best = candidate
            }
        }
        return best?.first
    }

    private fun evaluate(state: State, target: String?): Float {
        val occupied = state.rack.values.sum()
        val pairs = state.rack.values.count { it == 2 }
        val singles = state.rack.values.count { it == 1 }
        val targetCount = if (target == null) 0 else state.rack[target] ?: 0
        return state.triples * 1000f +
            pairs * 42f - singles * 18f - occupied * 5f -
            state.risk * 3f + targetCount * 4f + state.depth * 0.2f
    }

    private fun makeMove(
        type: String,
        available: List<Tile>,
        boardCounts: Map<String, Int>,
        trayCounts: Map<String, Int>,
        score: Float
    ): Move? {
        val chosen = available.asSequence().filter { normalizeType(it.name) == type }
            .maxByOrNull { it.confidence * 100f - distanceFromCentre(it, available) * 0.01f }
            ?: return null
        return Move(chosen, (trayCounts[type] ?: 0) + (boardCounts[type] ?: 0), score)
    }

    private fun distanceFromCentre(tile: Tile, board: List<Tile>): Float {
        val cx = board.map { it.screenX }.average().toFloat()
        val cy = board.map { it.screenY }.average().toFloat()
        return abs(tile.screenX - cx) + abs(tile.screenY - cy)
    }

    fun recordSelection(tile: Tile) { selectedTiles.add(tile) }
    fun getSelectedTiles(): List<Tile> = selectedTiles.toList()
    fun reset() { selectedTiles.clear() }

    companion object {
        const val MIN_CONFIDENCE = 0.70f
        private const val TRAY_CAPACITY = 7
        private const val UNKNOWN_PREFIX = "__unknown_tray_"
        private const val UNKNOWN_TYPE = "__unknown__"
        private const val DIAMOND_TYPE = "diamond"
        private const val SEARCH_DEPTH = 7
        private const val BEAM_WIDTH = 96
    }
}

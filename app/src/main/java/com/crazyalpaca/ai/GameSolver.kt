package com.crazyalpaca.ai

/**
 * Risk-aware planner for WePlay Alpaca Challenge.
 *
 * The board detector supplies currently exposed tiles only. Hidden tiles are
 * deliberately not guessed: after every tap the scanner must capture the new
 * board and plan again. A short beam search plans the best sequence possible
 * from the currently visible set while respecting the seven-slot rack.
 */
class GameSolver {
    data class Tile(
        val id: Int, val name: String, val row: Int, val column: Int,
        val confidence: Float, val available: Boolean = true,
        val screenX: Float = Float.NaN, val screenY: Float = Float.NaN
    )
    data class Move(val tile: Tile, val expectedMatches: Int, val score: Float)

    private val selectedTiles = mutableListOf<Tile>()

    private data class SearchState(
        val board: Map<String, Int>,
        val rack: Map<String, Int>,
        val score: Float,
        val firstType: String?,
        val depth: Int
    )

    fun findBestMove(
        board: List<Tile>,
        tray: List<String> = emptyList(),
        orderTarget: String? = null
    ): Move? {
        val available = board.filter {
            it.available && it.confidence >= MIN_CONFIDENCE &&
                it.name.isNotBlank() && it.screenX.isFinite() && it.screenY.isFinite() &&
                !it.name.startsWith(UNKNOWN_PREFIX)
        }
        if (available.isEmpty()) return null

        val boardCounts = available.groupingBy { it.name }.eachCount()
        val trayCounts = tray.groupingBy { it }.eachCount()
        val rackSize = tray.size

        // Finish any set of three already available across the visible
        // board and live rack before starting an unrelated tile type. The
        // scanner re-reads the board after every tap, so this repeats until
        // the game clears the set or reveals a different board state.
        val completableTypes = boardCounts.keys.filter { type ->
            (trayCounts[type] ?: 0) + (boardCounts[type] ?: 0) >= 3
        }
        if (completableTypes.isNotEmpty()) {
            val type = completableTypes.maxByOrNull { key ->
                val total = (trayCounts[key] ?: 0) + (boardCounts[key] ?: 0)
                val confidence = available.filter { it.name == key }
                    .maxOfOrNull { it.confidence } ?: 0f
                total * 1000 +
                    (trayCounts[key] ?: 0) * 100 +
                    objectiveBonus(key, orderTarget) +
                    (confidence * 10).toInt()
            } ?: return null
            return makeMove(type, available, boardCounts, trayCounts, 10000f)
        }

        // If the rack is full, never add a tile. The only legal rescue is a
        // one-tap triple, handled above.
        if (rackSize >= TRAY_CAPACITY) return null

        // Search up to one rack's worth of moves. This can see plans such as
        // "take these three visible carrots" or "finish the pair already in
        // the rack", rather than greedily choosing the first detected tile.
        val firstType = searchFirstMove(boardCounts, trayCounts, orderTarget)
        if (firstType != null) {
            val plannedScore = if ((trayCounts[firstType] ?: 0) == 2) 1000f else 100f
            return makeMove(firstType, available, boardCounts, trayCounts, plannedScore)
        }

        return null
    }

    private fun searchFirstMove(
        initialBoard: Map<String, Int>,
        initialRack: Map<String, Int>,
        orderTarget: String?
    ): String? {
        var beam = listOf(
            SearchState(initialBoard, initialRack, 0f, null, 0)
        )
        var best: SearchState? = null

        for (depth in 0 until SEARCH_DEPTH) {
            val expanded = ArrayList<SearchState>()
            for (state in beam) {
                val occupied = state.rack.values.sum()
                if (occupied >= TRAY_CAPACITY) continue

                for ((type, remaining) in state.board) {
                    if (remaining <= 0) continue
                    val nextBoard = state.board.toMutableMap()
                    nextBoard[type] = remaining - 1
                    if (nextBoard[type] == 0) nextBoard.remove(type)

                    val nextRack = state.rack.toMutableMap()
                    val newCount = (nextRack[type] ?: 0) + 1
                    var reward = 2f + objectiveBonus(type, orderTarget) * 0.12f

                    if (newCount >= 3) {
                        nextRack.remove(type)
                        reward += TRIPLE_REWARD
                    } else {
                        nextRack[type] = newCount
                        // Filling the seventh slot without a triple is an
                        // immediate loss, so never include that branch.
                        if (nextRack.values.sum() >= TRAY_CAPACITY) continue
                        reward += if (newCount == 2) PAIR_REWARD else SINGLE_REWARD
                    }

                    val next = SearchState(
                        nextBoard,
                        nextRack,
                        state.score + reward + rackHeuristic(nextRack),
                        state.firstType ?: type,
                        state.depth + 1
                    )
                    expanded.add(next)
                }
            }
            if (expanded.isEmpty()) break

            val ranked = expanded
                .distinctBy { stateKey(it) }
                .sortedByDescending { it.score + it.depth * 0.25f }
            beam = ranked.take(BEAM_WIDTH)
            best = beam.maxByOrNull { it.score + it.depth * 0.25f }
        }
        return best?.firstType
    }

    private fun stateKey(state: SearchState): String =
        state.board.toSortedMap().toString() + "|" + state.rack.toSortedMap().toString() +
            "|" + state.firstType

    private fun rackHeuristic(rack: Map<String, Int>): Float {
        var value = -rack.values.sum() * RACK_SLOT_PENALTY
        for (count in rack.values) {
            value += when (count) {
                2 -> PAIR_HEURISTIC
                1 -> SINGLE_HEURISTIC
                else -> 0f
            }
        }
        return value
    }

    private fun makeMove(
        type: String,
        available: List<Tile>,
        boardCounts: Map<String, Int>,
        trayCounts: Map<String, Int>,
        score: Float
    ): Move? {
        val chosen = available.filter { it.name == type }.maxByOrNull { tile ->
            tile.confidence * 100f - distanceFromCentre(tile, available) * 0.01f
        } ?: return null
        return Move(
            chosen,
            (trayCounts[type] ?: 0) + (boardCounts[type] ?: 0),
            score
        )
    }

    private fun objectiveBonus(type: String, target: String?): Int = when {
        target != null && type == target -> 100
        // Purple diamonds charge the shared Alpaca ability, so prefer them
        // when the move is otherwise similarly safe.
        type == DIAMOND_TYPE -> 65
        else -> 0
    }

    private fun distanceFromCentre(tile: Tile, board: List<Tile>): Float {
        val cx = board.map { it.screenX }.average().toFloat()
        val cy = board.map { it.screenY }.average().toFloat()
        return kotlin.math.abs(tile.screenX - cx) + kotlin.math.abs(tile.screenY - cy)
    }

    fun recordSelection(tile: Tile) { selectedTiles.add(tile) }
    fun getSelectedTiles(): List<Tile> = selectedTiles.toList()
    fun reset() { selectedTiles.clear() }

    companion object {
        const val MIN_CONFIDENCE = 0.74f
        private const val TRAY_CAPACITY = 7
        private const val UNKNOWN_PREFIX = "__unknown_tray_"
        private const val DIAMOND_TYPE = "diamond"
        private const val SEARCH_DEPTH = 7
        private const val BEAM_WIDTH = 64
        private const val TRIPLE_REWARD = 180f
        private const val PAIR_REWARD = 30f
        private const val SINGLE_REWARD = -12f
        private const val RACK_SLOT_PENALTY = 4f
        private const val PAIR_HEURISTIC = 24f
        private const val SINGLE_HEURISTIC = -10f
    }
}

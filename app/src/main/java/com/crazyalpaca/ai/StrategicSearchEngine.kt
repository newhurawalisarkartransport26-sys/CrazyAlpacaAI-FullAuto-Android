package com.crazyalpaca.ai

/**
 * Deterministic look-ahead planner for the currently exposed Crazy Alpaca tiles.
 *
 * Important model boundary: a screenshot only proves which tiles are exposed now.
 * The engine therefore plans a short safe sequence over that verified set and
 * the caller must capture/re-detect after every tap to discover newly uncovered
 * tiles. It never invents hidden tile identities or coordinates.
 */
class StrategicSearchEngine(
    private val beamWidth: Int = DEFAULT_BEAM_WIDTH,
    private val searchDepth: Int = DEFAULT_SEARCH_DEPTH,
    private val confidenceFloor: Float = DEFAULT_CONFIDENCE
) {
    private data class Node(
        val remaining: IntArray,
        val rack: IntArray,
        val firstType: Int,
        val cleared: Int,
        val depth: Int,
        val risk: Int
    )

    fun findBestMove(
        board: List<GameSolver.Tile>,
        tray: List<String>,
        orderTarget: String? = null
    ): GameSolver.Move? {
        if (tray.size > TRAY_CAPACITY) return null
        val visible = board.filter {
            it.available && it.confidence >= confidenceFloor &&
                it.name.isNotBlank() && !it.name.startsWith(UNKNOWN_PREFIX) &&
                it.screenX.isFinite() && it.screenY.isFinite()
        }
        if (visible.isEmpty()) return null

        val names = (visible.map { normalize(it.name) } +
            tray.filterNot { it.startsWith(UNKNOWN_PREFIX) }.map(::normalize))
            .distinct().sorted()
        if (names.isEmpty()) return null
        val index = names.withIndex().associate { it.value to it.index }
        val initialRemaining = IntArray(names.size)
        val initialRack = IntArray(names.size)
        visible.forEach { initialRemaining[index.getValue(normalize(it.name))]++ }
        tray.forEach { item ->
            if (!item.startsWith(UNKNOWN_PREFIX)) {
                index[normalize(item)]?.let { initialRack[it]++ }
            }
        }

        // Finish a verified triple before starting another set.
        val immediate = names.indices.filter {
            initialRemaining[it] + initialRack[it] >= 3 && initialRemaining[it] > 0
        }.maxWithOrNull(
            compareBy<Int> { initialRack[it] }
                .thenBy { initialRemaining[it] }
                .thenBy { if (names[it] == normalize(orderTarget.orEmpty())) 1 else 0 }
        )
        if (immediate != null) {
            return chooseTile(names[immediate], visible, initialRemaining[immediate],
                initialRack[immediate], 10_000f)
        }

        // At six occupied slots, only a move that completes a triple is safe.
        val occupiedInitially = tray.size
        if (occupiedInitially >= TRAY_CAPACITY - 1) return null

        val root = Node(initialRemaining, initialRack, -1, 0, 0, 0)
        var beam = listOf(root)
        var best: Node? = null
        val maxDepth = minOf(searchDepth, visible.size)
        repeat(maxDepth) {
            val next = ArrayList<Node>()
            for (node in beam) {
                for (type in names.indices) {
                    if (node.remaining[type] <= 0) continue
                    val remaining = node.remaining.copyOf()
                    val rack = node.rack.copyOf()
                    remaining[type]--
                    rack[type]++
                    var cleared = node.cleared
                    if (rack[type] == 3) {
                        rack[type] = 0
                        cleared++
                    }
                    val occupied = rack.sum() + (occupiedInitially - initialRack.sum())
                    // Unknown tray icons consume capacity, but never match.
                    val unknownOccupied = tray.count { it.startsWith(UNKNOWN_PREFIX) }
                    val totalOccupied = rack.sum() + unknownOccupied
                    if (totalOccupied >= TRAY_CAPACITY) continue
                    val singles = rack.count { it == 1 }
                    val pairs = rack.count { it == 2 }
                    val risk = node.risk + if (rack[type] == 1) 1 else 0
                    next.add(Node(
                        remaining, rack,
                        if (node.firstType < 0) type else node.firstType,
                        cleared, node.depth + 1, risk
                    ))
                }
            }
            if (next.isEmpty()) return@repeat
            val deduped = LinkedHashMap<String, Node>()
            next.forEach { candidate ->
                val key = candidate.remaining.joinToString(",") + "|" +
                    candidate.rack.joinToString(",")
                val old = deduped[key]
                if (old == null || score(candidate, unknownTrayCount(tray)) >
                    score(old, unknownTrayCount(tray))) deduped[key] = candidate
            }
            beam = deduped.values.sortedByDescending {
                score(it, unknownTrayCount(tray))
            }.take(beamWidth)
            beam.firstOrNull()?.let { candidate ->
                if (best == null || score(candidate, unknownTrayCount(tray)) >
                    score(best!!, unknownTrayCount(tray))) best = candidate
            }
        }

        val selected = best ?: return null
        if (selected.firstType < 0) return null
        val type = names[selected.firstType]
        val chosen = chooseTile(
            type, visible, initialRemaining[selected.firstType],
            initialRack[selected.firstType],
            score(selected, unknownTrayCount(tray))
        ) ?: return null
        // A no-clear move at a nearly full tray is deliberately rejected.
        if (tray.size >= TRAY_CAPACITY - 2 &&
            selected.cleared == 0) return null
        return chosen
    }

    private fun score(node: Node, unknown: Int): Float {
        val occupied = node.rack.sum() + unknown
        val pairs = node.rack.count { it == 2 }
        val singles = node.rack.count { it == 1 }
        val stranded = node.rack.count { it > 0 && it < 3 }
        val remainingTiles = node.remaining.sum()
        return node.cleared * 1200f +
            pairs * 105f -
            singles * 52f -
            stranded * 18f -
            occupied * 8f -
            node.risk * 5f -
            remainingTiles * 0.15f +
            node.depth * 0.1f
    }

    private fun chooseTile(
        type: String,
        visible: List<GameSolver.Tile>,
        boardCount: Int,
        rackCount: Int,
        score: Float
    ): GameSolver.Move? {
        val tile = visible.asSequence()
            .filter { normalize(it.name) == type }
            .maxByOrNull { it.confidence }
            ?: return null
        return GameSolver.Move(tile, boardCount + rackCount, score)
    }

    private fun unknownTrayCount(tray: List<String>) =
        tray.count { it.startsWith(UNKNOWN_PREFIX) }

    private fun normalize(value: String) = value.trim().lowercase()

    companion object {
        private const val TRAY_CAPACITY = 7
        private const val UNKNOWN_PREFIX = "__unknown_tray_"
        private const val DEFAULT_BEAM_WIDTH = 384
        private const val DEFAULT_SEARCH_DEPTH = 12
        private const val DEFAULT_CONFIDENCE = 0.70f
    }
}

package com.crazyalpaca.ai

/**
 * Android adaptation of the NB-Dragon SheepSolver search model.
 *
 * NB-Dragon's original solver searches a complete layered map and maintains
 * reversible card/slot pools. This Android game currently exposes only the
 * tile faces visible in a screenshot, so this engine performs the same
 * backtracking + reversible three-slot clearing over that verified snapshot.
 * The caller MUST rescan after each confirmed tap to add newly uncovered faces.
 *
 * No hidden card identity or occlusion edge is fabricated here.
 */
class NbDragonBacktrackingEngine(
    private val nodeLimit: Int = DEFAULT_NODE_LIMIT,
    private val minimumConfidence: Float = MIN_CONFIDENCE
) {
    enum class Strategy {
        NORMAL,
        PAIR_FIRST,
        MOST_COMMON,
        LEFT_TO_RIGHT,
        RIGHT_TO_LEFT,
        TOP_TO_BOTTOM,
        BOTTOM_TO_TOP
    }

    data class Plan(
        val firstMove: GameSolver.Move?,
        val solvedSnapshot: Boolean,
        val exploredStates: Int,
        val plannedPicks: Int,
        val strategy: Strategy
    )

    private data class SearchState(
        val remaining: IntArray,
        val rack: IntArray,
        val firstType: Int,
        val depth: Int
    )

    fun plan(
        board: List<GameSolver.Tile>,
        tray: List<String>,
        strategy: Strategy = Strategy.PAIR_FIRST
    ): Plan {
        if (tray.size > TRAY_CAPACITY) return Plan(null, false, 0, 0, strategy)
        val visible = board.filter {
            it.available && it.confidence >= minimumConfidence &&
                it.name.isNotBlank() && !it.name.startsWith(UNKNOWN_PREFIX) &&
                it.screenX.isFinite() && it.screenY.isFinite()
        }
        if (visible.isEmpty()) return Plan(null, false, 0, 0, strategy)

        val names = (visible.map { norm(it.name) } +
            tray.filterNot { it.startsWith(UNKNOWN_PREFIX) }.map(::norm))
            .distinct().sorted()
        val typeIndex = names.withIndex().associate { it.value to it.index }
        val remaining = IntArray(names.size)
        val rack = IntArray(names.size)
        visible.forEach { remaining[typeIndex.getValue(norm(it.name))]++ }
        tray.filterNot { it.startsWith(UNKNOWN_PREFIX) }.forEach {
            typeIndex[norm(it)]?.let { index -> rack[index]++ }
        }
        val unknownOccupied = tray.count { it.startsWith(UNKNOWN_PREFIX) }
        if (rack.sum() + unknownOccupied > TRAY_CAPACITY) {
            return Plan(null, false, 0, 0, strategy)
        }

        // A real existing pair/triple is always searched before opening a new set.
        val candidates = names.indices.filter { remaining[it] > 0 }
        val ordered = orderCandidates(candidates, names, remaining, rack, visible, strategy)
        var explored = 0
        var bestDepth = -1
        var bestFirst = -1
        val failed = HashSet<String>()
        val path = ArrayList<Int>()
        var solution: List<Int>? = null

        fun stateKey(): String = remaining.joinToString(",") + "|" + rack.joinToString(",")

        fun dfs(depth: Int): Boolean {
            explored++
            if (remaining.sum() == 0) {
                solution = path.toList()
                return true
            }
            if (explored > nodeLimit) return false

            val key = stateKey()
            if (!failed.add(key)) return false

            if (depth > bestDepth) {
                bestDepth = depth
                bestFirst = path.firstOrNull() ?: -1
            }

            val nextTypes = orderCandidates(
                names.indices.filter { remaining[it] > 0 },
                names, remaining, rack, visible, strategy
            )
            for (type in nextTypes) {
                remaining[type]--
                rack[type]++
                var cleared = false
                if (rack[type] == 3) {
                    rack[type] = 0
                    cleared = true
                }
                val occupied = rack.sum() + unknownOccupied
                if (occupied < TRAY_CAPACITY) {
                    path.add(type)
                    if (dfs(depth + 1)) return true
                    path.removeAt(path.lastIndex)
                }
                if (cleared) rack[type] = 3 else rack[type]--
                remaining[type]++
                if (explored > nodeLimit) break
            }
            return false
        }

        val solved = dfs(0)
        val firstType = solution?.firstOrNull() ?: bestFirst
        if (firstType < 0) return Plan(null, false, explored, bestDepth.coerceAtLeast(0), strategy)

        // A nearly full tray only permits an immediate verified triple.
        val firstName = names[firstType]
        val immediateTriple = (remaining[firstType] + rack[firstType]) >= 3 &&
            (tray.any { !it.startsWith(UNKNOWN_PREFIX) && norm(it) == firstName } ||
                remaining[firstType] >= 3)
        if (tray.size >= TRAY_CAPACITY - 1 && !immediateTriple) {
            return Plan(null, solved, explored, solution?.size ?: bestDepth, strategy)
        }

        val chosen = choosePhysicalTile(firstName, visible, strategy) ?: return
            Plan(null, solved, explored, solution?.size ?: bestDepth, strategy)
        val expected = (visible.count { norm(it.name) == firstName } +
            tray.count { !it.startsWith(UNKNOWN_PREFIX) && norm(it) == firstName })
        return Plan(
            GameSolver.Move(chosen, expected, if (solved) 10000f else bestDepth.toFloat()),
            solved, explored, solution?.size ?: bestDepth, strategy
        )
    }

    private fun orderCandidates(
        candidates: List<Int>,
        names: List<String>,
        remaining: IntArray,
        rack: IntArray,
        visible: List<GameSolver.Tile>,
        strategy: Strategy
    ): List<Int> = candidates.sortedWith { a, b ->
        val pairA = rack[a] == 2
        val pairB = rack[b] == 2
        val trayA = rack[a] > 0
        val trayB = rack[b] > 0
        val pairFirst = when {
            pairA != pairB -> if (pairA) -1 else 1
            trayA != trayB -> if (trayA) -1 else 1
            else -> 0
        }
        if (strategy == Strategy.PAIR_FIRST && pairFirst != 0) return@sortedWith pairFirst
        if (strategy == Strategy.MOST_COMMON) {
            val common = remaining[b].compareTo(remaining[a])
            if (common != 0) return@sortedWith common
        }
        if (strategy == Strategy.PAIR_FIRST) {
            val count = (remaining[b] + rack[b]).compareTo(remaining[a] + rack[a])
            if (count != 0) return@sortedWith count
        }
        val tileA = choosePhysicalTile(names[a], visible, strategy)
        val tileB = choosePhysicalTile(names[b], visible, strategy)
        val position = when (strategy) {
            Strategy.LEFT_TO_RIGHT -> (tileA?.screenX ?: 0f).compareTo(tileB?.screenX ?: 0f)
            Strategy.RIGHT_TO_LEFT -> (tileB?.screenX ?: 0f).compareTo(tileA?.screenX ?: 0f)
            Strategy.TOP_TO_BOTTOM -> (tileA?.screenY ?: 0f).compareTo(tileB?.screenY ?: 0f)
            Strategy.BOTTOM_TO_TOP -> (tileB?.screenY ?: 0f).compareTo(tileA?.screenY ?: 0f)
            else -> 0
        }
        if (position != 0) position else names[a].compareTo(names[b])
    }

    private fun choosePhysicalTile(
        type: String,
        visible: List<GameSolver.Tile>,
        strategy: Strategy
    ): GameSolver.Tile? {
        val matching = visible.filter { norm(it.name) == type }
        return when (strategy) {
            Strategy.LEFT_TO_RIGHT -> matching.minByOrNull { it.screenX }
            Strategy.RIGHT_TO_LEFT -> matching.maxByOrNull { it.screenX }
            Strategy.TOP_TO_BOTTOM -> matching.minByOrNull { it.screenY }
            Strategy.BOTTOM_TO_TOP -> matching.maxByOrNull { it.screenY }
            else -> matching.maxByOrNull { it.confidence }
        }
    }

    private fun norm(value: String) = value.trim().lowercase()

    companion object {
        private const val TRAY_CAPACITY = 7
        private const val UNKNOWN_PREFIX = "__unknown_tray_"
        private const val MIN_CONFIDENCE = 0.70f
        private const val DEFAULT_NODE_LIMIT = 120_000
    }
}

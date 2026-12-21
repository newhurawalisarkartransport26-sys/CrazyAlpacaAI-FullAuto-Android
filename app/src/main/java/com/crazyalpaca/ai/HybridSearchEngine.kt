package com.crazyalpaca.ai

import java.util.PriorityQueue
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Hybrid SheepNSheep planner:
 * - NB-Dragon: reversible backtracking, pair-first ordering and six order modes.
 * - duule: heuristic best-first/BFS frontier, parallel root branches and state pruning.
 *
 * The planner only models verified exposed tiles. It returns one tap; the app must
 * capture and recognize the board again before planning the next tap.
 */
class HybridSearchEngine(
    private val maxNodesPerRoot: Int = 5_000,
    private val maxDepth: Int = 9,
    private val confidenceFloor: Float = 0.62f
) {
    // Retain the identity of a board-visible triple across the two follow-up
    // taps. The board is rescanned after every tap, so its visible count drops
    // from 3 -> 2 -> 1 while the matching tray count rises from 0 -> 1 -> 2.
    private var activeVisibleTriple: String? = null
    private var previousActiveRackCount: Int = 0
    private data class State(
        val remaining: IntArray,
        val rack: IntArray,
        val depth: Int,
        val cleared: Int,
        val risk: Int
    )
    private data class Result(val type: Int, val score: Float, val explored: Int, val solved: Boolean)

    fun findBestMove(
        board: List<GameSolver.Tile>,
        tray: List<String>,
        strategy: NbDragonBacktrackingEngine.Strategy = NbDragonBacktrackingEngine.Strategy.PAIR_FIRST,
        orderTarget: String? = null
    ): GameSolver.Move? {
        if (tray.size > TRAY_CAPACITY) return null
        val visible = board.filter {
            it.available && it.confidence >= confidenceFloor && it.name.isNotBlank() &&
                !it.name.startsWith(UNKNOWN_PREFIX) && it.screenX.isFinite() && it.screenY.isFinite()
        }
        if (visible.isEmpty()) return null

        val names = (visible.map { normalize(it.name) } +
            tray.filterNot { it.startsWith(UNKNOWN_PREFIX) }.map(::normalize))
            .distinct().sorted()
        if (names.isEmpty()) return null
        val ids = names.withIndex().associate { it.value to it.index }
        val remaining = IntArray(names.size)
        val rack = IntArray(names.size)
        visible.forEach { remaining[ids.getValue(normalize(it.name))]++ }
        tray.filterNot { it.startsWith(UNKNOWN_PREFIX) }.forEach { item ->
            ids[normalize(item)]?.let { rack[it]++ }
        }
        val unknown = tray.count { it.startsWith(UNKNOWN_PREFIX) }
        if (rack.sum() + unknown > TRAY_CAPACITY) return null

        // Continue a triple that was originally fully visible on the board.
        // This is essential after its first tap: the next scans see 2 board +
        // 1 tray, then 1 board + 2 tray. Do not switch to another set mid-clear.
        val activeName = activeVisibleTriple
        if (activeName != null) {
            val activeIndex = ids[activeName]
            val activeRack = activeIndex?.let { rack[it] } ?: 0
            val activeBoard = activeIndex?.let { remaining[it] } ?: 0
            if (activeIndex == null || activeBoard + activeRack < 3 ||
                (activeBoard == 0 && activeRack >= 3) ||
                (previousActiveRackCount > 0 && activeRack == 0)) {
                activeVisibleTriple = null
                previousActiveRackCount = 0
            } else if (activeRack > 0 && activeBoard > 0) {
                previousActiveRackCount = activeRack
                val tile = physicalTile(activeName, visible, strategy) ?: return null
                return GameSolver.Move(tile, 3, 110_000f + activeRack * 100f + activeBoard)
            }
        }

        // Finish any immediately completable triple first, including a pair
        // already in the tray plus its remaining exposed board tile.
        // A fully visible board triple always outranks unrelated tray pairs.
        val readyTriples = names.indices.filter {
            remaining[it] > 0 && remaining[it] + rack[it] >= 3
        }
        if (readyTriples.isNotEmpty()) {
            val type = readyTriples.maxWithOrNull(
                compareBy<Int> { remaining[it] }
                    .thenBy { if (names[it] == normalize(orderTarget.orEmpty())) 1 else 0 }
            ) ?: return null
            activeVisibleTriple = names[type]
            previousActiveRackCount = rack[type]
            val tile = physicalTile(names[type], visible, strategy) ?: return null
            return GameSolver.Move(tile, 3, 100_000f + remaining[type])
        }

        // No immediate triple remains. Only now use the deeper tray-aware
        // search to choose a safe setup move; it still rejects moves that would
        // fill the last tray slot and never outranks a currently available triple.
        val target = normalize(orderTarget.orEmpty())
        val roots = orderCandidates(
            names.indices.filter { remaining[it] > 0 }, names, remaining, rack, visible, strategy, target
        )
        if (roots.isEmpty()) return null

        // A nearly full tray only allows a verified immediate triple completion.
        if (tray.size >= TRAY_CAPACITY - 1) {
            val safe = roots.firstOrNull { remaining[it] + rack[it] >= 3 } ?: return null
            return makeMove(names[safe], names, visible, remaining, rack, 10_000f, strategy)
        }

        val workers = Executors.newFixedThreadPool(minOf(MAX_PARALLEL_ROOTS, roots.size))
        val results = try {
            val tasks = roots.map { root ->
                Callable { searchRoot(root, remaining, rack, unknown, names, visible, strategy, target) }
            }
            workers.invokeAll(tasks, PARALLEL_BUDGET_MS, TimeUnit.MILLISECONDS)
                .mapNotNull { future -> try { future.get() } catch (_: Exception) { null } }
        } finally {
            workers.shutdownNow()
        }
        val best = results.maxByOrNull { it.score } ?: return null
        return makeMove(names[best.type], names, visible, remaining, rack, best.score, strategy)
    }

    private fun searchRoot(
        root: Int,
        initialRemaining: IntArray,
        initialRack: IntArray,
        unknown: Int,
        names: List<String>,
        visible: List<GameSolver.Tile>,
        strategy: NbDragonBacktrackingEngine.Strategy,
        target: String
    ): Result {
        val rem = initialRemaining.copyOf()
        val rack = initialRack.copyOf()
        rem[root]--
        rack[root]++
        var cleared = 0
        if (rack[root] == 3) { rack[root] = 0; cleared++ }
        if (rack.sum() + unknown >= TRAY_CAPACITY) {
            return Result(root, -1_000_000f, 0, false)
        }

        val queue = PriorityQueue<State>(compareByDescending<State> {
            evaluate(it, unknown, names, target)
        })
        val start = State(rem, rack, 1, cleared, if (rack[root] == 1) 1 else 0)
        queue.add(start)
        val seen = HashSet<String>()
        var explored = 0
        var bestScore = evaluate(start, unknown, names, target)
        var bestState = start
        while (queue.isNotEmpty() && explored < maxNodesPerRoot) {
            val state = queue.poll()
            explored++
            val key = key(state.remaining, state.rack)
            if (!seen.add(key)) continue
            val score = evaluate(state, unknown, names, target)
            if (score > bestScore) { bestScore = score; bestState = state }
            if (state.remaining.sum() == 0) {
                return Result(root, score + SOLVED_BONUS, explored, true)
            }
            if (state.depth >= maxDepth) continue
            val choices = orderCandidates(
                names.indices.filter { state.remaining[it] > 0 },
                names, state.remaining, state.rack, visible, strategy, target
            )
            for (type in choices) {
                val nextRemaining = state.remaining.copyOf()
                val nextRack = state.rack.copyOf()
                nextRemaining[type]--
                nextRack[type]++
                var nextCleared = state.cleared
                if (nextRack[type] == 3) { nextRack[type] = 0; nextCleared++ }
                if (nextRack.sum() + unknown >= TRAY_CAPACITY) continue
                queue.add(State(
                    nextRemaining, nextRack, state.depth + 1, nextCleared,
                    state.risk + if (nextRack[type] == 1) 1 else 0
                ))
            }
        }

        // NB-Dragon-style depth-first backtracking fallback, sharing the same
        // reversible rack rules and memoized state keys.
        val dfsSeen = HashSet<String>()
        var dfsNodes = 0
        fun dfs(state: State) {
            if (dfsNodes++ >= maxNodesPerRoot || state.depth >= maxDepth) return
            val stateKey = key(state.remaining, state.rack)
            if (!dfsSeen.add(stateKey)) return
            val score = evaluate(state, unknown, names, target)
            if (score > bestScore) { bestScore = score; bestState = state }
            if (state.remaining.sum() == 0) {
                bestState = state
                bestScore = maxOf(bestScore, score + SOLVED_BONUS)
                return
            }
            val choices = orderCandidates(
                names.indices.filter { state.remaining[it] > 0 },
                names, state.remaining, state.rack, visible, strategy, target
            )
            for (type in choices) {
                val nr = state.remaining.copyOf()
                val nk = state.rack.copyOf()
                nr[type]--
                nk[type]++
                var c = state.cleared
                if (nk[type] == 3) { nk[type] = 0; c++ }
                if (nk.sum() + unknown >= TRAY_CAPACITY) continue
                dfs(State(nr, nk, state.depth + 1, c, state.risk + if (nk[type] == 1) 1 else 0))
                if (dfsNodes >= maxNodesPerRoot) break
            }
        }
        dfs(start)
        return Result(root, bestScore, explored + dfsNodes, bestState.remaining.sum() == 0)
    }

    private fun evaluate(s: State, unknown: Int, names: List<String>, target: String): Float {
        val occupied = s.rack.sum() + unknown
        val pairs = s.rack.count { it == 2 }
        val singles = s.rack.count { it == 1 }
        val targetBonus = names.indices.firstOrNull { names[it] == target }?.let { s.rack[it] } ?: 0
        return s.cleared * 1_400f + pairs * 145f - singles * 72f -
            occupied * 14f - s.risk * 8f + s.depth * 0.25f + targetBonus * 3f
    }

    private fun orderCandidates(
        candidates: List<Int>, names: List<String>, remaining: IntArray, rack: IntArray,
        visible: List<GameSolver.Tile>, strategy: NbDragonBacktrackingEngine.Strategy, target: String
    ): List<Int> = candidates.sortedWith { a, b ->
        val pairA = remaining[a] + rack[a] >= 3
        val pairB = remaining[b] + rack[b] >= 3
        if (pairA != pairB) return@sortedWith if (pairA) -1 else 1
        if (strategy == NbDragonBacktrackingEngine.Strategy.PAIR_FIRST) {
            val inRack = rack[b].compareTo(rack[a])
            if (inRack != 0) return@sortedWith inRack
            val count = remaining[b].compareTo(remaining[a])
            if (count != 0) return@sortedWith count
        }
        if (strategy == NbDragonBacktrackingEngine.Strategy.MOST_COMMON) {
            val count = (remaining[b] + rack[b]).compareTo(remaining[a] + rack[a])
            if (count != 0) return@sortedWith count
        }
        val ta = physicalTile(names[a], visible, strategy)
        val tb = physicalTile(names[b], visible, strategy)
        val position = when (strategy) {
            NbDragonBacktrackingEngine.Strategy.LEFT_TO_RIGHT -> (ta?.screenX ?: 0f).compareTo(tb?.screenX ?: 0f)
            NbDragonBacktrackingEngine.Strategy.RIGHT_TO_LEFT -> (tb?.screenX ?: 0f).compareTo(ta?.screenX ?: 0f)
            NbDragonBacktrackingEngine.Strategy.TOP_TO_BOTTOM -> (ta?.screenY ?: 0f).compareTo(tb?.screenY ?: 0f)
            NbDragonBacktrackingEngine.Strategy.BOTTOM_TO_TOP -> (tb?.screenY ?: 0f).compareTo(ta?.screenY ?: 0f)
            else -> 0
        }
        if (position != 0) position else {
            val targetOrder = (names[b] == target).compareTo(names[a] == target)
            if (targetOrder != 0) targetOrder else names[a].compareTo(names[b])
        }
    }

    private fun physicalTile(
        name: String, visible: List<GameSolver.Tile>, strategy: NbDragonBacktrackingEngine.Strategy
    ): GameSolver.Tile? {
        val matches = visible.filter { normalize(it.name) == name }
        return when (strategy) {
            NbDragonBacktrackingEngine.Strategy.LEFT_TO_RIGHT -> matches.minByOrNull { it.screenX }
            NbDragonBacktrackingEngine.Strategy.RIGHT_TO_LEFT -> matches.maxByOrNull { it.screenX }
            NbDragonBacktrackingEngine.Strategy.TOP_TO_BOTTOM -> matches.minByOrNull { it.screenY }
            NbDragonBacktrackingEngine.Strategy.BOTTOM_TO_TOP -> matches.maxByOrNull { it.screenY }
            else -> matches.maxByOrNull { it.confidence }
        }
    }

    private fun makeMove(
        type: String, names: List<String>, visible: List<GameSolver.Tile>, remaining: IntArray, rack: IntArray,
        score: Float, strategy: NbDragonBacktrackingEngine.Strategy
    ): GameSolver.Move? {
        val tile = physicalTile(type, visible, strategy) ?: return null
        val index = names.indexOf(type)
        val count = if (index >= 0) remaining[index] + rack[index] else visible.count { normalize(it.name) == type }
        return GameSolver.Move(tile, count, score)
    }

    private fun key(remaining: IntArray, rack: IntArray) =
        remaining.joinToString(",") + "|" + rack.joinToString(",")

    private fun normalize(value: String) = value.trim().lowercase()

    companion object {
        private const val TRAY_CAPACITY = 7
        private const val UNKNOWN_PREFIX = "__unknown_tray_"
        private const val MAX_PARALLEL_ROOTS = 4
        private const val PARALLEL_BUDGET_MS = 550L
        private const val SOLVED_BONUS = 50_000f
    }
}

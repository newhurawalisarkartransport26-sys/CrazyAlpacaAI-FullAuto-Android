package com.crazyalpaca.ai

/** Fast tactical planner for the seven-slot triple-match rack. */
class GameSolver {
    data class Tile(
        val id: Int, val name: String, val row: Int, val column: Int,
        val confidence: Float, val available: Boolean = true,
        val screenX: Float = Float.NaN, val screenY: Float = Float.NaN
    )
    data class Move(val tile: Tile, val expectedMatches: Int, val score: Float)

    private val selectedTiles = mutableListOf<Tile>()

    fun findBestMove(
        board: List<Tile>,
        tray: List<String> = emptyList(),
        orderTarget: String? = null
    ): Move? {
        val available = board.filter {
            it.available && it.confidence >= MIN_CONFIDENCE &&
                it.name.isNotBlank() && it.screenX.isFinite() && it.screenY.isFinite()
        }
        if (available.isEmpty()) return null

        val boardCounts = available.groupingBy { it.name }.eachCount()
        val trayCounts = tray.groupingBy { it }.eachCount()

        // FIRST PRIORITY: finish any triple that can be cleared with one tap.
        // Do this before considering pairs, objectives, or any new tray tile.
        val immediateTriple = boardCounts.entries
            .filter { (trayCounts[it.key] ?: 0) + it.value >= 3 && it.value > 0 }
            .maxByOrNull { entry ->
                (trayCounts[entry.key] ?: 0) * 100 +
                    entry.value * 10 + objectiveBonus(entry.key, orderTarget)
            }
            ?.key

        if (immediateTriple != null) {
            val tripleTile = available
                .filter { it.name == immediateTriple }
                .maxByOrNull { tile ->
                    tile.confidence * 100f - distanceFromCentre(tile, available) * 0.015f
                } ?: return null
            return Move(
                tripleTile,
                (trayCounts[immediateTriple] ?: 0) + (boardCounts[immediateTriple] ?: 0),
                1000f
            )
        }

        // A full tray is not a reason to skip a valid triple clear. If no
        // immediate triple exists, do not add another tile to a full tray.
        if (tray.size >= TRAY_CAPACITY) return null

        // No triple is currently available. Only now may the planner consider
        // building a pair for a later clear.
        val rackPair = trayCounts.entries
            .filter { it.value == 2 && (boardCounts[it.key] ?: 0) > 0 }
            .maxByOrNull { (boardCounts[it.key] ?: 0) + objectiveBonus(it.key, orderTarget) }
            ?.key

        // A rack singleton is worth taking only when two matching board tiles exist.
        val rackSingle = trayCounts.entries
            .filter { it.value == 1 && (boardCounts[it.key] ?: 0) >= 2 }
            .maxByOrNull { (boardCounts[it.key] ?: 0) + objectiveBonus(it.key, orderTarget) }
            ?.key

        // Clear visible triples before opening any new group in the rack.
        val visibleTriple = boardCounts.entries
            .filter { it.value >= 3 }
            .maxByOrNull { it.value + objectiveBonus(it.key, orderTarget) }
            ?.key

        // Quest target is considered only after immediately-clearing triples.
        val objectiveTriple = orderTarget?.takeIf {
            (boardCounts[it] ?: 0) + (trayCounts[it] ?: 0) >= 3 &&
                (boardCounts[it] ?: 0) > 0
        }

        // Emergency rack policy: once five slots are occupied, only tap
        // a tile that completes a triple immediately. Never add a new pair
        // or singleton and risk filling the last two slots.
        if (tray.size >= SAFE_TRAY_LIMIT) {
            val emergencyType = rackPair ?: rackSingle ?: visibleTriple ?: objectiveTriple
                ?: return null
            val emergencyTile = available
                .filter { it.name == emergencyType }
                .maxByOrNull { it.confidence * 100f - distanceFromCentre(it, available) * 0.015f }
                ?: return null
            return Move(
                emergencyTile,
                (trayCounts[emergencyType] ?: 0) + (boardCounts[emergencyType] ?: 0),
                1000f
            )
        }

        // With enough free space, build deliberate pairs instead of scattering
        // unrelated singles across the tray.
        val objectivePair = orderTarget?.takeIf {
            (boardCounts[it] ?: 0) > 0 &&
                (boardCounts[it] ?: 0) + (trayCounts[it] ?: 0) >= 2
        }
        val boardPair = boardCounts.entries
            .filter { it.value == 2 }
            .maxByOrNull { it.value + objectiveBonus(it.key, orderTarget) }
            ?.key

        val plannedType = rackPair ?: rackSingle ?: visibleTriple ?:
            objectiveTriple ?: objectivePair ?: boardPair ?: run {
                // If every visible type is a singleton, select the type that
                // preserves the most future options; never use random ordering.
                if (tray.size >= 5) return null
                boardCounts.entries
                    .filter { it.value > 0 }
                    .maxByOrNull { entry ->
                        entry.value * 12 +
                            (trayCounts[entry.key] ?: 0) * 8 +
                            objectiveBonus(entry.key, orderTarget)
                    }?.key
            } ?: return null

        val candidates = available.filter { it.name == plannedType }
        val chosen = candidates.maxByOrNull { tile ->
            tile.confidence * 100f - distanceFromCentre(tile, available) * 0.015f
        } ?: return null
        val expected = (trayCounts[plannedType] ?: 0) + (boardCounts[plannedType] ?: 0)
        val clearsNow = (trayCounts[plannedType] ?: 0) + 1 >= 3 ||
            (trayCounts[plannedType] ?: 0) + (boardCounts[plannedType] ?: 0) >= 3
        return Move(chosen, expected, if (clearsNow) 1000f else 100f + expected)
    }

    private fun objectiveBonus(type: String, target: String?): Int =
        if (target != null && type == target) 100 else 0

    private fun distanceFromCentre(tile: Tile, board: List<Tile>): Float {
        val cx = board.map { it.screenX }.average().toFloat()
        val cy = board.map { it.screenY }.average().toFloat()
        return kotlin.math.abs(tile.screenX - cx) + kotlin.math.abs(tile.screenY - cy)
    }

    fun recordSelection(tile: Tile) { selectedTiles.add(tile) }
    fun getSelectedTiles(): List<Tile> = selectedTiles.toList()
    fun reset() { selectedTiles.clear() }

    companion object {
        const val MIN_CONFIDENCE = 0.82f
        private const val TRAY_CAPACITY = 7
        private const val SAFE_TRAY_LIMIT = 5
    }
}

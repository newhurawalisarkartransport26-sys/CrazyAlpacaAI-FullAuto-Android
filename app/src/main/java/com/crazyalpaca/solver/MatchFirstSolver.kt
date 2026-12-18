package com.crazyalpaca.solver

/**
 * Conservative first-build policy: return exactly three tiles only when
 * three or more selectable tiles have the same confirmed visual identity.
 * Unknown identities and covered tiles are never eligible.
 */
data class TileObservation(
    val id: Long,
    val visualKey: String?,
    val selectable: Boolean,
    val confidence: Float
)

data class TripleMove(val visualKey: String, val tileIds: List<Long>)

class MatchFirstSolver(
    private val minimumConfidence: Float = 0.95f
) {
    init { require(minimumConfidence in 0f..1f) }

    fun nextMove(tiles: List<TileObservation>): TripleMove? {
        val eligible = tiles.filter {
            it.selectable &&
            !it.visualKey.isNullOrBlank() &&
            it.confidence.isFinite() &&
            it.confidence >= minimumConfidence
        }
        val group = eligible.groupBy { it.visualKey!! }
            .entries
            .filter { it.value.size >= 3 }
            .sortedWith(
                compareByDescending<Map.Entry<String, List<TileObservation>>> { it.value.size }
                    .thenBy { it.key }
            )
            .firstOrNull() ?: return null

        // Exactly three IDs, never a fourth tile and never a speculative move.
        return TripleMove(group.key, group.value.take(3).map { it.id })
    }
}

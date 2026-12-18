package com.crazyalpaca.solver

data class TileObservation(
    val id: Long,
    val visualKey: String?,
    val selectable: Boolean,
    val confidence: Float
)

data class TripleMove(val visualKey: String, val tileIds: List<Long>)

/** Conservative image-hash solver. It never emits one- or two-tile moves. */
class MatchFirstSolver(
    private val minimumConfidence: Float = 0.95f,
    private val maximumHashDistance: Int = 7
) {
    init {
        require(minimumConfidence in 0f..1f)
        require(maximumHashDistance in 0..64)
    }

    fun nextMove(tiles: List<TileObservation>): TripleMove? {
        val eligible = tiles.filter {
            it.selectable && it.visualKey?.length == 16 &&
                it.visualKey.all { ch -> ch.digitToIntOrNull(16) != null } &&
                it.confidence.isFinite() && it.confidence >= minimumConfidence
        }
        val clusters = ArrayList<MutableList<TileObservation>>()
        for (tile in eligible) {
            val cluster = clusters.firstOrNull { group ->
                TileVision.hammingDistance(group.first().visualKey!!, tile.visualKey!!) <= maximumHashDistance
            }
            if (cluster == null) clusters.add(mutableListOf(tile)) else cluster.add(tile)
        }
        val winning = clusters.filter { it.size >= 3 }
            .sortedWith(compareByDescending<MutableList<TileObservation>> { it.size }
                .thenBy { it.first().visualKey })
            .firstOrNull() ?: return null
        return TripleMove(winning.first().visualKey!!, winning.take(3).map { it.id })
    }
}
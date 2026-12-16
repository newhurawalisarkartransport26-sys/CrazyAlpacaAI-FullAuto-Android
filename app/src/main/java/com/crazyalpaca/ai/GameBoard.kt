package com.crazyalpaca.ai

data class GameTile(
    val id: Int,
    val type: String,
    val x: Float,
    val y: Float,
    val visible: Boolean = true
)

data class GameBoard(
    val tiles: List<GameTile>,
    val screenWidth: Int,
    val screenHeight: Int
) {
    fun visibleTiles(): List<GameTile> {
        return tiles.filter { it.visible }
    }

    fun countByType(): Map<String, Int> {
        return visibleTiles().groupingBy { it.type }.eachCount()
    }

    fun isEmpty(): Boolean {
        return visibleTiles().isEmpty()
    }
}


package com.crazyalpaca.ai

data class GameConfig(

    val boardRows: Int = 8,

    val boardColumns: Int = 7,

    val boardLeft: Float = 0.12963f,

    val boardTop: Float = 0.2375f,

    val boardRight: Float = 0.875f,

    val boardBottom: Float = 0.67083f,

    val minimumConfidence: Float = 0.85f,

    val autoPlayEnabled: Boolean = false,

    val scanIntervalMs: Long = 1000L,

    val trayCapacity: Int = 7

) {

    fun isValid(): Boolean {

        return boardRows > 0 &&
            boardColumns > 0 &&
            boardLeft >= 0f &&
            boardTop >= 0f &&
            boardRight <= 1f &&
            boardBottom <= 1f &&
            boardLeft < boardRight &&
            boardTop < boardBottom &&
            minimumConfidence in 0f..1f &&
            scanIntervalMs >= 100L &&
            trayCapacity > 0
    }
}

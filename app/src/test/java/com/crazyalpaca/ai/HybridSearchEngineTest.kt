package com.crazyalpaca.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HybridSearchEngineTest {
    private fun tile(id: Int, name: String, x: Float = 100f + id * 30f) =
        GameSolver.Tile(
            id = id, name = name, row = id, column = 0,
            confidence = 0.98f, available = true,
            screenX = x, screenY = 250f + id
        )

    @Test
    fun clearsAnExistingTripleBeforeOpeningAnotherItem() {
        val engine = HybridSearchEngine()
        val move = engine.findBestMove(
            listOf(tile(1, "diamond"), tile(2, "pea"), tile(3, "leaf")),
            listOf("diamond", "diamond")
        )
        assertEquals("diamond", move?.tile?.name)
        assertEquals(3, move?.expectedMatches)
    }

    @Test
    fun choosesVisibleTripleBeforeAnUnrelatedPair() {
        val engine = HybridSearchEngine()
        val board = listOf(
            tile(1, "diamond"), tile(2, "diamond"), tile(3, "diamond"),
            tile(4, "pea"), tile(5, "pea")
        )
        val move = engine.findBestMove(board, emptyList())
        assertEquals("diamond", move?.tile?.name)
        assertEquals(3, move?.expectedMatches)
    }

    @Test
    fun refusesUnsafeMoveWhenSixTraySlotsAreOccupied() {
        val engine = HybridSearchEngine()
        val move = engine.findBestMove(
            listOf(tile(1, "diamond"), tile(2, "pea"), tile(3, "leaf")),
            listOf("sock", "carrot", "cake", "cotton", "fork", "glove")
        )
        assertNull(move)
    }

    @Test
    fun usesPairFirstSearchAndReturnsOnlyAVisibleTile() {
        val engine = HybridSearchEngine()
        val board = listOf(tile(1, "cheese"), tile(2, "wool"), tile(3, "milk"))
        val move = engine.findBestMove(board, listOf("cheese"))
        assertEquals("cheese", move?.tile?.name)
        assertTrueVisible(move, board)
    }

    private fun assertTrueVisible(move: GameSolver.Move?, board: List<GameSolver.Tile>) {
        assert(move != null && board.any { it.id == move.tile.id })
    }
}

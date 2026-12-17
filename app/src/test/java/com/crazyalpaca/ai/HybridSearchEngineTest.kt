package com.crazyalpaca.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HybridSearchEngineTest {
    private fun tile(id: Int, name: String, x: Float = 100f + id * 30f, available: Boolean = true) =
        GameSolver.Tile(
            id = id, name = name, row = id, column = 0,
            confidence = 0.98f, available = available,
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

    @Test
    fun visibleBoardTripleBeatsTrayPair() {
        val engine = HybridSearchEngine()
        val board = listOf(
            tile(1, "leaf"), tile(2, "leaf"), tile(3, "leaf"),
            tile(4, "diamond"), tile(5, "carrot")
        )
        val move = engine.findBestMove(board, listOf("diamond", "diamond"))
        assertEquals("leaf", move?.tile?.name)
    }

    @Test
    fun visibleBoardTripleBeatsTrayCompletedTriple() {
        val engine = HybridSearchEngine()
        val board = listOf(
            tile(1, "pea"), tile(2, "pea"), tile(3, "pea"), tile(4, "cake")
        )
        val move = engine.findBestMove(board, listOf("diamond", "diamond", "diamond"))
        assertEquals("pea", move?.tile?.name)
    }

    @Test
    fun coveredTilesDoNotCountTowardVisibleTriple() {
        val engine = HybridSearchEngine()
        val board = listOf(
            tile(1, "leaf"), tile(2, "leaf"), tile(3, "leaf", available = false),
            tile(4, "cake"), tile(5, "cake"), tile(6, "cake")
        )
        val move = engine.findBestMove(board, emptyList())
        assertEquals("cake", move?.tile?.name)
    }
}

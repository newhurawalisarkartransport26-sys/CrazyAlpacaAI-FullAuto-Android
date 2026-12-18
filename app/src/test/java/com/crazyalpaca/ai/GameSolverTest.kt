package com.crazyalpaca.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class GameSolverTest {
    private fun tile(id: Int, name: String, available: Boolean = true, confidence: Float = 0.99f) =
        GameSolver.Tile(id, name, 0, id, confidence, available, 100f + id * 20f, 400f)

    @Test fun choosesOnlyAnAlreadyVisibleTriple() {
        val board = listOf(tile(1, "pea"), tile(2, "pea"), tile(3, "pea"),
            tile(4, "carrot"), tile(5, "leaf"))
        val move = GameSolver().findBestMove(board)
        assertNotNull(move)
        assertEquals("pea", move!!.tile.name)
    }

    @Test fun clearsVisibleBoardTripleBeforeCompletingTrayPair() {
        val board = listOf(
            tile(1, "pea"), tile(2, "pea"), tile(3, "pea"),
            tile(4, "carrot")
        )
        val move = GameSolver().findBestMove(board, listOf("carrot", "carrot"))
        assertNotNull(move)
        assertEquals("pea", move!!.tile.name)
    }

    @Test fun completesTrayPairUsingOneExposedTile() {
        val move = GameSolver().findBestMove(
            listOf(tile(1, "pea"), tile(2, "carrot"), tile(3, "leaf")),
            listOf("pea", "pea")
        )
        assertNotNull(move)
        assertEquals("pea", move!!.tile.name)
    }

    @Test fun completesTraySingleOnlyWhenTwoMatchingTilesAreExposed() {
        val move = GameSolver().findBestMove(
            listOf(tile(1, "pea"), tile(2, "pea"), tile(3, "carrot")),
            listOf("pea")
        )
        assertNotNull(move)
        assertEquals("pea", move!!.tile.name)
    }

    @Test fun refusesToStartPairOrSingleton() {
        val board = listOf(tile(1, "pea"), tile(2, "pea"), tile(3, "carrot"), tile(4, "leaf"))
        assertNull(GameSolver().findBestMove(board))
    }

    @Test fun refusesPairAlreadyInTrayWithoutThirdVisibleTile() {
        val board = listOf(tile(1, "carrot"), tile(2, "leaf"), tile(3, "cake"))
        assertNull(GameSolver().findBestMove(board, listOf("pea", "pea")))
    }

    @Test fun refusesAnyMoveThatWouldOverflowTrayBeforeCompletingTriple() {
        val board = listOf(tile(1, "pea"), tile(2, "pea"), tile(3, "pea"))
        assertNull(GameSolver().findBestMove(board, listOf("a", "b", "c", "d", "e")))
    }

    @Test fun ignoresCoveredAndLowConfidenceTiles() {
        val board = listOf(tile(1, "pea", available = false), tile(2, "pea"),
            tile(3, "pea", confidence = 0.40f), tile(4, "pea"))
        assertNull(GameSolver().findBestMove(board))
    }

    @Test fun unknownTrayItemsOccupySlotsButNeverMatch() {
        val board = listOf(tile(1, "pea"), tile(2, "pea"), tile(3, "pea"))
        assertNull(GameSolver().findBestMove(
            board, listOf("x", "y", "z", "p", "q")
        ))
    }
}

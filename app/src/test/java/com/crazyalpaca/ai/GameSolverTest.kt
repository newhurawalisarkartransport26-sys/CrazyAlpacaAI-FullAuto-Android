package com.crazyalpaca.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class GameSolverTest {
    private fun tile(id: Int, name: String, x: Float = 100f + id * 20f) =
        GameSolver.Tile(id, name, 0, id, 0.99f, true, x, 400f)

    @Test fun completesExistingTrayPairBeforeAnyOtherTile() {
        val board = listOf(tile(1, "cat"), tile(2, "dog"), tile(3, "dog"), tile(4, "bird"))
        val move = GameSolver().findBestMove(board, listOf("cat"))
        assertNotNull(move)
        assertEquals("cat", move!!.tile.name)
        assertEquals(2, move.expectedMatches)
    }

    @Test fun completesTripleAlreadyAvailableAndIgnoresUnrelatedPairs() {
        val board = listOf(tile(1, "cat"), tile(2, "dog"), tile(3, "dog"))
        val move = GameSolver().findBestMove(board, listOf("cat", "cat"))
        assertNotNull(move)
        assertEquals("cat", move!!.tile.name)
    }

    @Test fun choosesAnExistingPairBeforeStartingANewSingleton() {
        val board = listOf(tile(1, "cat"), tile(2, "cat"), tile(3, "dog"), tile(4, "bird"))
        val move = GameSolver().findBestMove(board)
        assertNotNull(move)
        assertEquals("cat", move!!.tile.name)
    }

    @Test fun refusesUnsafeMoveWithSixOccupiedTraySlots() {
        val board = listOf(tile(1, "cat"), tile(2, "dog"), tile(3, "bird"))
        val move = GameSolver().findBestMove(
            board, listOf("a", "b", "c", "d", "e", "f")
        )
        assertNull(move)
    }

    @Test fun unknownTraySlotConsumesCapacityButNeverMatches() {
        val board = listOf(tile(1, "cat"), tile(2, "cat"))
        val move = GameSolver().findBestMove(board, listOf("__unknown_tray_0"))
        assertNotNull(move)
        assertEquals("cat", move!!.tile.name)
        val full = GameSolver().findBestMove(
            board, listOf("x", "y", "z", "p", "q", "r")
        )
        assertNull(full)
    }

    @Test fun diamondCompletesItsExistingTriple() {
        val board = listOf(tile(1, "diamond"), tile(2, "apple"), tile(3, "apple"))
        val move = GameSolver().findBestMove(board, listOf("diamond", "diamond"))
        assertNotNull(move)
        assertEquals("diamond", move!!.tile.name)
    }
}

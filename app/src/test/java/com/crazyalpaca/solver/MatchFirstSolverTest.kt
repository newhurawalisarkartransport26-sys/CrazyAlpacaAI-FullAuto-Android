package com.crazyalpaca.solver

import org.junit.Assert.*
import org.junit.Test

class MatchFirstSolverTest {
    private fun t(id: Long, key: String?, selectable: Boolean = true, confidence: Float = 0.99f) =
        TileObservation(id, key, selectable, confidence)

    @Test fun selectsExactlyThreeFromConfirmedTriple() {
        val move = MatchFirstSolver().nextMove(listOf(t(1,"pea"),t(2,"pea"),t(3,"pea"),t(4,"pea")))
        assertNotNull(move)
        assertEquals("pea", move!!.visualKey)
        assertEquals(listOf(1L,2L,3L), move.tileIds)
    }

    @Test fun refusesPairsAndUnmatchedTiles() {
        assertNull(MatchFirstSolver().nextMove(listOf(t(1,"pea"),t(2,"pea"),t(3,"leaf"))))
    }

    @Test fun ignoresCoveredUnknownAndLowConfidenceTiles() {
        assertNull(MatchFirstSolver().nextMove(listOf(
            t(1,"pea",false), t(2,"pea"), t(3,"pea",true,0.7f), t(4,null)
        )))
    }

    @Test fun doesNotStartPartialMatch() {
        assertNull(MatchFirstSolver().nextMove(listOf(t(1,"pea"),t(2,"carrot"),t(3,"leaf"))))
    }

    @Test fun prioritizesLargestConfirmedGroup() {
        val move = MatchFirstSolver().nextMove(listOf(
            t(1,"pea"),t(2,"pea"),t(3,"pea"),
            t(4,"leaf"),t(5,"leaf"),t(6,"leaf"),t(7,"leaf")
        ))
        assertEquals("leaf", move!!.visualKey)
        assertEquals(3, move.tileIds.size)
    }
}

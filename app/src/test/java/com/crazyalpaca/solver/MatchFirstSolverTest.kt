package com.crazyalpaca.solver

import org.junit.Assert.*
import org.junit.Test

class MatchFirstSolverTest {
    private fun t(id: Long, key: String?, selectable: Boolean = true, confidence: Float = 0.99f) =
        TileObservation(id, key, selectable, confidence)

    @Test fun selectsExactlyThreeFromConfirmedTriple() {
        val move = MatchFirstSolver().nextMove(listOf(t(1,"0000000000000000"),t(2,"0000000000000000"),t(3,"0000000000000000"),t(4,"0000000000000000")))
        assertNotNull(move)
        assertEquals(listOf(1L,2L,3L), move!!.tileIds)
    }

    @Test fun groupsSmallVisualHashDifferences() {
        val move = MatchFirstSolver(maximumHashDistance = 7).nextMove(listOf(
            t(1,"0000000000000000"), t(2,"0000000000000001"), t(3,"0000000000000003")
        ))
        assertNotNull(move)
        assertEquals(3, move!!.tileIds.size)
    }

    @Test fun refusesPairsAndUnmatchedTiles() {
        assertNull(MatchFirstSolver().nextMove(listOf(t(1,"0000000000000000"),t(2,"0000000000000000"),t(3,"ffffffffffffffff"))))
    }

    @Test fun ignoresCoveredUnknownAndLowConfidenceTiles() {
        assertNull(MatchFirstSolver().nextMove(listOf(
            t(1,"0000000000000000",false), t(2,"0000000000000000"),
            t(3,"0000000000000000",true,0.7f), t(4,null)
        )))
    }

    @Test fun doesNotStartPartialMatch() {
        assertNull(MatchFirstSolver().nextMove(listOf(
            t(1,"0000000000000000"),t(2,"ffffffffffffffff"),t(3,"0f0f0f0f0f0f0f0f")
        )))
    }

    @Test fun neverReturnsMoreThanThreeIds() {
        val move = MatchFirstSolver().nextMove((1L..9L).map { t(it,"0000000000000000") })
        assertEquals(3, move!!.tileIds.size)
    }

    @Test fun hammingDistanceWorks() {
        assertEquals(2, TileVision.hammingDistance("0000000000000000","0000000000000003"))
    }
}
package com.crazyalpaca.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HybridSearchEngineTest {
    // Assertions follow the combined board-plus-tray triple completion rule.
    private fun tile(id: Int, name: String, x: Float = 100f + id * 30f, available: Boolean = true) =
        GameSolver.Tile(
            id = id, name = name, row = id, column = 0,
            confidence = 0.98f, available = available, tripleVerified = true,
            screenX = x, screenY = 250f + id
        )

    @Test
    fun completesTrayPairWithOneMatchingBoardTile() {
        val engine = HybridSearchEngine()
        val move = engine.findBestMove(
            listOf(tile(1, "diamond"), tile(2, "pea"), tile(3, "leaf")),
            listOf("diamond", "diamond")
        )
        assertEquals("diamond", move?.tile?.name)
    }

    @Test
    fun refusesClassifierTripleWithoutIndependentVisualProof() {
        val engine = HybridSearchEngine()
        val unverified = listOf(
            tile(1, "diamond").copy(tripleVerified = false),
            tile(2, "diamond").copy(tripleVerified = false),
            tile(3, "diamond").copy(tripleVerified = false)
        )
        assertNull(engine.findBestMove(unverified, emptyList()))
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
    fun refusesEverySetupMoveWhenNoImmediateTripleExists() {
        val engine = HybridSearchEngine()
        val board = listOf(tile(1, "cheese"), tile(2, "wool"), tile(3, "milk"))
        val move = engine.findBestMove(board, listOf("cheese"))
        assertNull(move)
    }


    @Test
    fun completesTrayPairBeforeStartingAnotherBoardTriple() {
        val engine = HybridSearchEngine()
        val board = listOf(
            tile(1, "leaf"), tile(2, "leaf"), tile(3, "leaf"),
            tile(4, "diamond"), tile(5, "carrot")
        )
        val move = engine.findBestMove(board, listOf("diamond", "diamond"))
        assertEquals("diamond", move?.tile?.name)
    }

    @Test
    fun waitsForTrayCompletedTripleToClearBeforeAnotherMove() {
        val engine = HybridSearchEngine()
        val board = listOf(
            tile(1, "pea"), tile(2, "pea"), tile(3, "pea"), tile(4, "cake")
        )
        val move = engine.findBestMove(board, listOf("diamond", "diamond", "diamond"))
        assertNull(move)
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

    @Test
    fun keepsFinishingTheSameVisibleTripleAcrossRescans() {
        val engine = HybridSearchEngine()
        val firstBoard = listOf(
            tile(1, "leaf"), tile(2, "leaf"), tile(3, "leaf"),
            tile(4, "cake")
        )
        val first = engine.findBestMove(firstBoard, listOf("diamond", "diamond"))
        assertEquals("leaf", first?.tile?.name)

        // After the first tap, two leaves remain exposed and one is in the tray.
        // A separate tray pair must not make the solver switch to diamonds.
        val secondBoard = listOf(tile(1, "leaf"), tile(2, "leaf"), tile(4, "cake"))
        val second = engine.findBestMove(
            secondBoard, listOf("leaf", "diamond", "diamond")
        )
        assertEquals("leaf", second?.tile?.name)

        // After the second tap, it must take the final leaf to complete the set.
        val thirdBoard = listOf(tile(1, "leaf"), tile(4, "cake"))
        val third = engine.findBestMove(
            thirdBoard, listOf("leaf", "leaf", "diamond", "diamond")
        )
        assertEquals("leaf", third?.tile?.name)
    }

    @Test
    fun startsANewVisibleTripleAfterPreviousSetCompletes() {
        val engine = HybridSearchEngine()
        val first = listOf(tile(1, "leaf"), tile(2, "leaf"), tile(3, "leaf"))
        assertEquals("leaf", engine.findBestMove(first, emptyList())?.tile?.name)

        // The previous triple has now moved fully into the tray and cleared.
        // A newly exposed set must be treated as a fresh visible triple.
        val next = listOf(tile(4, "cake"), tile(5, "cake"), tile(6, "cake"))
        assertEquals("cake", engine.findBestMove(next, emptyList())?.tile?.name)
    }
}

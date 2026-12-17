package com.crazyalpaca.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NbDragonBacktrackingEngineTest {
    private fun tile(id: Int, name: String, x: Float = 100f + id * 20f) =
        GameSolver.Tile(
            id = id, name = name, row = id, column = 0,
            confidence = 0.98f, available = true,
            screenX = x, screenY = 300f + id
        )

    @Test
    fun findsCompleteTripleSequenceForVisibleSnapshot() {
        val result = NbDragonBacktrackingEngine().plan(
            listOf(
                tile(1, "apple"), tile(2, "apple"), tile(3, "apple"),
                tile(4, "pear"), tile(5, "pear"), tile(6, "pear")
            ),
            emptyList()
        )
        assertTrue(result.solvedSnapshot)
        assertEquals(6, result.plannedPicks)
        assertEquals("apple", result.firstMove?.tile?.name)
    }

    @Test
    fun completesExistingPairWhenOnlyOneTraySlotRemains() {
        val result = NbDragonBacktrackingEngine().plan(
            listOf(tile(1, "apple"), tile(2, "pear")),
            listOf("apple", "apple", "banana", "grape", "melon", "kiwi")
        )
        assertEquals("apple", result.firstMove?.tile?.name)
    }

    @Test
    fun refusesNonClearingMoveWhenTrayHasSixTiles() {
        val result = NbDragonBacktrackingEngine().plan(
            listOf(tile(1, "apple"), tile(2, "pear")),
            listOf("banana", "grape", "melon", "kiwi", "plum", "orange")
        )
        assertNull(result.firstMove)
        assertFalse(result.solvedSnapshot)
    }

    @Test
    fun unknownTrayEntriesOccupySlotsButNeverMatch() {
        val result = NbDragonBacktrackingEngine().plan(
            listOf(tile(1, "apple"), tile(2, "pear"), tile(3, "pear")),
            listOf("__unknown_tray_0", "__unknown_tray_1", "__unknown_tray_2")
        )
        assertEquals("pear", result.firstMove?.tile?.name)
    }

    @Test
    fun rejectsLowConfidenceTiles() {
        val low = tile(1, "apple").copy(confidence = 0.2f)
        val result = NbDragonBacktrackingEngine().plan(listOf(low), emptyList())
        assertNull(result.firstMove)
    }
}

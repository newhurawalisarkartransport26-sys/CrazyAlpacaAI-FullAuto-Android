package com.crazyalpaca.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StrategicSearchEngineTest {
    private fun tile(id: Int, name: String, confidence: Float = 0.98f) =
        GameSolver.Tile(
            id = id, name = name, row = id, column = 0,
            confidence = confidence, available = true,
            screenX = 100f + id * 40f, screenY = 300f
        )

    @Test
    fun completesExistingPairBeforeStartingAnotherType() {
        val engine = StrategicSearchEngine()
        val move = engine.findBestMove(
            listOf(tile(1, "apple"), tile(2, "apple"), tile(3, "pear")),
            listOf("apple")
        )
        assertEquals("apple", move?.tile?.name)
        assertEquals(3, move?.expectedMatches)
    }

    @Test
    fun doesNotInventMoveWhenSixTraySlotsHaveNoImmediateTriple() {
        val engine = StrategicSearchEngine()
        val move = engine.findBestMove(
            listOf(tile(1, "apple"), tile(2, "pear")),
            listOf("banana", "grape", "melon", "lemon", "kiwi", "plum")
        )
        assertNull(move)
    }

    @Test
    fun ignoresLowConfidenceAndUnknownTrayTilesForMatching() {
        val engine = StrategicSearchEngine()
        val move = engine.findBestMove(
            listOf(tile(1, "apple", 0.40f), tile(2, "pear")),
            listOf("__unknown_tray_0", "__unknown_tray_1")
        )
        assertEquals("pear", move?.tile?.name)
    }
}

package com.crazyalpaca.ai

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MoveSafetyPolicyTest {
    @Test fun rejectsUnmatchedSingleton() {
        assertFalse(MoveSafetyPolicy.shouldTap(1, 0))
    }
    @Test fun rejectsUnmatchedPair() {
        assertFalse(MoveSafetyPolicy.shouldTap(2, 2))
    }
    @Test fun acceptsVerifiedTriple() {
        assertTrue(MoveSafetyPolicy.shouldTap(3, 0))
    }
    @Test fun allowsTripleCompletionWhenTrayIsFull() {
        assertTrue(MoveSafetyPolicy.shouldTap(3, 7))
    }
    @Test fun rejectsImpossibleTrayCount() {
        assertFalse(MoveSafetyPolicy.shouldTap(3, 8))
    }
    @Test fun rejectsUnavailableOrLowConfidencePhysicalTile() {
        val lowConfidence = GameSolver.Move(
            GameSolver.Tile(1, "leaf", 0, 0, 0.40f, true, 100f, 200f),
            3,
            10f
        )
        assertFalse(MoveSafetyPolicy.shouldTap(lowConfidence, 0))
    }

    @Test fun rejectsInvalidTapCoordinates() {
        val invalidCoordinates = GameSolver.Move(
            GameSolver.Tile(1, "leaf", 0, 0, 0.98f, true, Float.NaN, 200f),
            3,
            10f
        )
        assertFalse(MoveSafetyPolicy.shouldTap(invalidCoordinates, 0))
    }

    @Test fun acceptsConfidentExposedTileWithValidCoordinates() {
        val valid = GameSolver.Move(
            GameSolver.Tile(1, "leaf", 0, 0, 0.98f, true, 100f, 200f, true),
            3,
            10f
        )
        assertTrue(MoveSafetyPolicy.shouldTap(valid, 7))
    }
}

package com.crazyalpaca.ai

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MoveSafetyPolicyTest {
    private fun move(matches: Int, confidence: Float = 0.98f, available: Boolean = true,
                     x: Float = 100f, y: Float = 200f, verified: Boolean = true) =
        GameSolver.Move(
            GameSolver.Tile(1, "leaf", 0, 0, confidence, available, x, y, verified),
            matches,
            10f
        )

    @Test fun rejectsSingleton() { assertFalse(MoveSafetyPolicy.shouldTap(move(1), 0)) }
    @Test fun rejectsPair() { assertFalse(MoveSafetyPolicy.shouldTap(move(2), 0)) }
    @Test fun rejectsClassifierTripleWithoutImageProof() {
        assertFalse(MoveSafetyPolicy.shouldTap(move(3, verified = false), 0))
    }
    @Test fun acceptsVerifiedTriple() { assertTrue(MoveSafetyPolicy.shouldTap(move(3), 0)) }
    @Test fun rejectsLowConfidenceTile() {
        assertFalse(MoveSafetyPolicy.shouldTap(move(3, confidence = 0.40f), 0))
    }
    @Test fun rejectsUnavailableTile() {
        assertFalse(MoveSafetyPolicy.shouldTap(move(3, available = false), 0))
    }
    @Test fun rejectsInvalidCoordinates() {
        assertFalse(MoveSafetyPolicy.shouldTap(move(3, x = Float.NaN), 0))
    }
    @Test fun rejectsImpossibleTrayCount() {
        assertFalse(MoveSafetyPolicy.shouldTap(move(3), 8))
    }
    @Test fun allowsVerifiedTripleCompletionWhenTrayIsFull() {
        assertTrue(MoveSafetyPolicy.shouldTap(move(3), 7))
    }
}

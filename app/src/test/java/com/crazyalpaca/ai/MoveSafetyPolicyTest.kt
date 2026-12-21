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
}

package com.crazyalpaca.ai

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VisibleFacePolicyTest {
    @Test
    fun acceptsFullTileFaceLikeComponent() {
        assertTrue(VisibleFacePolicy.isPlausible(92, 100, 190, 220))
    }

    @Test
    fun rejectsThinOccludedStrip() {
        assertFalse(VisibleFacePolicy.isPlausible(18, 100, 35, 90))
    }

    @Test
    fun rejectsWideMergedOrBorderComponent() {
        assertFalse(VisibleFacePolicy.isPlausible(180, 90, 180, 200))
    }

    @Test
    fun rejectsSparseIconFragment() {
        assertFalse(VisibleFacePolicy.isPlausible(90, 100, 12, 220))
    }
}

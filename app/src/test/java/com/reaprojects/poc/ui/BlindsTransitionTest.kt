package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BlindsTransitionTest {

    @Test
    fun `the old screen shrinks from the whole stripe to nothing`() {
        assertEquals(1f, BlindsTransition.oldShare(0f), 0.001f)
        assertEquals(0.5f, BlindsTransition.oldShare(0.5f), 0.001f)
        assertEquals(0f, BlindsTransition.oldShare(1f), 0.001f)
    }

    @Test
    fun `progress outside 0 to 1 is clamped`() {
        assertEquals(1f, BlindsTransition.oldShare(-3f), 0.001f)
        assertEquals(0f, BlindsTransition.oldShare(4f), 0.001f)
    }

    @Test
    fun `the transition lasts about half a second like the footage`() {
        assertTrue(BlindsTransition.DURATION_MS in 400L..700L)
    }
}

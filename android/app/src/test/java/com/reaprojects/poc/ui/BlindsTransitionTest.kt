package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BlindsTransitionTest {

    @Test
    fun `rows open from alternating sides and odd rows start half way`() {
        assertEquals(100 until 800, BlindsTransition.keptSpan(0, 16))
        assertEquals(0 until 800, BlindsTransition.keptSpan(1, 16))
        assertEquals(0 until 699, BlindsTransition.keptSpan(2, 16))
        assertEquals(100 until 800, BlindsTransition.keptSpan(1, 144))
    }

    @Test
    fun `the old screen starts whole and is gone at the end`() {
        for (y in 0..3) {
            assertEquals(0 until 800, BlindsTransition.keptSpan(y, 0))
            assertTrue(BlindsTransition.keptSpan(y, 256).isEmpty())
        }
    }

    @Test
    fun `sixteen native ticks`() {
        assertEquals(528L, BlindsTransition.DURATION_MS)
    }
}

package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StartTimelineTest {

    @Test
    fun `picks exactly one of the three speeches`() {
        assertEquals(0, StartTimeline.pickLine(3) { 0 })
        assertEquals(2, StartTimeline.pickLine(3) { 2 })
        val seen = (0 until 200).map { StartTimeline.pickLine() }.toSet()
        assertEquals(setOf(0, 1, 2), seen)
    }

    @Test
    fun `rays stay off until 5_2 s then blink 133 ms on and off`() {
        assertFalse(StartTimeline.raysOn(0))
        assertFalse(StartTimeline.raysOn(5199))
        assertTrue(StartTimeline.raysOn(5200))
        assertTrue(StartTimeline.raysOn(5200 + 132))
        assertFalse(StartTimeline.raysOn(5200 + 133))
        assertFalse(StartTimeline.raysOn(5200 + 265))
        assertTrue(StartTimeline.raysOn(5200 + 266))
    }

    @Test
    fun `the scene ends after the rays have blinked for a couple of seconds`() {
        assertTrue(StartTimeline.TOTAL_MS - StartTimeline.RAYS_FROM_MS in 1500L..3000L)
    }
}

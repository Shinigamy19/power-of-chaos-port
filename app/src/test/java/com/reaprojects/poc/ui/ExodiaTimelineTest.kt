package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExodiaTimelineTest {

    @Test
    fun `the five pieces pop in head first then one every half second`() {
        assertFalse(ExodiaTimeline.popped(0, 0))
        assertTrue(ExodiaTimeline.popped(500, 0))
        assertFalse(ExodiaTimeline.popped(1999, 1))
        assertTrue(ExodiaTimeline.popped(2000, 1))
        assertTrue(ExodiaTimeline.popped(3500, 4))
        assertEquals(setOf(16, 17, 18, 19, 20), ExodiaTimeline.PIECE_IDS.toSet())
        assertEquals(listOf(20, 18, 16, 17, 19), ExodiaTimeline.PIECE_IDS.toList())
    }

    @Test
    fun `cards turn face up then give way to the golden art`() {
        assertEquals(0f, ExodiaTimeline.reveal(4400), 0.001f)
        assertEquals(1f, ExodiaTimeline.reveal(5000), 0.001f)
        assertEquals(1f, ExodiaTimeline.cardsAlpha(5900), 0.001f)
        assertEquals(0f, ExodiaTimeline.cardsAlpha(6500), 0.001f)
        assertEquals(0f, ExodiaTimeline.artAlpha(5900), 0.001f)
        assertEquals(1f, ExodiaTimeline.artAlpha(6750), 0.001f)
    }

    @Test
    fun `the orb swells, the screen goes white and the white closes like a slit`() {
        assertFalse(ExodiaTimeline.armsOpen(8499))
        assertTrue(ExodiaTimeline.armsOpen(8500))
        assertEquals(1f, ExodiaTimeline.ballScale(8000), 0.001f)
        assertEquals(ExodiaTimeline.MAX_BALL_SCALE, ExodiaTimeline.ballScale(ExodiaTimeline.BALL_GROW_TO), 0.001f)
        assertEquals(0f, ExodiaTimeline.whiteAlpha(9000), 0.001f)
        assertEquals(1f, ExodiaTimeline.whiteAlpha(9500), 0.001f)
        assertEquals(1f, ExodiaTimeline.whiteBand(10000), 0.001f)
        assertEquals(0f, ExodiaTimeline.whiteBand(ExodiaTimeline.TOTAL_MS), 0.001f)
    }
}

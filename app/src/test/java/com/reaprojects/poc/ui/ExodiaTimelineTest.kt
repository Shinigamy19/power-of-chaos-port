package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExodiaTimelineTest {

    @Test
    fun `the five pieces pop in head first and each slot holds the right piece`() {
        assertFalse(ExodiaTimeline.popped(0, 0))
        assertTrue(ExodiaTimeline.popped(400, 0))
        assertFalse(ExodiaTimeline.popped(1859, 1))
        assertTrue(ExodiaTimeline.popped(1860, 1))
        assertTrue(ExodiaTimeline.popped(3360, 4))
        assertEquals(listOf(20, 18, 16, 17, 19), ExodiaTimeline.PIECE_IDS.toList())
    }

    @Test
    fun `cards turn face up then give way to the golden art`() {
        assertEquals(0f, ExodiaTimeline.reveal(4400), 0.001f)
        assertEquals(1f, ExodiaTimeline.reveal(4960), 0.001f)
        assertEquals(1f, ExodiaTimeline.cardsAlpha(5400), 0.001f)
        assertEquals(0f, ExodiaTimeline.cardsAlpha(5900), 0.001f)
        assertEquals(0f, ExodiaTimeline.artAlpha(5800), 0.001f)
        assertEquals(1f, ExodiaTimeline.artAlpha(6600), 0.001f)
    }

    @Test
    fun `the orb swells, the screen goes white and the white closes like a slit`() {
        assertFalse(ExodiaTimeline.armsOpen(8359))
        assertTrue(ExodiaTimeline.armsOpen(8360))
        assertEquals(1f, ExodiaTimeline.ballScale(8000), 0.001f)
        assertEquals(ExodiaTimeline.MAX_BALL_SCALE, ExodiaTimeline.ballScale(ExodiaTimeline.BALL_GROW_TO), 0.001f)
        assertEquals(0f, ExodiaTimeline.whiteAlpha(8800), 0.001f)
        assertEquals(1f, ExodiaTimeline.whiteAlpha(9000), 0.001f)
        assertEquals(1f, ExodiaTimeline.whiteBand(9400), 0.001f)
        assertEquals(0f, ExodiaTimeline.whiteBand(ExodiaTimeline.TOTAL_MS), 0.001f)
    }

    @Test
    fun `each exodia clip starts on its phase frame from the original`() {
        // Thresholds read from Yugi_Pc.exe: 0, 316, 508, 572, 836 (x10 ms).
        assertEquals(listOf('a'), ExodiaTimeline.cuesBetween(-1, 0))
        assertEquals(emptyList<Char>(), ExodiaTimeline.cuesBetween(0, 3159))
        assertEquals(listOf('b'), ExodiaTimeline.cuesBetween(3159, 3160))
        assertEquals(listOf('c', 'd'), ExodiaTimeline.cuesBetween(5000, 5800))
        assertEquals(listOf('e'), ExodiaTimeline.cuesBetween(8000, 9000))
        assertEquals(listOf('a', 'b', 'c', 'd', 'e'), ExodiaTimeline.cuesBetween(-1, ExodiaTimeline.TOTAL_MS))
    }
}

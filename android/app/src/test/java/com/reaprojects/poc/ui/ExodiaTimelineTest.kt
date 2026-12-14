package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Exodia scene as the reference draws it: counter +4 per 33 ms tick, 267 ticks. */
class ExodiaTimelineTest {

    @Test
    fun `the counter climbs 4 per tick and the scene lasts 267 ticks`() {
        assertEquals(0, ExodiaTimeline.counter(32))
        assertEquals(4, ExodiaTimeline.counter(33))
        assertEquals(1060, ExodiaTimeline.counter(265 * 33L))
        assertEquals(267 * 33L, ExodiaTimeline.TOTAL_MS)
    }

    @Test
    fun `the five cards sit on a pentagon of radius 200 around the centre, head on top`() {
        val (x0, y0) = ExodiaTimeline.cardCentre(0)
        assertEquals(400f, x0, 1f)
        assertEquals(100f, y0, 1f)
        for (n in 0 until 5) {
            val (x, y) = ExodiaTimeline.cardCentre(n)
            val d = kotlin.math.hypot(x - 400f, y - 300f)
            assertEquals(200f, d, 1.5f)
        }
        assertEquals(listOf(20, 18, 16, 17, 19), ExodiaTimeline.PIECE_IDS.toList())
    }

    @Test
    fun `the glows pop in 64 counter units apart`() {
        assertEquals(0, ExodiaTimeline.glowAlpha(0, 0))
        assertEquals(255, ExodiaTimeline.glowAlpha(16, 0))
        assertEquals(0, ExodiaTimeline.glowAlpha(64, 4))
        assertEquals(255, ExodiaTimeline.glowAlpha(320, 4))
    }

    @Test
    fun `the cards grow and fade from 508 and are gone at 572`() {
        assertEquals(1f, ExodiaTimeline.cardAlpha(500), 0.001f)
        assertEquals(1f, ExodiaTimeline.cardFactor(508), 0.001f)
        assertTrue(ExodiaTimeline.cardFactor(540) > 1f)
        assertEquals(0f, ExodiaTimeline.cardAlpha(572), 0.01f)
    }

    @Test
    fun `the orb blinks small until 836 then swells and the pose changes`() {
        assertEquals(1, ExodiaTimeline.stage(835))
        assertEquals(3, ExodiaTimeline.stage(836))
        assertFalse(ExodiaTimeline.showPose2(644))
        assertTrue(ExodiaTimeline.showPose2(652))
        assertEquals(0.875f, ExodiaTimeline.ball(644).scale, 0.001f)
        assertEquals(1f, ExodiaTimeline.ball(652).scale, 0.001f)
        assertEquals(1f, ExodiaTimeline.ball(836).scale, 0.001f)
        assertEquals(0, ExodiaTimeline.holeRadius(836))
        assertEquals(15, ExodiaTimeline.holeRadius(840))
    }

    @Test
    fun `the picture closes toward the centre between 1028 and 1060`() {
        assertEquals(300, ExodiaTimeline.wipeHalf(1024))
        assertEquals(300, ExodiaTimeline.wipeHalf(1028))
        assertTrue(ExodiaTimeline.wipeHalf(1048) in 1..299)
        assertEquals(0, ExodiaTimeline.wipeHalf(1060))
    }

    @Test
    fun `the clips start on their ticks, with exodia_a once per piece`() {
        assertEquals(listOf('1'), ExodiaTimeline.cuesBetween(-1, 0))
        assertEquals(listOf('2'), ExodiaTimeline.cuesBetween(0, 16 * 33L))
        assertEquals(listOf('b'), ExodiaTimeline.cuesBetween(78 * 33L, 79 * 33L))
        assertEquals(listOf('c', 'd'), ExodiaTimeline.cuesBetween(126 * 33L, 143 * 33L))
        assertEquals(listOf('e'), ExodiaTimeline.cuesBetween(208 * 33L, 209 * 33L))
        assertEquals(9, ExodiaTimeline.cuesBetween(-1, ExodiaTimeline.TOTAL_MS).size)
    }
}

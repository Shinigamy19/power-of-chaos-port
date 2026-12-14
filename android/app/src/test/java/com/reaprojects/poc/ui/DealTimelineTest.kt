package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class DealTimelineTest {

    @Test
    fun `one card lands every 400 ms and the hand never exceeds its size`() {
        assertEquals(0, DealTimeline.landed(0, 5))
        assertEquals(1, DealTimeline.landed(400, 5))
        assertEquals(3, DealTimeline.landed(1250, 5))
        assertEquals(5, DealTimeline.landed(9000, 5))
    }

    @Test
    fun `the card in the air has a 0 to 1 progress and none flies once all landed`() {
        assertEquals(0f, DealTimeline.flight(0, 5), 0.001f)
        assertEquals(0.5f, DealTimeline.flight(200, 5), 0.001f)
        assertEquals(0.25f, DealTimeline.flight(500, 5), 0.001f)
        assertEquals(-1f, DealTimeline.flight(2000, 5), 0.001f)
        assertEquals(-1f, DealTimeline.flight(-5, 5), 0.001f)
    }

    @Test
    fun `the player's hand starts when the rival's ends`() {
        assertEquals(0L, DealTimeline.ownClock(2000, 5))
        assertEquals(-400L, DealTimeline.ownClock(1600, 5))
        assertEquals(10 * DealTimeline.CARD_MS, DealTimeline.totalMs(5, 5))
    }
}

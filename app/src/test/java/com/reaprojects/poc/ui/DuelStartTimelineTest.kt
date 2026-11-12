package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DuelStartTimelineTest {

    @Test
    fun `board is bright, darkens, holds, then brightens again`() {
        assertEquals(0f, DuelStartTimeline.dim(0), 0.001f)
        assertEquals(DuelStartTimeline.MAX_DIM, DuelStartTimeline.dim(1500), 0.001f)
        assertTrue(DuelStartTimeline.dim(2500) in 0.001f..DuelStartTimeline.MAX_DIM)
        assertEquals(0f, DuelStartTimeline.dim(DuelStartTimeline.TOTAL_MS), 0.001f)
    }

    @Test
    fun `lettering zooms in from 1_4x to 1x and fades out`() {
        assertEquals(0f, DuelStartTimeline.textAlpha(900), 0.001f)
        assertEquals(DuelStartTimeline.START_SCALE, DuelStartTimeline.textScale(950), 0.001f)
        assertEquals(1f, DuelStartTimeline.textScale(1200), 0.001f)
        assertEquals(1f, DuelStartTimeline.textAlpha(1500), 0.001f)
        assertEquals(0f, DuelStartTimeline.textAlpha(2400), 0.001f)
    }
}

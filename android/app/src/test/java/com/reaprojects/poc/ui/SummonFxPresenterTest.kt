package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The normal summon decoded from `0x438c40` (update) and `0x4392d0` (draw). */
class SummonFxPresenterTest {

    private var now = 1_000L
    private val fx = SummonFxPresenter(clock = { now })

    private fun advance(ticks: Int) {
        now += SummonFxPresenter.FRAME_MS * ticks
    }

    @Test
    fun `the card zooms for the first nine ticks on either side`() {
        fx.onSummon(player = SummonFxPresenter.PLAYER, zone = 2)
        val first = fx.tick()!!
        assertTrue(first.cardPhase)
        assertEquals(0.25f, first.scale, 0.001f)
        advance(8)
        val last = fx.tick()!!
        assertTrue(last.cardPhase)
        assertEquals(0.5f, last.scale, 0.001f)
        assertEquals(2, last.zone)
    }

    @Test
    fun `the rainbow scrolls after the card and fades out with the counter`() {
        fx.onSummon(player = SummonFxPresenter.RIVAL, zone = 0)
        advance(20)
        val mid = fx.tick()!!
        assertTrue(!mid.cardPhase)
        assertEquals(160, mid.counter)
        assertEquals(192, mid.alpha) // cos(0) * 3 >> 10
        assertEquals(6, mid.scrollY(94))
        advance(12)
        assertEquals(73, fx.tick()!!.alpha)
    }

    @Test
    fun `the effect lives 33 ticks`() {
        fx.onSummon(player = SummonFxPresenter.RIVAL, zone = 3)
        assertEquals(SummonFxPresenter.FRAME_MS, fx.dueInMs())
        advance(SummonFxPresenter.TOTAL_FRAMES)
        assertNull(fx.dueInMs())
        assertNull(fx.tick())
    }
}

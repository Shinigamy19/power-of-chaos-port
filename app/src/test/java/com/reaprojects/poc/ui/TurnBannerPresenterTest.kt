package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * T34 (S13.3): turn-change banner color cycle + blue flash transition.
 *
 * The palette and timings are measured from the original capture series
 * `k093..k101` (banner glyph body rolls cyan -> red -> yellow -> cyan,
 * one step per frame at 30fps) and `s084` (solid blue transition band).
 * The clock is injected; assertions read the presenter's own timeline
 * constants so the test pins the ORDER and CONTENT, not magic numbers.
 */
class TurnBannerPresenterTest {

    private var now = 1_000L
    private val tb = TurnBannerPresenter(clock = { now })

    private fun advance(ms: Long) { now += ms }

    @Test
    fun `banner starts on turn change and rolls the palette in order`() {
        tb.onTurnChanged()
        advance(1)
        val first = tb.bannerTick()!!
        assertEquals(0, first.colorIndex)
        assertEquals(TurnBannerPresenter.PALETTE[0], first.color)

        advance(TurnBannerPresenter.CYCLE_STEP_MS)
        val second = tb.bannerTick()!!
        assertEquals(1, second.colorIndex)
        assertEquals(TurnBannerPresenter.PALETTE[1], second.color)

        advance(TurnBannerPresenter.CYCLE_STEP_MS)
        val third = tb.bannerTick()!!
        assertEquals(2, third.colorIndex)

        advance(TurnBannerPresenter.CYCLE_STEP_MS)
        val fourth = tb.bannerTick()!!
        assertEquals(0, fourth.colorIndex)  // wraps back to cyan
    }

    @Test
    fun `banner interpolates between palette steps each frame`() {
        tb.onTurnChanged()
        advance((TurnBannerPresenter.CYCLE_STEP_MS * (TurnBannerPresenter.HOLD_FRACTION + (1f - TurnBannerPresenter.HOLD_FRACTION) / 2f)).toLong())
        val mid = tb.bannerTick()!!
        // halfway from cyan toward red: red channel climbed, blue fell
        val r = (mid.color shr 16) and 0xFF
        val b = mid.color and 0xFF
        assertTrue("red rose toward step 1: $r", r > 4 && r < 252)
        assertTrue("blue fell toward step 1: $b", b < 253 && b > 66)
    }

    @Test
    fun `banner expires after its dwell`() {
        tb.onTurnChanged()
        advance(TurnBannerPresenter.BANNER_MS + 1)
        assertNull(tb.bannerTick())
        assertNull(tb.dueInMs())
    }

    @Test
    fun `banner progress grows monotonically`() {
        tb.onTurnChanged()
        advance(1)
        val p0 = tb.bannerTick()!!.progress
        advance(TurnBannerPresenter.CYCLE_STEP_MS)
        val p1 = tb.bannerTick()!!.progress
        assertTrue(p1 > p0)
        assertTrue(p1 in 0f..1f)
    }

    @Test
    fun `flash sweeps the measured blue for its window then ends`() {
        tb.flash()
        advance(1)
        val f = tb.flashTick()!!
        assertEquals(TurnBannerPresenter.FLASH_BLUE, f.color)
        assertTrue(f.progress in 0f..1f)

        advance(TurnBannerPresenter.FLASH_MS / 2)
        val mid = tb.flashTick()!!
        assertTrue(mid.progress > f.progress)

        advance(TurnBannerPresenter.FLASH_MS + 1)
        assertNull(tb.flashTick())
    }

    @Test
    fun `banner and flash run independently`() {
        tb.onTurnChanged()
        tb.flash()
        advance(TurnBannerPresenter.FLASH_MS + 1)
        assertNull("flash ended", tb.flashTick())
        assertNotNull("banner still dwelling", tb.bannerTick())
        advance(TurnBannerPresenter.BANNER_MS)
        assertNull("banner now ended", tb.bannerTick())
    }

    @Test
    fun `cancel drops both to idle`() {
        tb.onTurnChanged()
        tb.flash()
        tb.cancel()
        assertNull(tb.bannerTick())
        assertNull(tb.flashTick())
        assertNull(tb.dueInMs())
    }

    @Test
    fun `dueInMs tracks the next cycle step while dwelling`() {
        tb.onTurnChanged()
        advance(1)
        val due = tb.dueInMs()
        assertNotNull(due)
        assertTrue("due within a cycle step", due!! > 0 && due <= TurnBannerPresenter.CYCLE_STEP_MS)
        advance(TurnBannerPresenter.BANNER_MS * 2)
        assertNull("expired without a tick", tb.bannerTick())
    }
}

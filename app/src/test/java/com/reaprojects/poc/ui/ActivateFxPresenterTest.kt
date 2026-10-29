package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * S15.3/T47: the activation rays, decoded from `Yugi_Pc.exe` (L105), not
 * guessed: 24 ticks from counter -0x80 to 0x100 stepping 0x10, and the
 * scale/alpha sampled from the 512-entry cosine table.
 */
class ActivateFxPresenterTest {

    private var now = 0L
    private fun presenter() = ActivateFxPresenter { now }

    private fun tick(index: Int) {
        now = index * ActivateFxPresenter.TICK_MS
    }

    @Test
    fun `the effect is invisible before it is armed`() {
        assertNull(presenter().frame())
    }

    @Test
    fun `the negative ticks draw nothing, like the real negative blits`() {
        val fx = presenter()
        fx.onActivated()
        // Ticks 0..7 use counters -128..-16, whose cosine is negative.
        for (i in 0..7) {
            tick(i)
            val frame = fx.frame()!!
            assertEquals(0f, frame.scale, 0.0001f)
            assertEquals(0f, frame.alpha, 0.0001f)
        }
        assertTrue(fx.active)
    }

    @Test
    fun `the scale peaks at the middle of the cosine window`() {
        val fx = presenter()
        fx.onActivated()
        // Counter 128 -> index 0 -> cos 0 = 1.0 (tick 16).
        tick(16)
        val peak = fx.frame()!!
        assertEquals(1f, peak.scale, 0.0001f)
        assertEquals(1f, peak.alpha, 0.0001f)

        // Counter 0 (tick 8) is the rising zero crossing; the counter only
        // reaches 240 on the last rendered tick (24 would be the die tick),
        // so the tail is small but never exactly zero.
        tick(8)
        assertEquals(0f, fx.frame()!!.scale, 0.0001f)
        tick(ActivateFxPresenter.TICKS - 1)
        assertTrue(fx.frame()!!.scale < 0.2f)
    }

    @Test
    fun `the envelope grows then shrinks symmetrically`() {
        val fx = presenter()
        fx.onActivated()
        tick(12)
        val before = fx.frame()!!.scale
        tick(16)
        val middle = fx.frame()!!.scale
        tick(20)
        val after = fx.frame()!!.scale
        assertTrue("must grow to the middle", before < middle)
        assertTrue("must shrink after the middle", after < middle)
        assertEquals(before, after, 0.02f)
    }

    @Test
    fun `the timeline lasts the measured 24 ticks and then stops`() {
        val fx = presenter()
        fx.onActivated()
        tick(ActivateFxPresenter.TICKS - 1)
        assertTrue(fx.frame() != null)
        tick(ActivateFxPresenter.TICKS)
        assertNull(fx.frame())
        assertFalse(fx.active)
    }

    @Test
    fun `a monster effect selects the yellow layers`() {
        val fx = presenter()
        fx.onActivated(monsterEffect = true)
        tick(16)
        assertTrue(fx.frame()!!.monsterEffect)
    }

    @Test
    fun `dueInMs walks the ticks and ends idle`() {
        val fx = presenter()
        assertNull(fx.dueInMs())
        fx.onActivated()
        now = 10
        assertEquals(ActivateFxPresenter.TICK_MS - 10, fx.dueInMs())
        now = ActivateFxPresenter.TICKS * ActivateFxPresenter.TICK_MS
        assertNull(fx.dueInMs())
    }

    @Test
    fun `cancel stops the effect`() {
        val fx = presenter()
        fx.onActivated()
        fx.cancel()
        assertFalse(fx.active)
        assertNull(fx.frame())
    }
}

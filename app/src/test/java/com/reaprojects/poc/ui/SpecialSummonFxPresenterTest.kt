package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * S15.5/T78: the special summon swirl, decoded from `Yugi_Pc.exe` (L105):
 * counter += 8 per tick, the four-frame set cycling with
 * `(counter >> 4) & 3` while `counter < 0xc0`, and the cosine alpha.
 */
class SpecialSummonFxPresenterTest {

    private var now = 0L
    private fun presenter() = SpecialSummonFxPresenter { now }

    private fun tick(index: Int) {
        now = index * SpecialSummonFxPresenter.TICK_MS
    }

    @Test
    fun `nothing is drawn before a special summon`() {
        assertNull(presenter().frame())
    }

    @Test
    fun `the four frames cycle while the counter advances`() {
        val fx = presenter()
        fx.onSummoned(0, 2, defense = false)
        val seen = mutableSetOf<Int>()
        for (i in 0 until 23) {
            tick(i)
            val frame = fx.frame() ?: break
            seen += frame.frame
        }
        assertEquals(setOf(0, 1, 2, 3), seen)
    }

    @Test
    fun `the alpha follows the cosine window`() {
        val fx = presenter()
        fx.onSummoned(0, 1, defense = false)
        // counter 0x60 = the cosine maximum (tick 11 gives 96).
        tick(11)
        assertEquals(1f, fx.frame()!!.alpha, 0.02f)
        // The first tick samples index (8-0x60)&511 = 424 -> cos ~ 0.47.
        tick(0)
        assertEquals(0.47f, fx.frame()!!.alpha, 0.01f)
    }

    @Test
    fun `the timeline stops at the decoded 0xc0 boundary`() {
        val fx = presenter()
        fx.onSummoned(0, 0, defense = true)
        // 24 ticks of 8 = 192 = 0xc0.
        tick(22)
        assertTrue(fx.frame() != null)
        tick(23)
        assertNull(fx.frame())
        assertFalse(fx.active)
    }

    @Test
    fun `the battle position selects the d set`() {
        val fx = presenter()
        fx.onSummoned(1, 3, defense = true)
        tick(11)
        assertTrue(fx.frame()!!.defense)
        assertEquals(1, fx.frame()!!.side)
        assertEquals(3, fx.frame()!!.zone)
    }

    @Test
    fun `an invalid zone is ignored`() {
        val fx = presenter()
        fx.onSummoned(0, -1, defense = false)
        assertFalse(fx.active)
        assertNull(fx.frame())
    }

    @Test
    fun `dueInMs walks the ticks and ends idle`() {
        val fx = presenter()
        assertNull(fx.dueInMs())
        fx.onSummoned(0, 0, defense = false)
        now = 10
        assertEquals(SpecialSummonFxPresenter.TICK_MS - 10, fx.dueInMs())
        now = 24 * SpecialSummonFxPresenter.TICK_MS
        assertNull(fx.dueInMs())
    }
}

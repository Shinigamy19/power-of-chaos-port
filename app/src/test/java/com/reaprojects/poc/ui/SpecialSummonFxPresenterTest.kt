package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** The special summon as the reference draws it: 41 ticks, counter +8 per tick. */
class SpecialSummonFxPresenterTest {

    private var now = 0L
    private fun presenter() = SpecialSummonFxPresenter({ now }, Random(7))

    private fun tick(index: Int) {
        now = index * SpecialSummonFxPresenter.TICK_MS
    }

    @Test
    fun `nothing is drawn before a special summon`() {
        assertNull(presenter().frame())
    }

    @Test
    fun `the four frames cycle while the counter is under 192`() {
        val fx = presenter()
        fx.onSummoned(0, 2, defense = false)
        val seen = mutableSetOf<Int>()
        for (i in 0 until 24) {
            tick(i)
            seen += fx.frame()!!.frame
        }
        assertEquals(setOf(0, 1, 2, 3), seen)
        tick(24)
        assertEquals(-1, fx.frame()!!.frame)
    }

    @Test
    fun `the alpha follows the cosine window and peaks at counter 96`() {
        val fx = presenter()
        fx.onSummoned(0, 1, defense = false)
        tick(12)
        assertEquals(1f, fx.frame()!!.alpha, 0.01f)
        tick(0)
        assertEquals(0.38f, fx.frame()!!.alpha, 0.02f)
    }

    @Test
    fun `the card rows shift between counters 64 and 320 and the card is whole at 320`() {
        val fx = presenter()
        fx.onSummoned(1, 0, defense = true, cardId = 5)
        tick(7)
        assertNull("counter 56 is before the distortion", fx.frame()!!.jitter)
        tick(8)
        val rows = fx.frame()!!.jitter!!
        assertEquals(SpecialSummonFxPresenter.ROWS_DEFENSE, rows.size)
        tick(40)
        val last = fx.frame()!!
        assertTrue(last.cardWhole)
        assertNull(last.jitter)
        assertEquals(5, last.cardId)
    }

    @Test
    fun `the effect lives 41 ticks`() {
        val fx = presenter()
        fx.onSummoned(0, 0, defense = false)
        tick(40)
        assertNotNull(fx.frame())
        tick(41)
        assertNull(fx.frame())
        assertFalse(fx.active)
    }
}

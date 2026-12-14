package com.reaprojects.poc.ui

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Set effect as the reference draws it: 22 ticks, counter +12 per tick. */
class SetFxPresenterTest {

    private var now = 0L
    private fun presenter() = SetFxPresenter({ now }, Random(1234))

    private fun tick(index: Int) {
        now = index * SetFxPresenter.TICK_MS
    }

    @Test
    fun `nothing is drawn before a set`() {
        assertNull(presenter().frame())
    }

    @Test
    fun `the flash keeps its natural size until counter 128 and then grows`() {
        val fx = presenter()
        fx.onSet(side = 0, zone = 2, monster = true)
        tick(10) // counter 120
        assertEquals(1f, fx.frame()!!.flashScale, 0.001f)
        tick(15) // counter 180
        assertEquals(180 / 128f, fx.frame()!!.flashScale, 0.001f)
    }

    @Test
    fun `alpha peaks near counter 128 and the card copy is half as bright`() {
        val fx = presenter()
        fx.onSet(side = 0, zone = 0, monster = true)
        tick(11) // counter 132
        val peak = fx.frame()!!
        assertEquals(176 / 255f, peak.flashAlpha, 0.02f)
        assertEquals(0.5f, peak.cardAlpha, 0.02f)
    }

    @Test
    fun `the timeline lasts 22 ticks and then stops`() {
        val fx = presenter()
        fx.onSet(side = 1, zone = 3, monster = false)
        tick(21)
        assertTrue(fx.frame() != null)
        tick(22)
        assertNull(fx.frame())
        assertFalse(fx.active)
    }

    @Test
    fun `stars start 16 counter units apart and rise`() {
        val fx = presenter()
        fx.onSet(side = 0, zone = 1, monster = true)
        tick(0)
        assertEquals(1, fx.frame()!!.stars.size)
        tick(5) // counter 60 -> stars 0..3 started
        assertEquals(4, fx.frame()!!.stars.size)
        tick(21) // counter 252 -> all eight
        val late = fx.frame()!!.stars
        assertEquals(8, late.size)
        // Each star has its own ring radius, 16..47 px, before rising.
        assertTrue(late.all { kotlin.math.abs(it.x) <= 47f })
    }
}

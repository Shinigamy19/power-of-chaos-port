package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The large activation as the reference draws it: 33 ticks, counter -128 + 16 per tick. */
class ActivateFxPresenterTest {

    private var now = 0L
    private fun presenter() = ActivateFxPresenter { now }

    private fun tick(index: Int) {
        now = index * ActivateFxPresenter.TICK_MS
    }

    @Test
    fun `nothing is drawn before an activation`() {
        assertNull(presenter().frame())
    }

    @Test
    fun `the card zooms in first and the rays start at counter 0`() {
        val fx = presenter()
        fx.onActivated(cardId = 9)
        tick(4) // counter -64
        val zoom = fx.frame()!!
        assertTrue(zoom.cardScale > 0f && zoom.cardScale < 0.5f)
        assertFalse(zoom.rays)
        tick(8) // counter 0
        val start = fx.frame()!!
        assertEquals(0.5f, start.cardScale, 0.001f)
        assertEquals(1f, start.cardAlpha, 0.001f)
        assertTrue(start.rays)
    }

    @Test
    fun `the rays peak at counter 128 and the card fades after 256`() {
        val fx = presenter()
        fx.onActivated(cardId = 9)
        tick(16) // counter 128
        val peak = fx.frame()!!
        assertEquals(1f, peak.rayScale, 0.001f)
        assertEquals(1f, peak.rayAlpha, 0.001f)
        tick(30) // counter 352
        val fade = fx.frame()!!
        assertFalse(fade.rays)
        assertTrue(fade.cardAlpha < 1f)
    }

    @Test
    fun `the timeline lasts 33 ticks`() {
        val fx = presenter()
        fx.onActivated()
        tick(32)
        assertNotNull(fx.frame())
        tick(33)
        assertNull(fx.frame())
        assertFalse(fx.active)
    }
}

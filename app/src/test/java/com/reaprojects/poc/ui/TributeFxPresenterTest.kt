package com.reaprojects.poc.ui

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** sacrifice.txt / FUN_004650d0: one Set-style flash per offered tribute zone. */
class TributeFxPresenterTest {

    private var now = 0L
    private fun presenter() = TributeFxPresenter({ now }, Random(1234))

    @Test
    fun `nothing is drawn before a tribute`() {
        assertNull(presenter().frame())
    }

    @Test
    fun `one frame per offered zone sharing the cosine envelope`() {
        val fx = presenter()
        fx.onTribute(side = 0, offered = listOf(1, 3))
        now = 10 * SetFxPresenter.TICK_MS  // counter 132, near the peak
        val frame = fx.frame()!!
        assertEquals(listOf(1, 3), frame.zones)
        assertEquals(2, frame.frames.size)
        assertEquals(1, frame.frames[0].zone)
        assertEquals(3, frame.frames[1].zone)
        assertTrue(frame.frames[0].flashSize > 150f)
        assertEquals(frame.frames[0].flashAlpha, frame.frames[1].flashAlpha, 0.001f)
    }

    @Test
    fun `invalid zones are dropped and cancel stops the effect`() {
        val fx = presenter()
        fx.onTribute(side = 0, offered = listOf(0, 7, -1, 0))
        assertEquals(listOf(0), fx.frame()!!.zones)
        fx.cancel()
        assertNull(fx.frame())
    }
}

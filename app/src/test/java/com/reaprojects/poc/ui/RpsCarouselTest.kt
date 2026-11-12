package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RpsCarouselTest {

    private fun run(c: RpsCarousel, seconds: Float) {
        var t = 0f
        while (t < seconds) {
            c.step(1f / 60f)
            t += 1f / 60f
        }
    }

    @Test
    fun `starts at a standstill and eases up to the measured 60 px per second`() {
        val c = RpsCarousel()
        assertEquals(0f, c.speed, 0.001f)
        run(c, 0.2f)
        assertTrue(c.speed in 5f..30f)
        run(c, 2f)
        assertEquals(RpsCarousel.CRUISE, c.speed, 0.001f)
    }

    @Test
    fun `hold slows the row and release speeds it back up`() {
        val c = RpsCarousel()
        run(c, 2f)
        c.hold(true)
        run(c, 2f)
        assertEquals(RpsCarousel.HELD, c.speed, 0.001f)
        c.hold(false)
        run(c, 2f)
        assertEquals(RpsCarousel.CRUISE, c.speed, 0.001f)
    }

    @Test
    fun `a pick stops the row for good until it resumes`() {
        val c = RpsCarousel()
        run(c, 2f)
        c.stop()
        run(c, 2f)
        assertEquals(0f, c.speed, 0.001f)
        c.hold(false)
        run(c, 2f)
        assertEquals(0f, c.speed, 0.001f)
        c.resume()
        run(c, 2f)
        assertEquals(RpsCarousel.CRUISE, c.speed, 0.001f)
    }

    @Test
    fun `the art repeats paper rock scissors and moves one slot per 200 px`() {
        val c = RpsCarousel()
        val first = (0..3).map(c::handAt)
        assertEquals(
            listOf(RpsPresenter.Hand.PAPER, RpsPresenter.Hand.ROCK, RpsPresenter.Hand.SCISSORS, RpsPresenter.Hand.PAPER),
            first,
        )
        run(c, 4f)
        assertTrue(c.position > 200f)
        assertEquals(1, c.base())
        assertEquals(RpsPresenter.Hand.ROCK, c.handAt(0))
        assertTrue(c.shift() in 0f..200f)
    }
}

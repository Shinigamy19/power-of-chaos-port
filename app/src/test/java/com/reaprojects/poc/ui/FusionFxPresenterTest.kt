package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The fusion as the reference draws it: 160 ticks of counter +4, around (400, 300). */
class FusionFxPresenterTest {

    private val rect = FrameRect(0f, 0f, 50f, 72f)
    private val cards = listOf(10 to rect, 20 to rect)

    private fun started(): FusionFxPresenter =
        FusionFxPresenter().also { it.start(0L, zone = 2, centerX = 0f, centerY = 0f, materials = cards) }

    private fun at(presenter: FusionFxPresenter, tick: Int) =
        presenter.frame(tick * FusionFxPresenter.TICK_MS)

    @Test
    fun `nothing is drawn before start or after cancel`() {
        assertNull(FusionFxPresenter().frame(0L))
        val presenter = started()
        presenter.cancel()
        assertNull(presenter.frame(100L))
        assertFalse(presenter.running)
    }

    @Test
    fun `the materials start as thin cards and settle to 50 by 72 at counter 32`() {
        val presenter = started()
        val first = at(presenter, 0)!!.cards[0].rect
        assertEquals(0f, first.right - first.left, 0.01f)
        assertEquals(144f, first.bottom - first.top, 0.01f)
        val settled = at(presenter, 8)!!.cards[0].rect
        assertEquals(50f, settled.right - settled.left, 0.01f)
        assertEquals(72f, settled.bottom - settled.top, 0.01f)
    }

    @Test
    fun `the two materials orbit opposite each other at radius 256 before counter 128`() {
        val frame = at(started(), 10)!!
        val a = frame.cards[0].rect
        val b = frame.cards[1].rect
        val ax = (a.left + a.right) / 2f - FusionFxPresenter.CENTER_X
        val bx = (b.left + b.right) / 2f - FusionFxPresenter.CENTER_X
        assertEquals(-ax, bx, 1.5f)
    }

    @Test
    fun `the swirl holds full size between counters 128 and 384 and is gone by 448`() {
        val presenter = started()
        assertEquals(1f, at(presenter, 50)!!.uzuScale, 0.001f)
        assertEquals(1f, at(presenter, 50)!!.uzuAlpha, 0.001f)
        assertEquals(0f, at(presenter, 112)!!.uzuScale, 0.001f)
    }

    @Test
    fun `the ring only flashes between counters 384 and 448`() {
        val presenter = started()
        assertEquals(0f, at(presenter, 90)!!.circleAlpha, 0.001f)
        assertTrue(at(presenter, 100)!!.circleScale > 0f)
        assertEquals(0f, at(presenter, 120)!!.circleAlpha, 0.001f)
        assertTrue(at(presenter, 100)!!.cards.isEmpty())
    }

    @Test
    fun `it lives 160 ticks`() {
        val presenter = started()
        assertNotNull(at(presenter, 159))
        assertNull(at(presenter, 160))
        assertFalse(presenter.running)
    }
}

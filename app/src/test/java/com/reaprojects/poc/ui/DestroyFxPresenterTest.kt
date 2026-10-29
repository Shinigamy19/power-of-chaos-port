package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * S15.4/T48: effect-driven destruction. The explosion is the shipped
 * `expl1..7` at the T32-measured cadence (7 frames, 60 ms each); the port
 * used to show NOTHING when a card effect removed a monster.
 */
class DestroyFxPresenterTest {

    private var now = 0L
    private fun presenter() = DestroyFxPresenter { now }

    @Test
    fun `one explosion runs the measured seven frames and stops`() {
        val fx = presenter()
        fx.onDestroyed(side = 0, zone = 2)
        assertTrue(fx.active)

        assertEquals(listOf(0), fx.frames().map { it.frame })
        assertEquals(2, fx.frames().single().zone)
        assertEquals(0, fx.frames().single().side)

        now = DestroyFxPresenter.FRAME_MS
        assertEquals(1, fx.frames().single().frame)
        now = DestroyFxPresenter.FRAME_MS * (DestroyFxPresenter.FRAMES - 1)
        assertEquals(DestroyFxPresenter.FRAMES - 1, fx.frames().single().frame)

        now = DestroyFxPresenter.FRAME_MS * DestroyFxPresenter.FRAMES
        assertTrue(fx.frames().isEmpty())
        assertFalse(fx.active)
    }

    @Test
    fun `a multi target removal explodes every freed zone`() {
        val fx = presenter()
        fx.onDestroyed(0, 1)
        fx.onDestroyed(1, 3)
        val frames = fx.frames()
        assertEquals(2, frames.size)
        assertEquals(setOf(0 to 1, 1 to 3), frames.map { it.side to it.zone }.toSet())
    }

    @Test
    fun `a repeated event restarts only its zone instead of stacking`() {
        val fx = presenter()
        fx.onDestroyed(0, 2)
        now = DestroyFxPresenter.FRAME_MS * 3
        fx.onDestroyed(0, 2)
        assertEquals(1, fx.frames().size)
        assertEquals(0, fx.frames().single().frame)
    }

    @Test
    fun `an invalid side or zone is ignored`() {
        val fx = presenter()
        fx.onDestroyed(0, -1)
        fx.onDestroyed(2, 0)
        assertFalse(fx.active)
        assertTrue(fx.frames().isEmpty())
    }

    @Test
    fun `dueInMs walks to the next frame boundary and ends idle`() {
        val fx = presenter()
        assertNull(fx.dueInMs())
        fx.onDestroyed(0, 0)
        now = 10
        assertEquals(DestroyFxPresenter.FRAME_MS - 10, fx.dueInMs())
        now = DestroyFxPresenter.FRAME_MS * DestroyFxPresenter.FRAMES
        assertNull(fx.dueInMs())
    }

    @Test
    fun `cancel clears every running explosion`() {
        val fx = presenter()
        fx.onDestroyed(0, 0)
        fx.onDestroyed(1, 1)
        fx.cancel()
        assertFalse(fx.active)
        assertTrue(fx.frames().isEmpty())
    }
}

package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * T36 (S13.5): the pill flip animation when the turn owner changes.
 *
 * Ground truth (original `duel/phase/phase.txt`, L76): the sheets
 * `pha_b_*` (青から赤 = blue -> red, 360x90 = nine 40-px frames) play
 * when the turn passes to the opponent and `pha_r_*` (red -> blue)
 * when it comes back; the static `pha_s_*` cells own the column the
 * rest of the time. Clock injected; assertions read the presenter's
 * own timeline constants.
 */
class FlipPresenterTest {

    private var now = 0L
    private val flip = FlipPresenter(clock = { now })

    private fun advance(ms: Long) { now += ms }

    @Test
    fun `turn to the opponent flips blue to red`() {
        flip.onOwnerChanged(toOpponent = true)
        val f = flip.tick()!!
        assertTrue("b sheet (blue->red)", f.toRed)
        assertEquals(0, f.frame)
    }

    @Test
    fun `turn back to the player flips red to blue`() {
        flip.onOwnerChanged(toOpponent = false)
        val f = flip.tick()!!
        assertFalse("r sheet (red->blue)", f.toRed)
        assertEquals(0, f.frame)
    }

    @Test
    fun `the nine frames advance across the sheet then the flip ends`() {
        flip.onOwnerChanged(toOpponent = true)
        var last = -1
        for (step in 0 until FlipPresenter.FRAMES) {
            val f = flip.tick()!!
            assertEquals(step, f.frame)
            last = f.frame
            advance(FlipPresenter.FRAME_MS)
        }
        assertEquals(FlipPresenter.FRAMES - 1, last)
        assertNull("sheet exhausted -> static pills take over", flip.tick())
        assertNull(flip.dueInMs())
    }

    @Test
    fun `mid-frame ticks hold the current frame`() {
        flip.onOwnerChanged(toOpponent = true)
        advance(FlipPresenter.FRAME_MS + 5)
        assertEquals(1, flip.tick()!!.frame)
        advance(5)
        assertEquals(1, flip.tick()!!.frame)
    }

    @Test
    fun `dueInMs tracks the next frame boundary`() {
        flip.onOwnerChanged(toOpponent = true)
        val due = flip.dueInMs()
        assertNotNull(due)
        assertTrue("due within one frame", due!! > 0 && due <= FlipPresenter.FRAME_MS)
        advance(FlipPresenter.FRAME_MS * (FlipPresenter.FRAMES + 1))
        assertNull(flip.tick())
    }

    @Test
    fun `a new owner change restarts the timeline`() {
        flip.onOwnerChanged(toOpponent = true)
        advance(FlipPresenter.FRAME_MS * 5)
        flip.onOwnerChanged(toOpponent = false)
        val f = flip.tick()!!
        assertEquals(0, f.frame)
        assertFalse(f.toRed)
    }
}

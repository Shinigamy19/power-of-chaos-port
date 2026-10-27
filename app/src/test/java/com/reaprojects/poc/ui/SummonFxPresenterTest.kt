package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * T45 (S15.1): normal-summon effect of the original, decoded from the
 * shipped binary (L82, odd/analysis/duel-effects-re.md).
 *
 * Ground truth: update at `0x438c40` advances a counter by 8 per frame
 * and keeps the object alive while the counter is <= 0x100 (256), so the
 * object lives 33 frames. Draw at `0x4392d0` returns immediately once
 * the counter exceeds 64, so only the first 9 frames render, and both
 * width and height are `(counter + 64)` in 16.8 fixed point: a square
 * that grows from 64x64 to 128x128 px in 8 px steps.
 *
 * 9 draw frames at the original's 30 fps is 264..300 ms, which is the
 * window measured from the capture corpus (shine burst growing from
 * t=0.70 s to t=0.97 s in `rival1.mkv`). Two independent methods agree.
 *
 * S14.7: the original animates rival actions only, so a player-side
 * summon must render nothing.
 */
class SummonFxPresenterTest {

    private var now = 1_000L
    private val fx = SummonFxPresenter(clock = { now })

    private fun advance(ms: Long) {
        now += ms
    }

    @Test
    fun `rival summon renders nine frames growing 64 to 128 px`() {
        fx.onSummon(player = SummonFxPresenter.RIVAL, zone = 2)

        for (frame in 0 until SummonFxPresenter.DRAW_FRAMES) {
            val f = fx.tick()
            assertNotNull("frame $frame must render", f)
            assertEquals(frame, f!!.frame)
            assertEquals(
                "size grows 8 px per frame from 64",
                SummonFxPresenter.SIZE_BASE + frame * SummonFxPresenter.SIZE_STEP,
                f.size,
                0.01f,
            )
            assertTrue("shine burst is part of every drawn frame", f.shine)
            assertEquals(SummonFxPresenter.RIVAL, f.player)
            assertEquals(2, f.zone)
            advance(SummonFxPresenter.FRAME_MS)
        }

        fx.cancel()
    }

    @Test
    fun `draw window closes long before the object dies`() {
        fx.onSummon(player = SummonFxPresenter.RIVAL, zone = 0)

        // 9 draw frames = 264 ms; the object stays alive to 33 frames.
        advance(SummonFxPresenter.FRAME_MS * SummonFxPresenter.DRAW_FRAMES.toLong())
        assertNull("no draw after frame 8", fx.tick())

        advance(SummonFxPresenter.FRAME_MS * (SummonFxPresenter.TOTAL_FRAMES - SummonFxPresenter.DRAW_FRAMES).toLong() - 1)
        assertNotNull("still alive just before the last tick", fx.dueInMs())

        advance(1)
        assertNull("dead after 33 frames", fx.dueInMs())
        assertNull(fx.tick())
    }

    @Test
    fun `player side summon renders nothing`() {
        fx.onSummon(player = SummonFxPresenter.PLAYER, zone = 1)
        assertNull("S14.7: only the rival animates", fx.tick())
        assertNull(fx.dueInMs())
    }

    @Test
    fun `dueInMs reports the next frame boundary`() {
        fx.onSummon(player = SummonFxPresenter.RIVAL, zone = 3)
        assertEquals(SummonFxPresenter.FRAME_MS, fx.dueInMs())

        advance(SummonFxPresenter.FRAME_MS / 2)
        assertEquals(SummonFxPresenter.FRAME_MS - SummonFxPresenter.FRAME_MS / 2, fx.dueInMs())
    }

    @Test
    fun `a second summon restarts the timeline`() {
        fx.onSummon(player = SummonFxPresenter.RIVAL, zone = 0)
        advance(SummonFxPresenter.FRAME_MS * 4)
        assertEquals(4, fx.tick()!!.frame)

        fx.onSummon(player = SummonFxPresenter.RIVAL, zone = 1)
        val restarted = fx.tick()!!
        assertEquals(0, restarted.frame)
        assertEquals(SummonFxPresenter.SIZE_BASE, restarted.size, 0.01f)
        assertEquals(1, restarted.zone)
    }

    @Test
    fun `total lifetime is 33 frames at 30 fps`() {
        assertEquals(9, SummonFxPresenter.DRAW_FRAMES)
        assertEquals(33, SummonFxPresenter.TOTAL_FRAMES)
        assertEquals(33L, SummonFxPresenter.FRAME_MS)
    }
}

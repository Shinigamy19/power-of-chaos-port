package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The deck shuffle timeline decoded from the exe (handler 0x406710, update 0x438dd0, draw 0x43a5c0). */
class ShuffleFxPresenterTest {

    private var now = 1_000L
    private val fx = ShuffleFxPresenter(clock = { now })

    @Test
    fun `the panel flies in grows rests at the centre and flies back`() {
        // counter 8: just left the deck, a quarter of the way is t = 32, size just above half.
        val start = ShuffleFxPresenter.frameFor(0, 8)
        assertTrue(start.flying)
        assertEquals(32, start.t)
        assertEquals((32 / 2 + 128) / 256f, start.scale, 0.0001f)
        // counter 64..256: resting at the centre.
        assertFalse(ShuffleFxPresenter.frameFor(0, 0x40).flying)
        assertFalse(ShuffleFxPresenter.frameFor(0, 0x100).flying)
        // counter 264: flying back, t = 4 * (320 - 264) = 224; counter 320: back at the deck.
        assertEquals(224, ShuffleFxPresenter.frameFor(0, 264).t)
        assertEquals(0, ShuffleFxPresenter.frameFor(0, 320).t)
    }

    @Test
    fun `the resting frame cycles one to five every tick`() {
        val frames = (0x40..0x100 step 8).map { ShuffleFxPresenter.frameFor(1, it).frame }
        assertEquals(listOf(4, 5, 1, 2, 3), frames.take(5))
        assertTrue(frames.all { it in 1..5 })
    }

    @Test
    fun `it lasts forty ticks and the card move sound plays every 64 counts while resting`() {
        fx.onShuffle(0)
        var sounds = 0
        var ticks = 0
        while (true) {
            val frame = fx.tick() ?: break
            if (frame.sound) sounds++
            ticks++
            now += ShuffleFxPresenter.TICK_MS
            if (ticks > 200) break
        }
        assertEquals(ShuffleFxPresenter.TOTAL_TICKS, ticks)
        assertEquals("counters 64, 128, 192, 256", 4, sounds)
        assertNull(fx.tick())
        assertNull(fx.dueInMs())
    }

    @Test
    fun `an idle presenter draws nothing and a new shuffle restarts the timeline`() {
        assertNull(fx.tick())
        fx.onShuffle(1)
        assertNotNull(fx.tick())
        assertEquals(1, fx.tick()!!.seat)
    }
}

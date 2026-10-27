package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * T37 (S13.6): the original's victory sequence measured from the demo
 * win capture series `k315..k322` (L80):
 *
 * - HAS GANADO lettering over the dimmed field (k315/k316): ink
 *   capture x172..630 y285..360 -> frame (169,259)-(627,334), centred
 *   on x407 (the same centre the phase banner uses);
 * - horizontal slat wipe to black (k317): bars on a 16 px pitch, ~6 px
 *   dark mid-sweep with the top rows further along -> staggered
 *   top-to-bottom growth, fully black at k318;
 * - hieroglyph wall fade-in (k319..k321, mean brightness 45.6 ->
 *   100.8 -> 146.8) then the title/logo (k322).
 *
 * Clock injected; assertions read the presenter's own constants.
 */
class VictoryFxPresenterTest {

    private var now = 0L
    private val fx = VictoryFxPresenter(clock = { now })

    private fun advance(ms: Long) { now += ms }

    @Test
    fun `sequence runs lettering then wipe then reveal then ends`() {
        fx.start()
        val l = fx.tick()!!
        assertEquals(VictoryFxPresenter.Phase.LETTERING, l.phase)
        assertTrue("lettering progress starts low", l.progress < 0.5f)

        advance(VictoryFxPresenter.LETTERING_MS + 5)
        val w = fx.tick()!!
        assertEquals(VictoryFxPresenter.Phase.WIPE, w.phase)
        assertTrue("wipe progress fresh", w.progress < 0.2f)

        advance(VictoryFxPresenter.WIPE_MS / 2)
        val w2 = fx.tick()!!
        assertEquals(VictoryFxPresenter.Phase.WIPE, w2.phase)
        assertTrue("wipe mid progress", w2.progress in 0.3f..0.8f)

        advance(VictoryFxPresenter.WIPE_MS / 2 + 5)
        val r = fx.tick()!!
        assertEquals(VictoryFxPresenter.Phase.REVEAL, r.phase)
        assertTrue("reveal alpha fresh", r.progress < 0.2f)

        advance(VictoryFxPresenter.REVEAL_MS / 2)
        val r2 = fx.tick()!!
        assertEquals(VictoryFxPresenter.Phase.REVEAL, r2.phase)
        assertTrue("reveal alpha mid", r2.progress in 0.3f..0.8f)

        advance(VictoryFxPresenter.REVEAL_MS / 2 + 5)
        assertNull("sequence done", fx.tick())
        assertNull(fx.dueInMs())
    }

    @Test
    fun `wipe reaches full coverage at its end`() {
        fx.start()
        advance(VictoryFxPresenter.LETTERING_MS + VictoryFxPresenter.WIPE_MS - 1)
        val w = fx.tick()!!
        assertEquals(VictoryFxPresenter.Phase.WIPE, w.phase)
        assertTrue("near-full wipe", w.progress > 0.95f)
    }

    @Test
    fun `dueInMs tracks the next phase boundary`() {
        fx.start()
        val due = fx.dueInMs()
        assertNotNull(due)
        assertTrue("due within the lettering", due!! > 0 && due <= VictoryFxPresenter.LETTERING_MS)
        advance(VictoryFxPresenter.LETTERING_MS * 4)
        assertNull("expired without a tick", fx.tick())
    }

    @Test
    fun `a restart replays from the lettering`() {
        fx.start()
        advance(VictoryFxPresenter.LETTERING_MS + VictoryFxPresenter.WIPE_MS + VictoryFxPresenter.REVEAL_MS - 10)
        val mid = fx.tick()
        assertNotNull("still inside the sequence", mid)
        fx.start()
        assertEquals(VictoryFxPresenter.Phase.LETTERING, fx.tick()!!.phase)
    }

    @Test
    fun `slat geometry matches the measured sheet`() {
        assertEquals(16, VictoryFxPresenter.SLAT_PITCH)
        // 600 px of frame at pitch 16 needs a partial bar to reach full cover
        assertTrue("enough slats to cover the frame", VictoryFxPresenter.slatCount() * VictoryFxPresenter.SLAT_PITCH >= 600)
        assertTrue("staggered top-to-bottom", VictoryFxPresenter.SLAT_STAGGER in 0.3f..0.7f)
    }
}

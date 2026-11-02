package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * S22: the human duel end-of-duel flow measured from
 * `2026-10-29_04-22-09.mp4` (30 fps content):
 *
 * - LETTERING over the dimmed field (~4.67 s)
 * - REPLAY prompt (waits for the answer)
 * - BURST (~1.37 s)
 * - PRIZE caption + card flip + NUEVO (~5.60 s)
 * - WIPE slat wipe (~0.47 s)
 * - VICTORY screen (~6.90 s, talking mouth)
 * - VANISH fade to black (~0.50 s), then DONE (back to the main menu)
 *
 * Clock injected; assertions read the presenter's own constants.
 */
class VictoryFxPresenterTest {

    private var now = 0L
    private val fx = VictoryFxPresenter(clock = { now })

    private fun advance(ms: Long) { now += ms }

    @Test
    fun `sequence runs lettering then replay then burst then prize then wipe then victory`() {
        fx.start()
        val l = fx.tick()!!
        assertEquals(VictoryFxPresenter.Phase.LETTERING, l.phase)
        assertTrue("lettering progress starts low", l.progress < 0.5f)

        advance(VictoryFxPresenter.LETTERING_MS + 5)
        val rp = fx.tick()!!
        assertEquals(VictoryFxPresenter.Phase.REPLAY, rp.phase)

        // Answer the replay prompt to advance.
        fx.answer(true)
        val b = fx.tick()!!
        assertEquals(VictoryFxPresenter.Phase.BURST, b.phase)
        assertTrue("burst progress fresh", b.progress < 0.2f)

        advance(VictoryFxPresenter.BURST_MS + 5)
        val p = fx.tick()!!
        assertEquals(VictoryFxPresenter.Phase.PRIZE, p.phase)
        assertTrue("prize progress fresh", p.progress < 0.2f)

        advance(VictoryFxPresenter.PRIZE_MS + 5)
        val w = fx.tick()!!
        assertEquals(VictoryFxPresenter.Phase.WIPE, w.phase)
        assertTrue("wipe progress fresh", w.progress < 0.2f)

        advance(VictoryFxPresenter.WIPE_MS + 5)
        val v = fx.tick()!!
        assertEquals(VictoryFxPresenter.Phase.VICTORY, v.phase)
    }

    @Test
    fun `victory screen holds then fades to black and ends`() {
        fx.start()
        fx.answer(false)
        advance(
            VictoryFxPresenter.BURST_MS + VictoryFxPresenter.PRIZE_MS +
                VictoryFxPresenter.WIPE_MS + VictoryFxPresenter.VICTORY_MS - 1,
        )
        assertEquals(VictoryFxPresenter.Phase.VICTORY, fx.tick()!!.phase)

        advance(2)
        assertEquals(VictoryFxPresenter.Phase.VANISH, fx.tick()!!.phase)

        advance(VictoryFxPresenter.VANISH_MS + 2)
        assertEquals(VictoryFxPresenter.Phase.DONE, fx.tick()!!.phase)
        assertTrue("the sequence reports completion", fx.isDone())
    }

    @Test
    fun `measured mouth cycle is bare then m0 then m1 then m0`() {
        val step = VictoryFxPresenter.MOUTH_STEP_MS
        assertEquals(0, VictoryFxPresenter.mouthState(0))
        assertEquals(0, VictoryFxPresenter.mouthState(VictoryFxPresenter.TALK_DELAY_MS - 1))
        assertEquals(0, VictoryFxPresenter.mouthState(VictoryFxPresenter.TALK_DELAY_MS))
        assertEquals(1, VictoryFxPresenter.mouthState(VictoryFxPresenter.TALK_DELAY_MS + step))
        assertEquals(2, VictoryFxPresenter.mouthState(VictoryFxPresenter.TALK_DELAY_MS + 2 * step))
        assertEquals(1, VictoryFxPresenter.mouthState(VictoryFxPresenter.TALK_DELAY_MS + 3 * step))
        assertEquals(0, VictoryFxPresenter.mouthState(VictoryFxPresenter.TALK_DELAY_MS + 4 * step))
        // The talk stops after the measured window and the mouth stays shut.
        val talkEnd = VictoryFxPresenter.TALK_DELAY_MS + VictoryFxPresenter.TALK_MS
        assertEquals(0, VictoryFxPresenter.mouthState(talkEnd))
        assertEquals(0, VictoryFxPresenter.mouthState(talkEnd + 5 * step))
    }

    @Test
    fun `measured phase lengths match the capture`() {
        assertEquals(5600L, VictoryFxPresenter.PRIZE_MS)
        assertEquals(470L, VictoryFxPresenter.WIPE_MS)
        assertEquals(6900L, VictoryFxPresenter.VICTORY_MS)
        assertEquals(500L, VictoryFxPresenter.VANISH_MS)
        assertEquals(67L, VictoryFxPresenter.MOUTH_STEP_MS)
    }

    @Test
    fun `replay phase waits for an answer`() {
        fx.start()
        advance(VictoryFxPresenter.LETTERING_MS + 5)
        fx.tick() // REPLAY
        // No answer yet: still REPLAY.
        advance(1000)
        assertEquals(VictoryFxPresenter.Phase.REPLAY, fx.tick()!!.phase)
        assertTrue("replayPending", fx.replayPending)
    }

    @Test
    fun `wipe reaches full coverage at its end`() {
        fx.start()
        fx.answer(false)
        advance(VictoryFxPresenter.BURST_MS + VictoryFxPresenter.PRIZE_MS + VictoryFxPresenter.WIPE_MS - 1)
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
    }

    @Test
    fun `a restart replays from the lettering`() {
        fx.start()
        fx.answer(true)
        advance(VictoryFxPresenter.BURST_MS + VictoryFxPresenter.PRIZE_MS + VictoryFxPresenter.WIPE_MS - 10)
        val mid = fx.tick()
        assertNotNull("still inside the sequence", mid)
        fx.start()
        assertEquals(VictoryFxPresenter.Phase.LETTERING, fx.tick()!!.phase)
    }

    @Test
    fun `slat geometry matches the measured sheet`() {
        assertEquals(16, VictoryFxPresenter.SLAT_PITCH)
        assertTrue("enough slats to cover the frame", VictoryFxPresenter.slatCount() * VictoryFxPresenter.SLAT_PITCH >= 600)
        assertTrue("staggered top-to-bottom", VictoryFxPresenter.SLAT_STAGGER in 0.3f..0.7f)
    }
}

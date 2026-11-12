package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * T32 (S13.1): the battle motion timeline of the original - the
 * attacker card detaches from its zone and slides toward the target
 * (original capture `k118`), the impact sprite plays over the victim,
 * the red damage digits pop over the victim zone (`font/damage00.bmp`,
 * 12 glyphs of 16x40 in glyph order 0..9,+,-; original capture `k124`
 * region) and a destroyed victim runs the 7-frame explosion
 * (`effect/expl1..7`, 164..196 px).
 *
 * The clock is injected; every assertion reads the presenter's own
 * timeline constants so the test pins the ORDER and CONTENT of the
 * phases rather than magic wall-clock numbers.
 */
class BattleFxPresenterTest {

    private var now = 1_000L
    private val fx = BattleFxPresenter(clock = { now })

    private fun advance(ms: Long) {
        now += ms
    }

    @Test
    fun `lunge runs before impact and carries no number yet`() {
        fx.onAttack(attackerPlayer = 0, fromZone = 0, toZone = 1, attackerId = 42)
        fx.resolve(damage = 300, victimDestroyed = true, attackerAlive = true)

        advance(BattleFxPresenter.SLIDE_MS / 2)
        val mid = fx.tick()
        assertNotNull("mid-slide frame", mid)
        assertTrue("offset grows", mid!!.offset > 0f && mid.offset < BattleFxPresenter.TRAVERSE)
        assertNull(mid.number)
        assertEquals(-1, mid.explFrame)
        assertTrue("no impact during lunge", !mid.impact)

        advance(BattleFxPresenter.SLIDE_MS / 2 + 1)
        val landing = fx.tick()!!
        assertEquals("slide holds at traverse", BattleFxPresenter.TRAVERSE, landing.offset, 0.001f)
    }

    @Test
    fun `impact number and explosion appear together after the lunge`() {
        fx.onAttack(0, 0, 1, 42)
        fx.resolve(300, victimDestroyed = true, attackerAlive = true)
        advance(BattleFxPresenter.SLIDE_MS + 10)

        val first = fx.tick()!!
        assertTrue("impact on", first.impact)
        assertEquals("300", first.number)
        assertEquals(0, first.explFrame)
        assertEquals(1, first.toZone)
        assertEquals(42, first.attackerId)

        advance((BattleFxPresenter.EXPL_FRAME_MS * 2).toLong())
        val later = fx.tick()!!
        assertEquals(2, later.explFrame)

        advance((BattleFxPresenter.EXPL_FRAME_MS * 5).toLong())
        val done = fx.tick()!!
        assertEquals(-1, done.explFrame)
        assertTrue("impact fades after IMPACT_MS", !done.impact)
    }

    @Test
    fun `surviving attacker returns to its zone then the fx ends`() {
        fx.onAttack(0, 2, 3, 7)
        fx.resolve(150, victimDestroyed = false, attackerAlive = true)
        advance(BattleFxPresenter.SLIDE_MS + BattleFxPresenter.IMPACT_MS - 50)
        val atTarget = fx.tick()!!
        assertEquals(BattleFxPresenter.TRAVERSE, atTarget.offset, 0.001f)

        advance(BattleFxPresenter.RETURN_MS.toLong() / 2)
        val returning = fx.tick()!!
        assertTrue("return moves back", returning.offset < BattleFxPresenter.TRAVERSE)

        advance(BattleFxPresenter.RETURN_MS.toLong() + LpRoll.HOLD_MS + LpRoll.durationMs(150))
        assertNull("idle after return + number window", fx.tick())
        assertNull(fx.dueInMs())
    }

    @Test
    fun `destroyed attacker never returns`() {
        fx.onAttack(0, 0, 1, 9)
        fx.resolve(300, victimDestroyed = true, attackerAlive = false)
        advance(BattleFxPresenter.SLIDE_MS + BattleFxPresenter.IMPACT_MS + BattleFxPresenter.EXPL_FRAME_MS * 7 + 1)
        // number window may still be open; wait it out too
        advance(LpRoll.HOLD_MS + LpRoll.durationMs(300))
        assertNull(fx.tick())
    }

    @Test
    fun `direct attack slides with no impact or explosion but shows the damage number`() {
        fx.onAttack(0, 4, -1, 3)
        fx.resolve(1400, victimDestroyed = false, attackerAlive = true)
        advance(BattleFxPresenter.SLIDE_MS + 5)
        val f = fx.tick()!!
        assertTrue(!f.impact)
        // The original floats the "-N" over the rival after a direct hit too.
        assertEquals("1400", f.number)
        assertEquals(-1, f.explFrame)
        assertEquals(-1, f.toZone)
    }

    @Test
    fun `the damage number holds still then counts down like the life counter`() {
        fx.onAttack(0, 0, 1, 42)
        fx.resolve(1850, victimDestroyed = false, attackerAlive = true)
        advance(BattleFxPresenter.SLIDE_MS + LpRoll.HOLD_MS - 10)
        assertEquals("1850", fx.tick()!!.number)  // still held
        advance(LpRoll.TICK_MS * 4 + 10)
        assertEquals(LpRoll.remainingAfter(1850, 4).toString(), fx.tick()!!.number)
        advance(LpRoll.durationMs(1850))
        assertNull(fx.tick()?.number)  // paid: the number is gone
    }

    @Test
    fun `impact-only sequence for inferred attacks starts at impact with offset zero`() {
        fx.onImpactOnly(attackerPlayer = 1, zone = 0, damage = 800, victimDestroyed = true)
        val first = fx.tick()!!
        assertEquals(0f, first.offset, 0.001f)
        assertTrue(!first.slide)
        assertTrue(first.impact)
        assertEquals("800", first.number)
        assertEquals(0, first.explFrame)
        assertEquals(0, first.toZone)
        assertEquals(1, first.attackerPlayer)
        assertEquals(1 - first.attackerPlayer, first.victimPlayer)
    }

    @Test
    fun `zero damage shows no number but destruction still explodes`() {
        fx.onAttack(0, 0, 1, 5)
        fx.resolve(0, victimDestroyed = true, attackerAlive = true)
        advance(BattleFxPresenter.SLIDE_MS + 5)
        val f = fx.tick()!!
        assertNull(f.number)
        assertEquals(0, f.explFrame)
    }

    @Test
    fun `cancel drops to idle and a new attack restarts the timeline`() {
        fx.onAttack(0, 0, 1, 5)
        fx.cancel()
        assertNull(fx.tick())
        assertNull(fx.dueInMs())

        fx.onAttack(0, 0, 1, 5)
        fx.resolve(100, victimDestroyed = false, attackerAlive = true)
        advance(BattleFxPresenter.SLIDE_MS / 4)
        val restarted = fx.tick()!!
        assertTrue(restarted.offset > 0f && restarted.offset < BattleFxPresenter.TRAVERSE)
    }

    @Test
    fun `dueInMs tracks the next timeline boundary`() {
        fx.onAttack(0, 0, 1, 5)
        fx.resolve(100, victimDestroyed = false, attackerAlive = true)
        val due = fx.dueInMs()
        assertNotNull(due)
        assertTrue("due within the slide", due!! > 0 && due <= BattleFxPresenter.SLIDE_MS)
        advance(BattleFxPresenter.SLIDE_MS + LpRoll.HOLD_MS + LpRoll.durationMs(100) + BattleFxPresenter.RETURN_MS + 50)
        assertNull("expired without a tick", fx.tick())
    }
}

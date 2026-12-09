package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The battle motion timeline of the original (footage
 * `2026-11-12_06-04-17.mp4` and `2026-11-12_06-05-40.mp4`, 6-10 fps):
 * the attacking card STAYS in its zone and its `atk_icon` sword flies to
 * the target (~0.45 s), the `atk_eff` ring plays over the target, the red
 * damage number shows up a beat later (`font/damage00.bmp`, 12 glyphs of
 * 16x40 in glyph order 0..9,+,-) and holds, then counts down with the life
 * counter ([LpRoll]); a destroyed victim runs the 7-frame explosion
 * (`effect/expl1..7`). A direct attack lands on the rival's top edge.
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
    fun `the damage number waits the REA-measured beat - 1400ms vs monster, 800ms direct`() {
        assertEquals(1400L, BattleFxPresenter.NUMBER_DELAY_MS)
        assertEquals(800L, BattleFxPresenter.DIRECT_NUMBER_DELAY_MS)

        var t = 0L
        val monster = BattleFxPresenter(clock = { t })
        monster.onAttack(0, 0, 1, 42)
        monster.resolve(300, victimDestroyed = false, attackerAlive = true)
        t = BattleFxPresenter.SWORD_MS + 1399
        assertNull(monster.tick()!!.number)
        t = BattleFxPresenter.SWORD_MS + 1401
        assertEquals("-300", monster.tick()!!.number)

        t = 0L
        val direct = BattleFxPresenter(clock = { t })
        direct.onAttack(0, 0, -1, 42)
        direct.resolve(300, victimDestroyed = false, attackerAlive = true)
        t = BattleFxPresenter.SWORD_MS + 799
        assertNull(direct.tick()!!.number)
        t = BattleFxPresenter.SWORD_MS + 801
        assertEquals("-300", direct.tick()!!.number)
    }

    @Test
    fun `the sword turns in place, then flies, then the impact counter runs to 512`() {
        fx.onAttack(0, 0, 1, 42)
        advance(BattleFxPresenter.TICK_MS * 8)
        val turning = fx.tick()!!
        assertEquals(128, turning.counter)
        assertEquals(0f, turning.offset, 0.001f)
        advance(BattleFxPresenter.TICK_MS * 8)
        assertEquals(256, fx.tick()!!.counter)
        advance(BattleFxPresenter.TICK_MS * 15)
        assertEquals(496, fx.tick()!!.counter)
    }

    @Test
    fun `the sword flies before the impact and carries no number yet`() {
        fx.onAttack(attackerPlayer = 0, fromZone = 0, toZone = 1, attackerId = 42)
        fx.resolve(damage = 300, victimDestroyed = true, attackerAlive = true)

        advance(BattleFxPresenter.SWORD_MS * 3 / 4)
        val mid = fx.tick()
        assertNotNull("mid-flight frame", mid)
        assertTrue("sword progress grows", mid!!.offset > 0f && mid.offset < 1f)
        assertTrue("the sword is in the air", mid.sword)
        assertNull(mid.number)
        assertEquals(-1, mid.explFrame)
        assertTrue("no impact during the flight", !mid.impact)

        advance(BattleFxPresenter.SWORD_MS / 4 + 1)
        val landing = fx.tick()!!
        assertEquals("the sword has arrived", 1f, landing.offset, 0.001f)
    }

    @Test
    fun `ring and explosion start when the sword lands and the number comes a beat later`() {
        fx.onAttack(0, 0, 1, 42)
        fx.resolve(300, victimDestroyed = true, attackerAlive = true)
        advance(BattleFxPresenter.SWORD_MS + 10)

        val first = fx.tick()!!
        assertTrue("impact on", first.impact)
        assertNull("the number is still to come", first.number)
        assertEquals(0, first.explFrame)
        assertEquals(1, first.toZone)
        assertEquals(42, first.attackerId)

        advance((BattleFxPresenter.EXPL_FRAME_MS * 2).toLong())
        assertEquals(2, fx.tick()!!.explFrame)

        advance(BattleFxPresenter.EXPL_FRAME_MS * BattleFxPresenter.EXPL_FRAMES)
        val done = fx.tick()!!
        assertEquals(-1, done.explFrame)
        assertTrue("impact fades after IMPACT_MS", !done.impact)

        advance(BattleFxPresenter.NUMBER_DELAY_MS)
        assertEquals("-300", fx.tick()!!.number)
    }

    @Test
    fun `the attacker stays put and the fx ends after the number`() {
        fx.onAttack(0, 2, 3, 7)
        fx.resolve(150, victimDestroyed = false, attackerAlive = true)
        advance(BattleFxPresenter.SWORD_MS + BattleFxPresenter.IMPACT_MS - 50)
        val atTarget = fx.tick()!!
        assertEquals(1f, atTarget.offset, 0.001f)

        advance(BattleFxPresenter.NUMBER_DELAY_MS + LpRoll.HOLD_MS + LpRoll.durationMs(150) + 100)
        assertNull("idle after the number window", fx.tick())
        assertNull(fx.dueInMs())
    }

    @Test
    fun `a destroyed attacker ends the same way`() {
        fx.onAttack(0, 0, 1, 9)
        fx.resolve(300, victimDestroyed = true, attackerAlive = false)
        advance(BattleFxPresenter.SWORD_MS + BattleFxPresenter.IMPACT_MS + BattleFxPresenter.EXPL_FRAME_MS * 7 + 1)
        advance(BattleFxPresenter.NUMBER_DELAY_MS + LpRoll.HOLD_MS + LpRoll.durationMs(300))
        assertNull(fx.tick())
    }

    @Test
    fun `direct attack lands with ring and number but no explosion`() {
        fx.onAttack(0, 4, -1, 3)
        fx.resolve(1400, victimDestroyed = false, attackerAlive = true)
        advance(BattleFxPresenter.SWORD_MS + 5)
        val f = fx.tick()!!
        assertTrue("the ring plays at the landing spot", f.impact)
        assertTrue("the flying sword is gone once it lands", !f.sword)
        assertNull(f.number)
        assertEquals(-1, f.explFrame)
        assertEquals(-1, f.toZone)

        advance(BattleFxPresenter.NUMBER_DELAY_MS)
        // The original floats the "-N" over the rival after a direct hit too.
        assertEquals("-1400", fx.tick()!!.number)
    }

    @Test
    fun `the number tumbles in for a moment and then sits settled`() {
        fx.onAttack(0, 0, 1, 42)
        fx.resolve(300, victimDestroyed = false, attackerAlive = true)
        advance(BattleFxPresenter.SWORD_MS + BattleFxPresenter.NUMBER_DELAY_MS + BattleFxPresenter.TUMBLE_MS / 2)
        val mid = fx.tick()!!
        assertTrue("tumbling", mid.numberIn > 0f && mid.numberIn < 1f)
        advance(BattleFxPresenter.TUMBLE_MS)
        assertEquals(1f, fx.tick()!!.numberIn, 0.001f)
    }

    @Test
    fun `the damage number holds still then counts down like the life counter`() {
        fx.onAttack(0, 0, 1, 42)
        fx.resolve(1850, victimDestroyed = false, attackerAlive = true)
        advance(BattleFxPresenter.SWORD_MS + BattleFxPresenter.NUMBER_DELAY_MS + LpRoll.HOLD_MS - 10)
        assertEquals("-1850", fx.tick()!!.number)  // still held
        advance(LpRoll.TICK_MS * 4 + 10)
        assertEquals("-" + LpRoll.remainingAfter(1850, 4).toString(), fx.tick()!!.number)
        advance(LpRoll.durationMs(1850))
        assertNull(fx.tick()?.number)  // paid: the number is gone
    }

    @Test
    fun `impact-only sequence for inferred attacks starts at impact with no sword`() {
        fx.onImpactOnly(attackerPlayer = 1, zone = 0, damage = 800, victimDestroyed = true)
        val first = fx.tick()!!
        assertEquals(0f, first.offset, 0.001f)
        assertTrue(!first.slide)
        assertTrue(!first.sword)
        assertTrue(first.impact)
        assertEquals(0, first.explFrame)
        assertEquals(0, first.toZone)
        assertEquals(1, first.attackerPlayer)
        assertEquals(1 - first.attackerPlayer, first.victimPlayer)

        advance(BattleFxPresenter.NUMBER_DELAY_MS)
        assertEquals("-800", fx.tick()!!.number)
    }

    @Test
    fun `zero damage shows no number but destruction still explodes`() {
        fx.onAttack(0, 0, 1, 5)
        fx.resolve(0, victimDestroyed = true, attackerAlive = true)
        advance(BattleFxPresenter.SWORD_MS + 5)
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
        advance(BattleFxPresenter.SWORD_MS * 3 / 4)
        val restarted = fx.tick()!!
        assertTrue(restarted.offset > 0f && restarted.offset < 1f)
    }

    @Test
    fun `dueInMs tracks the next timeline boundary`() {
        fx.onAttack(0, 0, 1, 5)
        fx.resolve(100, victimDestroyed = false, attackerAlive = true)
        val due = fx.dueInMs()
        assertNotNull(due)
        assertTrue("due within the flight", due!! > 0 && due <= BattleFxPresenter.SWORD_MS)
        advance(
            BattleFxPresenter.SWORD_MS + BattleFxPresenter.NUMBER_DELAY_MS + LpRoll.HOLD_MS +
                LpRoll.durationMs(100) + 100,
        )
        assertNull("expired without a tick", fx.tick())
    }

    @Test
    fun `an attack that costs the attacker life still shows its number and always ends`() {
        // `06-06-53`: Summoned Skull into a stronger monster, the number drops on the TARGET zone.
        fx.onAttack(attackerPlayer = 0, fromZone = 0, toZone = 1, attackerId = 42)
        advance(2_000L) // the flip / window took a while before the outcome arrived
        fx.resolve(damage = 50, victimDestroyed = false, attackerAlive = true)
        var sawNumber = false
        var frames = 0
        // Drive it like the Activity ticker: tick, then wait for the next boundary.
        while (frames < 2_000) {
            val frame = fx.tick() ?: break
            if (frame.number != null) sawNumber = true
            val due = fx.dueInMs() ?: break
            advance(due.coerceAtLeast(1L))
            frames++
        }
        assertTrue("the number was shown", sawNumber)
        assertNull("the timeline ends and leaves nothing drawn", fx.tick())
        assertNull(fx.dueInMs())
    }
}

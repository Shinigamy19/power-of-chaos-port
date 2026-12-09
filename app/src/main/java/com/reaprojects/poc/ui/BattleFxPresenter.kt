package com.reaprojects.poc.ui

import com.reaprojects.poc.data.GameClock
import com.reaprojects.poc.engine.DuelState
import kotlin.math.PI
import kotlin.math.cos

/**
 * T32 (S13.1): battle motion of the original, pure Kotlin (JVM-tested
 * by [BattleFxPresenterTest]).
 *
 * Ground truth (original capture series `k111..k130`, L71): the
 * attacking card DETACHES from its zone and slides toward the target
 * (frame `k118`), the impact sprite plays over the victim
 * (`effect/atk_eff`, 80x80 with alpha), the red damage digits pop over
 * the victim zone (`font/damage00.bmp` - 12 glyphs of 16x40 in glyph
 * order `0..9,+,−`, chroma #00FF00, seen as the red number in the
 * `k121..k124` battle window) and a destroyed victim runs the shipped
 * 7-frame explosion (`effect/expl1..7`, 164..196 px).
 *
 * One timeline, two entry points:
 * - [onAttack] + [resolve]: a HUMAN-submitted attack (the UI knows the
 *   zones before the engine resolves) - lunge, then impact/number/
 *   explosion, then the surviving attacker slides home.
 * - [onImpactOnly]: an attack inferred from diff events (the AI's -
 *   zones derived from the state delta in the Activity) - impact and
 *   consequence on the victim with the attacker already at strike
 *   distance ([Fx.slide] false, offset stays 0).
 *
 * Rejections ([DuelActivity.onIllegal]) call [cancel] so a refused
 * action never leaves a card parked mid-field.
 */
class BattleFxPresenter(
    private val clock: () -> Long = { GameClock.now() },
) {

    /** One visible frame of battle motion; null phase = idle. */
    data class Fx(
        val attackerPlayer: Int,
        val victimPlayer: Int,
        val fromZone: Int,
        val toZone: Int,
        val attackerId: Int,
        val slide: Boolean,
        val attackerAlive: Boolean,
        /** 0..1 progress from the attacker slot toward the target. */
        val offset: Float,
        /** `atk_eff` visible over the victim. */
        val impact: Boolean,
        /** The `atk_icon` sword is in the air or resting on the target. */
        val sword: Boolean,
        /** Red damage digits over the victim (null = none). */
        val number: String?,
        /** Explosion tick ([ExplosionFx]), -1 = none. */
        val explFrame: Int,
        /** 0..1 progress of the number's tumble-in (1 = settled). */
        val numberIn: Float = 1f,
        /** The original's attack counter, +16 per tick: 0..128 turn, 128..256 flight, 256..512 impact. */
        val counter: Int = 0,
    )

    private var startAt = 0L
    private var active = false
    private var slide = false
    private var attackerPlayer = 0
    private var fromZone = 0
    private var toZone = -1
    private var attackerId = 0
    private var resolved = false
    private var damage = 0
    private var victimDestroyed = false
    private var attackerAlive = true

    /** Starts the timeline for an attack the UI submitted itself. */
    fun onAttack(attackerPlayer: Int, fromZone: Int, toZone: Int, attackerId: Int) {
        startAt = clock()
        active = true
        slide = true
        this.attackerPlayer = attackerPlayer
        this.fromZone = fromZone
        this.toZone = toZone
        this.attackerId = attackerId
        resolved = false
        damage = 0
        victimDestroyed = false
        attackerAlive = true
    }

    /** Starts an impact-only sequence (attacker already inferred/strike distance). */
    fun onImpactOnly(attackerPlayer: Int, zone: Int, damage: Int, victimDestroyed: Boolean) {
        startAt = clock()
        active = true
        slide = false
        this.attackerPlayer = attackerPlayer
        this.fromZone = zone
        this.toZone = zone
        this.attackerId = 0
        resolved = true
        this.damage = damage
        this.victimDestroyed = victimDestroyed
        this.attackerAlive = false
    }

    /** Engine outcome of the pending [onAttack] (events + post-state). */
    fun resolve(damage: Int, victimDestroyed: Boolean, attackerAlive: Boolean) {
        if (!active || !slide) return
        this.resolved = true
        this.damage = damage
        this.victimDestroyed = victimDestroyed
        this.attackerAlive = attackerAlive
    }

    /** A rejected action must not leave a card parked mid-field. */
    fun cancel() {
        active = false
    }

    val victimPlayer: Int get() = 1 - attackerPlayer

    /** The sword lands (and the ring/explosion start) after its flight. */
    private fun impactStartMs(): Long = if (slide) SWORD_MS else 0L

    /** The red number shows up a beat after the sword lands. */
    private fun numberStartMs(): Long = impactStartMs() + if (toZone < 0) DIRECT_NUMBER_DELAY_MS else NUMBER_DELAY_MS

    private fun actionEndMs(): Long {
        val expl = if (victimDestroyed) EXPL_FRAME_MS * EXPL_FRAMES.toLong() else 0L
        return impactStartMs() + maxOf(IMPACT_MS, expl)
    }

    /** The number holds still, then counts down with the life counter ([LpRoll]). */
    private fun numberMs(): Long = LpRoll.HOLD_MS + LpRoll.durationMs(damage)

    private fun endMs(): Long = maxOf(actionEndMs(), numberStartMs() + numberMs())

    fun tick(): Fx? {
        if (!active) return null
        val elapsed = clock() - startAt
        val end = endMs()
        if (elapsed >= end) {
            active = false
            return null
        }
        // The attacker never moves: its `atk_icon` sword turns, then flies to the target.
        // An inferred (AI) attack starts straight at the impact.
        val counter = (((if (slide) elapsed else elapsed + SWORD_MS) / TICK_MS) * 16).toInt()
        val offset = if (!slide) 0f else flight(counter)
        val sword = slide && elapsed < SWORD_MS
        val impactPhase = elapsed >= impactStartMs() && elapsed < impactStartMs() + IMPACT_MS
        val expl = if (victimDestroyed && elapsed >= impactStartMs()) {
            val frame = ((elapsed - impactStartMs()) / EXPL_FRAME_MS).toInt()
            if (frame < EXPL_FRAMES) frame else -1
        } else {
            -1
        }
        val intoNumber = elapsed - numberStartMs()
        val number = if (resolved && damage > 0 && intoNumber >= 0 && intoNumber < numberMs()) {
            val ticks = ((intoNumber - LpRoll.HOLD_MS).coerceAtLeast(0L) / LpRoll.TICK_MS).toInt()
            // Bug 2: the original draws a red "-N" (animations.md L76/L108:
            // "-1000", "-1030"); the glyph sheet's index 11 is '-'. The port
            // emitted a bare positive number, so the damage FX never showed
            // the minus sign. Keep it through the countdown.
            LpRoll.remainingAfter(damage, ticks).takeIf { it > 0 }?.let { "-$it" }
        } else {
            null
        }
        return Fx(
            attackerPlayer = attackerPlayer,
            victimPlayer = victimPlayer,
            fromZone = fromZone,
            toZone = toZone,
            attackerId = attackerId,
            slide = slide,
            attackerAlive = attackerAlive,
            offset = offset,
            impact = impactPhase && (slide || resolved),
            sword = sword,
            number = number,
            numberIn = (intoNumber.toFloat() / TUMBLE_MS).coerceIn(0f, 1f),
            explFrame = expl,
            counter = counter,
        )
    }

    /** Ms until the next timeline boundary (for the Activity ticker); null when idle. */
    fun dueInMs(): Long? {
        if (!active) return null
        val elapsed = clock() - startAt
        val boundaries = mutableListOf(
            impactStartMs(),
            numberStartMs(),
            impactStartMs() + IMPACT_MS,
            numberStartMs() + numberMs(),
            actionEndMs(),
            endMs(),
        )
        if (victimDestroyed) {
            for (i in 1..EXPL_FRAMES) boundaries.add(impactStartMs() + EXPL_FRAME_MS * i)
        }
        // The sword and the impact advance every native tick.
        if (elapsed < impactStartMs() + IMPACT_MS) boundaries.add((elapsed / TICK_MS + 1) * TICK_MS)
        // The number counts down in LpRoll steps once its hold is over.
        if (resolved && damage > 0) {
            // The tumble-in redraws every frame while it lasts.
            if (elapsed >= numberStartMs() && elapsed < numberStartMs() + TUMBLE_MS) boundaries.add(elapsed + 16L)
            boundaries.add(numberStartMs() + TUMBLE_MS)
            val countdownStart = numberStartMs() + LpRoll.HOLD_MS
            boundaries.add(countdownStart)
            val into = elapsed - countdownStart
            if (into >= 0) boundaries.add(countdownStart + (into / LpRoll.TICK_MS + 1) * LpRoll.TICK_MS)
        }
        return boundaries.filter { it > elapsed }.minOfOrNull { it - elapsed }
    }

    /** 0 while turning, then the cosine ease of the original up to 1 at counter 256. */
    private fun flight(counter: Int): Float = when {
        counter <= 128 -> 0f
        counter >= 256 -> 1f
        else -> (1.0 - cos((counter - 128) * 2 * PI / 512)).toFloat()
    }

    companion object {
        /**
         * Attacker and target zones of the rival attack that took the board from
         * [prev] to [next], or null when none happened; target -1 is a direct attack.
         */
        fun rivalAttack(prev: DuelState, next: DuelState): Pair<Int, Int>? {
            if (next.window.open) return null
            val before = prev.mon[1]
            val after = next.mon[1]
            val from = (0..4).firstOrNull { after.getOrNull(it)?.attacked == true && before.getOrNull(it)?.attacked != true }
                // An attacker that dies in its own attack never shows the flag.
                ?: (0..4).firstOrNull { next.phase == "battle" && before.getOrNull(it) != null && after.getOrNull(it) == null }
                ?: return null
            val mine = (0..4).filter { prev.mon[0].getOrNull(it) != null }
            // shortcut: a target that survives face up is guessed (defence first); use an engine attack log if one appears.
            val to = mine.firstOrNull { next.mon[0].getOrNull(it) == null }
                ?: mine.firstOrNull { prev.mon[0][it]?.down == true && next.mon[0][it]?.down == false }
                ?: mine.firstOrNull { prev.mon[0][it]?.pos == "def" }
                ?: mine.firstOrNull()
                ?: -1
            return from to to
        }

        /** The original runs the attack at 30 fps. */
        const val TICK_MS = 33L
        /** Turn plus flight of the `atk_icon` sword: 16 ticks. */
        const val SWORD_MS = 16 * TICK_MS
        /** The number tumbles in (drops from above, turning upright) for this long. */
        const val TUMBLE_MS = 400L
        /** REA 0x40ccf0 + animations.md:108: the number lands +1.4s after
         * the sword against a monster, +0.8s on a direct attack. */
        const val NUMBER_DELAY_MS = 1400L
        const val DIRECT_NUMBER_DELAY_MS = 800L
        /** `atk_eff` grows and fades with `atk_icon2` for 16 more ticks. */
        const val IMPACT_MS = 16 * TICK_MS
        /** The explosion advances one [ExplosionFx] tick at a time. */
        const val EXPL_FRAME_MS = TICK_MS
        const val EXPL_FRAMES = ExplosionFx.TICKS
    }
}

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
        /** Reference `_damage_number` progress: +16 per native tick since the number appeared. */
        val numberProgress: Int = 0,
        /** The original's attack counter, +16 per tick: 0..128 turn, 128..256 flight, 256..512 impact. */
        val counter: Int = 0,
        /** Reference `dmg_ref` sweep counter (+16 per tick, 0..240) while the damage is reflected, else -1. */
        val reflectionCounter: Int = -1,
        /** Horizontal shake in px of the cards that took the hit (reference: +-8 shrinking to 0 over 16 ticks). */
        val shakeOffset: Int = 0,
        val shakeAttacker: Boolean = false,
        val shakeVictim: Boolean = false,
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
    private var reflection = false
    private var shakeAttacker = false
    private var shakeVictim = false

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
        reflection = false
        shakeAttacker = false
        shakeVictim = false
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
    fun resolve(
        damage: Int,
        victimDestroyed: Boolean,
        attackerAlive: Boolean,
        reflection: Boolean = false,
        shakeAttacker: Boolean = false,
        shakeVictim: Boolean = false,
    ) {
        if (!active || !slide) return
        this.reflection = reflection
        this.shakeAttacker = shakeAttacker
        this.shakeVictim = shakeVictim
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

    /** The reference's battle_result starts when the 32-tick attack effect ends. */
    private fun resultStartMs(): Long = impactStartMs() + IMPACT_MS

    /** With a reflected hit the `dmg_ref` sweep takes the first 32 ticks of the result. */
    private fun numberStartMs(): Long = resultStartMs() + if (reflection) REFLECT_MS else 0L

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
        val intoResult = elapsed - resultStartMs()
        val reflectTicks = if (reflection && intoResult >= 0) (intoResult / TICK_MS).toInt() else -1
        val shakeTick = if (resolved && intoNumber >= 0) (intoNumber / TICK_MS).toInt() else -1
        val shake = if (shakeTick in 0 until SHAKE_TICKS) shakeStep(shakeTick) else 0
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
            numberProgress = (intoNumber.coerceAtLeast(0L) / TICK_MS * 16).toInt(),
            explFrame = expl,
            counter = counter,
            reflectionCounter = if (reflectTicks in 0 until SHAKE_TICKS) reflectTicks * 16 else -1,
            shakeOffset = shake,
            shakeAttacker = shake != 0 && shakeAttacker,
            shakeVictim = shake != 0 && shakeVictim,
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
        if (resolved && (reflection || shakeAttacker || shakeVictim)) {
            val first = if (reflection) resultStartMs() else numberStartMs()
            val last = numberStartMs() + SHAKE_TICKS * TICK_MS
            if (elapsed >= first && elapsed < last) boundaries.add((elapsed / TICK_MS + 1) * TICK_MS)
            boundaries.add(last)
        }
        if (resolved && damage > 0) {
            // The digit bounce advances every native tick while it lasts.
            if (elapsed >= numberStartMs() && elapsed < numberStartMs() + BOUNCE_MS) boundaries.add((elapsed / TICK_MS + 1) * TICK_MS)
            boundaries.add(numberStartMs() + BOUNCE_MS)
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
            // The engine names the attack itself: no guessing of the target from the board delta.
            val named = next.lastAttack
            if (named.size >= 4 && named[0] != prev.lastAttack.getOrElse(0) { 0 } && named[1] == 1 && named[2] >= 0) {
                return named[2] to named[3]
            }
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
        /** The digits bounce for at most 256 progress units (16 ticks) in the reference. */
        const val BOUNCE_MS = 16 * TICK_MS
        /** `atk_eff` grows and fades with `atk_icon2` for 16 more ticks. */
        const val IMPACT_MS = 16 * TICK_MS
        /** The reflected hit sweeps `dmg_ref` for 32 ticks before the shake and the number. */
        const val REFLECT_MS = 32 * TICK_MS
        const val SHAKE_TICKS = 16

        /** Reference `_battle_result`: value 16 - tick, negated when odd, halved toward zero. */
        fun shakeStep(tick: Int): Int {
            var v = SHAKE_TICKS - tick
            if (v and 1 == 1) v = -v
            return v / 2
        }

        /** The explosion advances one [ExplosionFx] tick at a time. */
        const val EXPL_FRAME_MS = TICK_MS
        const val EXPL_FRAMES = ExplosionFx.TICKS
    }
}

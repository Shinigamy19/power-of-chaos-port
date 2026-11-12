package com.reaprojects.poc.ui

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
    private val clock: () -> Long = { System.nanoTime() / 1_000_000L },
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
        /** Red damage digits over the victim (null = none). */
        val number: String?,
        /** Explosion frame 0..6, -1 = none. */
        val explFrame: Int,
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

    private fun impactStartMs(): Long = if (slide) SLIDE_MS else 0L

    private fun actionEndMs(): Long {
        val expl = if (victimDestroyed) EXPL_FRAME_MS * EXPL_FRAMES.toLong() else 0L
        return impactStartMs() + maxOf(IMPACT_MS, expl)
    }

    /** The number holds still, then counts down with the life counter ([LpRoll]). */
    private fun numberMs(): Long = LpRoll.HOLD_MS + LpRoll.durationMs(damage)

    private fun endMs(): Long {
        val base = maxOf(actionEndMs(), impactStartMs() + numberMs())
        return if (slide && attackerAlive) base + RETURN_MS else base
    }

    fun tick(): Fx? {
        if (!active) return null
        val elapsed = clock() - startAt
        val end = endMs()
        if (elapsed >= end) {
            active = false
            return null
        }
        val offset = when {
            !slide -> 0f
            elapsed < SLIDE_MS -> easeOut(elapsed.toFloat() / SLIDE_MS) * TRAVERSE
            slide && attackerAlive && elapsed >= actionEndMs() -> {
                val intoReturn = (elapsed - actionEndMs()).toFloat() / RETURN_MS
                TRAVERSE * (1f - easeOut(intoReturn.coerceIn(0f, 1f)))
            }
            else -> TRAVERSE
        }
        val impactPhase = elapsed >= impactStartMs() && elapsed < impactStartMs() + IMPACT_MS
        val expl = if (victimDestroyed && elapsed >= impactStartMs()) {
            val frame = ((elapsed - impactStartMs()) / EXPL_FRAME_MS).toInt()
            if (frame < EXPL_FRAMES) frame else -1
        } else {
            -1
        }
        val intoNumber = elapsed - impactStartMs()
        val number = if (resolved && damage > 0 && intoNumber >= 0 && intoNumber < numberMs()) {
            val ticks = ((intoNumber - LpRoll.HOLD_MS).coerceAtLeast(0L) / LpRoll.TICK_MS).toInt()
            LpRoll.remainingAfter(damage, ticks).takeIf { it > 0 }?.toString()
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
            impact = impactPhase && toZone >= 0 && (slide || resolved),
            number = number,
            explFrame = expl,
        )
    }

    /** Ms until the next timeline boundary (for the Activity ticker); null when idle. */
    fun dueInMs(): Long? {
        if (!active) return null
        val elapsed = clock() - startAt
        val boundaries = mutableListOf(
            impactStartMs(),
            impactStartMs() + IMPACT_MS,
            impactStartMs() + numberMs(),
            actionEndMs(),
            endMs(),
        )
        if (victimDestroyed) {
            for (i in 1..EXPL_FRAMES) boundaries.add(impactStartMs() + EXPL_FRAME_MS * i)
        }
        // The number counts down in LpRoll steps once its hold is over.
        if (resolved && damage > 0) {
            val countdownStart = impactStartMs() + LpRoll.HOLD_MS
            boundaries.add(countdownStart)
            val into = elapsed - countdownStart
            if (into >= 0) boundaries.add(countdownStart + (into / LpRoll.TICK_MS + 1) * LpRoll.TICK_MS)
        }
        return boundaries.filter { it > elapsed }.minOfOrNull { it - elapsed }
    }

    private fun easeOut(t: Float): Float {
        val x = t.coerceIn(0f, 1f)
        return 1f - (1f - x) * (1f - x)
    }

    companion object {
        /** Lunge duration: the card leaves its slot and reaches strike distance. */
        const val SLIDE_MS = 260L
        /** Fraction of the slot-centre distance the attacker travels. */
        const val TRAVERSE = 0.62f
        /** `atk_eff` impact sprite visible window. */
        const val IMPACT_MS = 300L
        /** One explosion frame (`expl1..7`). */
        const val EXPL_FRAME_MS = 60L
        const val EXPL_FRAMES = 7
        /** Surviving attacker sliding back home. */
        const val RETURN_MS = 220L
    }
}

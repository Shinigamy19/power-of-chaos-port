package com.reaprojects.poc.ui

import com.reaprojects.poc.data.GameClock
import kotlin.random.Random

/**
 * The Set effect as the reference draws it (duel_basic_effects.gd `_render_set`, Yugi 438c20 /
 * 4390d0): the counter climbs 12 per native tick for 22 ticks (0..252) and, with
 * `wave = cos(counter - 128)`:
 *
 * - the card lights up: a copy of it added on top with alpha `wave >> 9`;
 * - `eff_set_y` (monster) / `eff_set_b` (spell, trap) at its natural size until counter 128,
 *   then growing by `counter / 128`, alpha `wave * 176 >> 16`, turning by `-cos(counter / 2)`;
 * - eight `eff_star0/1` stars, each on its own ring point (radius `(rand & 31) + 16`), the
 *   n-th one starting 16 counter units after the previous, rising `tick * tick / 16` pixels
 *   and alternating image every 8 units.
 */
class SetFxPresenter(
    private val clock: () -> Long = { GameClock.now() },
    private val random: Random = Random.Default,
) {

    /** A star relative to the card centre; [image] 0/1 picks eff_star0/1. */
    data class Star(val x: Float, val y: Float, val image: Int)

    data class Fx(
        val side: Int,
        val zone: Int,
        val monster: Boolean,
        /** Set monsters lie sideways. */
        val defense: Boolean,
        val counter: Int,
        /** 1.0 = natural size of the flash art. */
        val flashScale: Float,
        val flashAlpha: Float,
        /** Degrees, clockwise. */
        val flashAngle: Float,
        /** Alpha of the lit copy of the card, 0..1. */
        val cardAlpha: Float,
        val starAlpha: Float,
        val stars: List<Star>,
    )

    private var startAt = -1L
    private var side = 0
    private var zone = -1
    private var monster = true
    private var defense = true
    private var points: List<Pair<Int, Int>> = emptyList()

    val active: Boolean get() = startAt >= 0

    /** Arms the effect for a card set face-down on [zone] of [side]. */
    fun onSet(side: Int, zone: Int, monster: Boolean, defense: Boolean = monster) {
        if (zone < 0 || side !in 0..1) return
        startAt = clock()
        this.side = side
        this.zone = zone
        this.monster = monster
        this.defense = defense
        points = (0 until STARS).map { index ->
            val radius = (random.nextInt() and 31) + 16
            ((TributeFxPresenter.cosFx(index * 64) * radius) shr 16) to
                ((TributeFxPresenter.cosFx(index * 64 - 128) * radius) shr 16)
        }
    }

    fun frame(): Fx? {
        if (startAt < 0) return null
        val tick = ((clock() - startAt) / TICK_MS).toInt()
        if (tick >= TICKS) {
            startAt = -1L
            return null
        }
        val counter = STEP * tick
        val wave = TributeFxPresenter.cosFx(counter - 128)
        val alpha = ((wave * 176) shr 16).coerceIn(0, 255) / 255f
        val scale = if (counter < 128) 1f else counter / 128f
        val angle = ((-TributeFxPresenter.cosFx(counter / 2)) shr 8) * 360f / 512f
        val stars = ArrayList<Star>()
        for ((index, point) in points.withIndex()) {
            val elapsed = counter - index * 16
            if (elapsed < 0) continue
            val t = elapsed / 8
            stars.add(Star(point.first.toFloat(), (point.second - t * t / 16).toFloat(), t and 1))
        }
        return Fx(
            side, zone, monster, defense, counter, scale, alpha, angle,
            ((wave shr 9).coerceIn(0, 256)) / 256f, alpha, stars,
        )
    }

    /** Ms until the next tick (ticker); null when idle. */
    fun dueInMs(): Long? {
        if (startAt < 0) return null
        val elapsed = clock() - startAt
        if (elapsed / TICK_MS + 1 >= TICKS) {
            startAt = -1L
            return null
        }
        return TICK_MS - elapsed % TICK_MS
    }

    fun cancel() {
        startAt = -1L
    }

    companion object {
        const val TICK_MS = 33L

        /** 438c20: `counter += 12`. */
        const val STEP = 12

        /** Counters 0..252: 22 ticks. */
        const val TICKS = 22

        const val STARS = 8
    }
}

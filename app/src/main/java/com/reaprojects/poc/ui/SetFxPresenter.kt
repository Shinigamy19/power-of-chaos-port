package com.reaprojects.poc.ui

import com.reaprojects.poc.data.GameClock
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * S15.2/T75: the SET flash (`duel/effect/set.txt`: `eff_set_y`/`eff_set_b`
 * plus the `eff_star0/1` specks). DECODED from `Yugi_Pc.exe` (L107):
 *
 * - update `0x438c20`: `counter += 0x0c`, alive while `counter <= 0x100` ->
 *   counters 12, 24, ... 252 (21 ticks);
 * - draw `0x4390d0`: the flash is scaled by
 *   `cosTable[(counter - 0x80) & 0x1ff] * 0xb0 >> 16`, i.e. up to **176 px**
 *   over the 79x78 art, centred on the card's zone, and its variant comes
 *   from the card bits (yellow for monsters, blue for spells/traps);
 * - the constructor `0x43e280` places **8 stars** evenly spaced (angle index
 *   steps of 64 = 45 degrees) on a ring of radius `(rand & 0x1f) + 0x10`
 *   (16..47 px, one random radius per set) around the card centre.
 *
 * DECLARED SIMPLIFICATION: the star sprite scale in the original is derived
 * from a `(o*o)/16` expression that is not fully understood yet, so the port
 * draws the 9x11 `eff_star0/1` art at its native size. The flash envelope is
 * the measured cosine.
 */
class SetFxPresenter(
    private val clock: () -> Long = { GameClock.now() },
    private val random: Random = Random.Default,
) {

    /** One star of the ring, relative to the card centre (frame px). */
    data class Star(val x: Float, val y: Float)

    data class Fx(
        val side: Int,
        val zone: Int,
        val monster: Boolean,
        val flashSize: Float,
        val flashAlpha: Float,
        val stars: List<Star>,
    )

    private var startAt = -1L
    private var side = 0
    private var zone = -1
    private var monster = true
    private var radius = STAR_RADIUS_MIN.toFloat()

    val active: Boolean get() = startAt >= 0

    /** Arms the flash for a card set face-down on [zone] of [side]. */
    fun onSet(side: Int, zone: Int, monster: Boolean) {
        if (zone < 0 || side !in 0..1) return
        startAt = clock()
        this.side = side
        this.zone = zone
        this.monster = monster
        // The constructor randomizes ONE radius for the whole ring:
        // (rand & 0x1f) + 0x10.
        radius = (STAR_RADIUS_MIN + random.nextInt(STAR_RADIUS_RANGE)).toFloat()
    }

    fun frame(): Fx? {
        if (startAt < 0) return null
        val tick = ((clock() - startAt) / TICK_MS).toInt()
        val counter = STEP * (tick + 1)
        if (counter > ALIVE_MAX) {
            startAt = -1L
            return null
        }
        val index = (counter - 0x80) and 0x1ff
        val envelope = cos(index * 2.0 * Math.PI / 512.0).toFloat()
        val size = (envelope * FLASH_SIZE).coerceAtLeast(0f)
        val alpha = envelope.coerceIn(0f, 1f)
        val stars = List(STARS) { k ->
            val angle = k * (2.0 * Math.PI / STARS)
            Star(
                x = (cos(angle) * radius).toFloat(),
                y = (sin(angle) * radius).toFloat(),
            )
        }
        return Fx(side, zone, monster, size, alpha, stars)
    }

    /** Ms until the next tick (ticker); null when idle. */
    fun dueInMs(): Long? {
        if (startAt < 0) return null
        val elapsed = clock() - startAt
        if (STEP * (elapsed / TICK_MS + 1) > ALIVE_MAX) {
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

        /** `counter += 0x0c` while `counter <= 0x100`. */
        const val STEP = 0x0c
        const val ALIVE_MAX = 0x100

        /** `cosTable * 0xb0 >> 16` = up to 176 px over the 79x78 flash art. */
        const val FLASH_SIZE = 176f
        const val FLASH_ART_W = 79f
        const val FLASH_ART_H = 78f

        /** Constructor `0x43e280`: 8 stars, 45 degrees apart, radius 16..47. */
        const val STARS = 8
        const val STAR_RADIUS_MIN = 16
        const val STAR_RADIUS_RANGE = 32
    }
}

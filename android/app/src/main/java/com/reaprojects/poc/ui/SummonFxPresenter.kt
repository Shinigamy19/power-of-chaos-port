package com.reaprojects.poc.ui

import com.reaprojects.poc.data.GameClock
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt

/**
 * The normal summon of the original, pure Kotlin (JVM-tested by [SummonFxPresenterTest]).
 *
 * `Yugi_Pc.exe`: update `0x438c40` adds 8 to a counter every tick while it is `<= 256`
 * (33 ticks). Draw `0x4392d0` has two phases (`jg 0x439345` at counter > 64):
 * the summoned card zooms by `(counter + 64) / 256` fading with `cos(counter + 56)`,
 * then a card-sized window of `eff_rainbow` scrolls down `(counter * 5 / 8) % height`
 * with alpha `min(255, cos(counter - 160) * 3 >> 10)`.
 */
class SummonFxPresenter(
    private val clock: () -> Long = { GameClock.now() },
) {

    /** One tick of the effect: [counter] runs 0..256. */
    data class Fx(val player: Int, val zone: Int, val counter: Int) {
        /** True while the card itself is zooming; the rainbow comes after. */
        val cardPhase: Boolean get() = counter <= 64

        /** Scale of the 200x290 card art in [cardPhase]. */
        val scale: Float get() = (counter + 64) / 256f

        /** Layer opacity, 0..255. */
        val alpha: Int
            get() = (if (cardPhase) cos(counter + 56) shr 8 else (cos(counter - 160) * 3) shr 10).coerceIn(0, 255)

        /** First row of the rainbow window inside an image [height] rows tall. */
        fun scrollY(height: Int): Int = (counter * 5 / 8) % height

        /** The original's table at 0xa0f2c0: one turn is 512 steps, 16.16 fixed point. */
        private fun cos(angle: Int): Int = (cos((angle and 511) * 2 * PI / 512) * 65536).roundToInt()
    }

    private var startAt = 0L
    private var active = false
    private var player = RIVAL
    private var zone = 0

    /** Starts the shine for a summon of [player] into [zone]. */
    fun onSummon(player: Int, zone: Int) {
        this.player = player
        this.zone = zone
        startAt = clock()
        active = true
    }

    /** A rejected summon must not leave a shine parked on the field. */
    fun cancel() {
        active = false
    }

    fun tick(): Fx? {
        if (!active) return null
        val elapsed = clock() - startAt
        if (elapsed >= FRAME_MS * TOTAL_FRAMES) {
            active = false
            return null
        }
        return Fx(player, zone, (elapsed / FRAME_MS).toInt() * 8)
    }

    /** Ms until the next frame boundary (for the Activity ticker); null when idle. */
    fun dueInMs(): Long? {
        if (!active) return null
        val elapsed = clock() - startAt
        val end = FRAME_MS * TOTAL_FRAMES
        if (elapsed >= end) {
            active = false
            return null
        }
        val next = minOf((elapsed / FRAME_MS + 1) * FRAME_MS, end)
        return next - elapsed
    }

    companion object {
        const val PLAYER = 0
        const val RIVAL = 1

        /** The original runs these effects at 30 fps. */
        const val FRAME_MS = 33L
        /** Counter 0..256 in steps of 8: the instance's whole lifetime. */
        const val TOTAL_FRAMES = 33
    }
}

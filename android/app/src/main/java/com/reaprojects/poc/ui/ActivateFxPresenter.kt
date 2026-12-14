package com.reaprojects.poc.ui

import com.reaprojects.poc.data.GameClock

/**
 * The large card activation as the reference draws it (duel_basic_effects.gd `_activation`,
 * Yugi 43e910 / 438c80 / 4395d0): 33 ticks of `counter = -128 + 16 * tick`.
 *
 * - counter < 0: the card zooms in at the field centre, scale `cos(counter) >> 9` of its
 *   200x290 art and alpha twice that;
 * - 0..256: the card rests at half size while `kouka_sita` (turning counter / 2), a white
 *   flash and `kouka_ue` (turning counter) pulse with `wave = cos(counter - 128)`;
 * - counter > 256: the card fades out with `cos(counter - 256)`.
 */
class ActivateFxPresenter(
    private val clock: () -> Long = { GameClock.now() },
) {

    data class Fx(val counter: Int, val monsterEffect: Boolean, val cardId: Int) {
        private val wave: Int get() = TributeFxPresenter.cosFx(counter - 128)

        /** The card art's scale, 1.0 = 200x290. */
        val cardScale: Float
            get() = if (counter < 0) (TributeFxPresenter.cosFx(counter) shr 9) / 256f else 0.5f

        val cardAlpha: Float
            get() = when {
                counter < 0 -> ((TributeFxPresenter.cosFx(counter) shr 9) * 2).coerceIn(0, 256) / 256f
                counter < 256 -> 1f
                else -> (TributeFxPresenter.cosFx(counter - 256) shr 8).coerceIn(0, 256) / 256f
            }

        /** True while the rays and the flash are drawn. */
        val rays: Boolean get() = counter in 0..256

        /** 1.0 = natural size of the 164x164 ray art. */
        val rayScale: Float get() = wave / 65536f
        val rayAlpha: Float get() = minOf(255, wave shr 8).coerceIn(0, 255) / 255f
        val flashAlpha: Float get() = (wave shr 9).coerceIn(0, 256) / 256f

        /** Degrees, 512 units per turn. */
        val lowerAngle: Float get() = (counter / 2) * 360f / 512f
        val upperAngle: Float get() = counter * 360f / 512f
    }

    private var startAt = -1L
    private var monsterEffect = false
    private var cardId = 0

    val active: Boolean get() = startAt >= 0

    /** Arms the effect for a card activation (`monsterEffect` false for magic and traps). */
    fun onActivated(monsterEffect: Boolean = false, cardId: Int = 0) {
        startAt = clock()
        this.monsterEffect = monsterEffect
        this.cardId = cardId
    }

    fun frame(): Fx? {
        if (startAt < 0) return null
        val tick = ((clock() - startAt) / TICK_MS).toInt()
        if (tick >= TICKS) {
            startAt = -1L
            return null
        }
        return Fx(FIRST_COUNTER + STEP * tick, monsterEffect, cardId)
    }

    /** Ms until the next tick (ticker); null when idle. */
    fun dueInMs(): Long? {
        if (startAt < 0) return null
        val elapsed = clock() - startAt
        if (elapsed >= TICKS * TICK_MS) {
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

        /** Frames 0..32. */
        const val TICKS = 33
        const val FIRST_COUNTER = -0x80
        const val STEP = 0x10

        /** The effect sits at the centre of the duel field. */
        const val CENTER_X = 525f
        const val CENTER_Y = 300f

        /** `kouka_*` art is 164x164. */
        const val ART_SIZE = 164f

        /** The white flash covers a hand-sized card. */
        const val FLASH_W = 100f
        const val FLASH_H = 145f
    }
}

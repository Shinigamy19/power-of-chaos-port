package com.reaprojects.poc.ui

import com.reaprojects.poc.data.GameClock
import kotlin.math.cos
import kotlin.math.min

/**
 * S15.3/T47: the magic/trap activation rays (`duel/effect/activate.txt`:
 * `kouka_ue_b` + `kouka_sita_b` for magic/traps, `kouka_ue_y` + `kouka_sita_y`
 * for monster effects). DECODED from the shipped `Yugi_Pc.exe` (L105), never
 * from a capture: the DEMOSTRACION mode covered the field with cut-ins.
 *
 * Ground truth (addresses in `odd/analysis/duel-effects-re.md`):
 * - constructor wrapper `0x43e910` creates the effect at a FIXED (525, 300) -
 *   the centre of the duel field - with the counter starting at `-0x80`;
 * - update `0x438c80`: `counter += 0x10`, alive while `counter <= 0x100` ->
 *   24 ticks from -128 to 256;
 * - draw `0x4395d0`: `scale = cosTable[(counter - 0x80) & 0x1ff]` (16.16) and
 *   `alpha = min(scale >> 8, 0xff)`; the table is
 *   `round(cos(i * 2*pi / 512) * 65536)` (read live from the process), so the
 *   effect pulses from 0 up to full and back to 0;
 * - the counter starts negative, and the draw only becomes visible once
 *   `cos(...) > 0` (counter >= 0); the negative-size blits of the real
 *   engine paint nothing, which here is modelled by returning alpha 0.
 *
 * The two layers share the same centre: `kouka_ue_*` already draws the upper
 * rays and `kouka_sita_*` the lower ones (the engine blits both at the same
 * x, with vertical offsets derived from the counter).
 */
class ActivateFxPresenter(
    private val clock: () -> Long = { GameClock.now() },
) {

    /** One rendered frame: [scale] 0..1 over the 164x164 art, [alpha] 0..1. */
    data class Fx(val scale: Float, val alpha: Float, val monsterEffect: Boolean)

    private var startAt = -1L
    private var monsterEffect = false

    val active: Boolean get() = startAt >= 0

    /** Arms the effect for a magic/trap activation (`monsterEffect` false). */
    fun onActivated(monsterEffect: Boolean = false) {
        startAt = clock()
        this.monsterEffect = monsterEffect
    }

    /** Current frame, or null when the effect is over or not yet visible. */
    fun frame(): Fx? {
        if (startAt < 0) return null
        val elapsed = clock() - startAt
        val tick = (elapsed / TICK_MS).toInt()
        if (tick >= TICKS) {
            startAt = -1L
            return null
        }
        val counter = FIRST_COUNTER + STEP * tick
        // Negative counters sample a negative cosine: the engine's blit
        // paints nothing there, so the effect is invisible until counter >= 0.
        if (counter < 0) return Fx(0f, 0f, monsterEffect)
        val index = (counter - 0x80) and 0x1ff
        val scale = cos(index * 2.0 * Math.PI / 512.0).toFloat()
        if (scale <= 0f) return Fx(0f, 0f, monsterEffect)
        return Fx(scale, min(scale * 256f, 255f) / 255f, monsterEffect)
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
        /** The original's effects advance once per rendered 30 fps frame. */
        const val TICK_MS = 33L

        /** `-0x80` to `0x100` stepping `0x10` = 24 ticks. */
        const val TICKS = 24
        const val FIRST_COUNTER = -0x80
        const val STEP = 0x10

        /** Fixed anchor measured from the constructor wrapper `0x43e910`. */
        const val CENTER_X = 525f
        const val CENTER_Y = 300f

        /** `kouka_*` art is 164x164. */
        const val ART_SIZE = 164f
    }
}

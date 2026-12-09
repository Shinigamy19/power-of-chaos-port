package com.reaprojects.poc.ui

import com.reaprojects.poc.data.GameClock
import kotlin.math.cos

/**
 * S15.5/T78: the special summon effect (`duel/effect/sp_summon.txt`:
 * `sp_sum_a1..4` / `sp_sum_d1..4`). DECODED from `Yugi_Pc.exe` (L105):
 *
 * - update `0x438c60`: `counter += 8`, alive while `counter < 0x140`;
 * - draw `0x4394a0`: while `counter < 0xc0` it cycles the four frames of
 *   the selected set with `frame = (counter >> 4) & 3`, selecting
 *   `sp_sum_a*` or `sp_sum_d*` by the card's battle position, and animates
 *   the alpha with the shared cosine table
 *   (`cosTable[(counter - 0x60) & 0x1ff] >> 8`, capped at 0xff);
 * - a second phase (`0x40..0x140`) blits a near-full-size aura that the
 *   port does NOT draw: its layer object lives at `[this+0x114]` and its
 *   blit (`0x523740`) is not decoded yet. DECLARED LIMIT.
 */
class SpecialSummonFxPresenter(
    private val clock: () -> Long = { GameClock.now() },
) {

    /** [frame] 0..3 selects sp_sum_[ad]1..4. */
    data class Fx(val side: Int, val zone: Int, val defense: Boolean, val frame: Int, val alpha: Float)

    private var startAt = -1L
    private var side = 0
    private var zone = -1
    private var defense = false

    val active: Boolean get() = startAt >= 0

    fun onSummoned(side: Int, zone: Int, defense: Boolean) {
        if (zone < 0 || side !in 0..1) return
        startAt = clock()
        this.side = side
        this.zone = zone
        this.defense = defense
    }

    fun frame(): Fx? {
        if (startAt < 0) return null
        val tick = ((clock() - startAt) / TICK_MS).toInt()
        val counter = STEP * (tick + 1)
        if (counter >= FRAME_PHASE_END) {
            startAt = -1L
            return null
        }
        val frame = (counter shr 4) and 3
        val index = (counter - 0x60) and 0x1ff
        val alpha = cos(index * 2.0 * Math.PI / 512.0).toFloat().coerceIn(0f, 1f)
        return Fx(side, zone, defense, frame, alpha)
    }

    /** Ms until the next tick (ticker); null when idle. */
    fun dueInMs(): Long? {
        if (startAt < 0) return null
        val elapsed = clock() - startAt
        if (STEP * (elapsed / TICK_MS + 1) >= FRAME_PHASE_END) {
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

        /** `counter += 8` per rendered frame. */
        const val STEP = 8

        /** The four-frame cycle runs while `counter < 0xc0` (24 ticks). */
        const val FRAME_PHASE_END = 0xc0
    }
}

package com.reaprojects.poc.ui
import com.reaprojects.poc.data.GameClock


/** Clock presenter for the Destiny Board overlay (pure model in [VijaFx]). */
class VijaFxPresenter(
    private val clock: () -> Long = { GameClock.now() },
) {
    private var startMs = 0L
    private var zones: List<Int> = emptyList()

    data class Fx(val ops: List<VijaFx.Op>) {
        val active: Boolean get() = ops.isNotEmpty()
    }

    /** Arms the overlay for the five Spirit Message zones in field order. */
    fun onWin(zones: List<Int>) {
        this.zones = zones.filter { it in 0..4 }.distinct()
        startMs = clock()
    }

    fun frame(nowMs: Long = clock()): Fx? {
        if (zones.isEmpty()) return null
        val tick = ((nowMs - startMs) / VijaFx.TICK_MS).toInt()
        if (tick >= VijaFx.TICKS) {
            cancel()
            return null
        }
        return Fx(VijaFx.frame(tick, zones))
    }

    fun dueInMs(nowMs: Long = clock()): Long? {
        if (zones.isEmpty()) return null
        val remainder = (nowMs - startMs) % VijaFx.TICK_MS
        return (VijaFx.TICK_MS - remainder).toLong().coerceAtLeast(1L)
    }

    fun cancel() {
        zones = emptyList()
    }
}

package com.reaprojects.poc.ui
import com.reaprojects.poc.data.GameClock


/** Clock presenter for the dice approximation (pure model in [DiceFx]). */
class DiceFxPresenter(
    private val clock: () -> Long = { GameClock.now() },
) {
    private var startMs = 0L
    private var dice = 0
    private var result = 1

    data class Fx(val ops: List<DiceFx.Op>) {
        val active: Boolean get() = ops.isNotEmpty()
    }

    /** Arms a roll of `dice` dice; `result` (1..6) is the face they land on. */
    fun onRoll(dice: Int, result: Int) {
        this.dice = dice.coerceAtLeast(0)
        this.result = result.coerceIn(1, DiceFx.FACES)
        startMs = clock()
    }

    /** Current tick's blits, or null when the effect has ended / was never armed. */
    fun frame(nowMs: Long = clock()): Fx? {
        if (dice <= 0) return null
        val tick = ((nowMs - startMs) / DiceFx.TICK_MS).toInt()
        if (tick >= DiceFx.TICKS) {
            cancel()
            return null
        }
        return Fx(DiceFx.frame(tick, dice, result))
    }

    /** Ms until the next tick, null when idle. */
    fun dueInMs(nowMs: Long = clock()): Long? {
        if (dice <= 0) return null
        val elapsed = nowMs - startMs
        val remainder = elapsed % DiceFx.TICK_MS
        return (DiceFx.TICK_MS - remainder).toLong().coerceAtLeast(1L)
    }

    fun cancel() {
        dice = 0
    }
}

package com.reaprojects.poc.ui

/**
 * How the original pays out battle damage (footage
 * `2026-11-12_06-05-40.mp4`, 10 and 20 fps crops): the red "-N" number sits
 * still for ~2.5 s, then the life counter AND the number fall together
 * - 100 per step while at least 100 remain, then the remainder in halves
 * so it lands exactly. One step every [TICK_MS].
 * Pure arithmetic so the cadence is pinned by tests.
 */
object LpRoll {
    /** The number holds still this long before the counter starts to fall. */
    const val HOLD_MS = 2550L

    /** One counter step. */
    const val TICK_MS = 40L

    /** How much one step removes from [remaining]. */
    fun step(remaining: Int): Int = if (remaining >= 100) 100 else (remaining + 1) / 2

    /** What is still unpaid after [ticks] steps of an [amount]. */
    fun remainingAfter(amount: Int, ticks: Int): Int {
        var left = amount.coerceAtLeast(0)
        var n = ticks
        while (n > 0 && left > 0) {
            left -= step(left)
            n--
        }
        return left.coerceAtLeast(0)
    }

    /** Steps needed to pay the whole [amount]. */
    fun ticksToFinish(amount: Int): Int {
        var left = amount.coerceAtLeast(0)
        var n = 0
        while (left > 0) {
            left -= step(left)
            n++
        }
        return n
    }

    fun durationMs(amount: Int): Long = ticksToFinish(amount) * TICK_MS
}

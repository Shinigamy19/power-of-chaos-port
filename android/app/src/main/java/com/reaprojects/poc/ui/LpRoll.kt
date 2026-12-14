package com.reaprojects.poc.ui

/**
 * How the reference pays out battle damage (duel_presentation.gd, lp_total):
 * the red "-N" number holds for 32 native ticks, then the life counter AND
 * the number fall together by 100 per tick, then 10, then 1.
 * Pure arithmetic so the cadence is pinned by tests.
 */
object LpRoll {
    /** The number holds still this long before the counter starts to fall. */
    const val HOLD_MS = 32 * 33L

    /** One counter step. */
    const val TICK_MS = 33L

    /** How much one step removes from [remaining]. */
    fun step(remaining: Int): Int = if (remaining >= 100) 100 else if (remaining >= 10) 10 else 1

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

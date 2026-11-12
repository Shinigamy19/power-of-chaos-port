package com.reaprojects.poc.ui

/**
 * The opening hands are dealt one card at a time, rival first and then
 * yours (footage `2026-11-12_01-06-20.mp4`: five cards each in ~2 s, so
 * ~0.4 s per card, and the player's row starts when the rival's ends).
 * Pure timing so the cadence is pinned by tests.
 */
object DealTimeline {
    const val CARD_MS = 400L

    /** The deal starts this long after the blinds (right after the lettering). */
    const val START_AFTER_BLINDS_MS = 2650L

    fun totalMs(rivalCards: Int, ownCards: Int): Long = (rivalCards + ownCards) * CARD_MS

    /** Cards of one hand already landed at [ms] (since that hand's own start). */
    fun landed(ms: Long, count: Int): Int = (ms.coerceAtLeast(0L) / CARD_MS).toInt().coerceIn(0, count)

    /** 0..1 flight progress of the card currently in the air, or -1 when none. */
    fun flight(ms: Long, count: Int): Float {
        if (ms < 0L) return -1f
        val landed = landed(ms, count)
        if (landed >= count) return -1f
        return (ms % CARD_MS).toFloat() / CARD_MS
    }

    /** Milliseconds into the player's own hand, given time since the deal began. */
    fun ownClock(ms: Long, rivalCards: Int): Long = ms - rivalCards * CARD_MS
}

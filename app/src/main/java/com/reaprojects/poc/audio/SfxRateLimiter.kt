package com.reaprojects.poc.audio

/**
 * Sliding-window rate limiter for short SFX (S7/T7): at most
 * [maxPerWindow] acquisitions per [windowMillis]. Pure Kotlin with an
 * injected clock, so it is JVM-testable without Android's SystemClock.
 *
 * Used by AudioDirector to cap the sound barrage during AI turns (e.g. a
 * Raigeki resolving can otherwise fire destruction + damage cues in one
 * burst).
 */
class SfxRateLimiter(
    private val maxPerWindow: Int,
    private val windowMillis: Long,
    private val clock: () -> Long,
) {

    private val stamps = ArrayDeque<Long>()

    /** True when this SFX may play now; false when the budget is exhausted. */
    fun tryAcquire(): Boolean {
        val now = clock()
        while (stamps.isNotEmpty() && now - stamps.first() >= windowMillis) {
            stamps.removeFirst()
        }
        if (stamps.size >= maxPerWindow) return false
        stamps.addLast(now)
        return true
    }
}

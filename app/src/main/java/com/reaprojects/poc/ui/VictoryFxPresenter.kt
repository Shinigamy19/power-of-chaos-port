package com.reaprojects.poc.ui

/**
 * T37 (S13.6): the original's duel-end sequence, pure Kotlin
 * (JVM-tested by [VictoryFxPresenterTest]).
 *
 * Ground truth (demo-win capture series `k315..k322`, L80):
 * 1. the "HAS GANADO" lettering sits over the dimmed field (ink frame
 *    (169,259)-(627,334), centred on x407 - the same centre as the
 *    phase banner); the port shows `effect/duel_win_s` (and
 *    duel_lose_s / duel_draw_s) in that measured rect;
 * 2. a horizontal slat wipe closes to black (k317: bars on a 16 px
 *    pitch with the top rows further along -> staggered top-to-bottom
 *    growth; k318 fully black);
 * 3. the hieroglyph wall fades in (k319..k321 mean brightness
 *    45.6 -> 100.8 -> 146.8) and the title/logo follows (k322).
 *
 * The Activity keeps the revealed background under the reward/end
 * dialog until the screen leaves.
 */
class VictoryFxPresenter(
    private val clock: () -> Long = { System.nanoTime() / 1_000_000L },
) {

    /** One visible moment of the sequence. */
    data class VictoryFx(val phase: Phase, val progress: Float)

    enum class Phase { LETTERING, WIPE, REVEAL }

    private var startAt = 0L
    private var active = false

    /** Starts (or restarts) the sequence from the lettering. */
    fun start() {
        startAt = clock()
        active = true
    }

    fun tick(): VictoryFx? {
        if (!active) return null
        val elapsed = clock() - startAt
        return when {
            elapsed < LETTERING_MS ->
                VictoryFx(Phase.LETTERING, elapsed.toFloat() / LETTERING_MS)
            elapsed < LETTERING_MS + WIPE_MS ->
                VictoryFx(Phase.WIPE, (elapsed - LETTERING_MS).toFloat() / WIPE_MS)
            elapsed < LETTERING_MS + WIPE_MS + REVEAL_MS ->
                VictoryFx(Phase.REVEAL, (elapsed - LETTERING_MS - WIPE_MS).toFloat() / REVEAL_MS)
            else -> {
                active = false
                null
            }
        }
    }

    /** Ms until the next phase boundary; null when idle/done. */
    fun dueInMs(): Long? {
        if (!active) return null
        val elapsed = clock() - startAt
        val boundaries = listOf(
            LETTERING_MS,
            LETTERING_MS + WIPE_MS,
            LETTERING_MS + WIPE_MS + REVEAL_MS,
        )
        return boundaries.firstOrNull { it > elapsed }?.let { it - elapsed }
    }

    companion object {
        /** Lettering dwell (k315/k316 + before - measured burst spacing). */
        const val LETTERING_MS = 2000L

        /** Slat wipe (k317 mid-sweep appears within one capture step). */
        const val WIPE_MS = 400L

        /** Hieroglyph reveal (k319..k321 = three capture steps). */
        const val REVEAL_MS = 600L

        /** Slat pitch in frame px (k317: 6 px dark bars every 16 px). */
        const val SLAT_PITCH = 16

        /** Fraction of the wipe before the bottom-most slat starts. */
        const val SLAT_STAGGER = 0.5f

        /** Bars needed to cover the 600 px frame (one partial row). */
        fun slatCount(): Int = 600 / SLAT_PITCH + 1
    }
}

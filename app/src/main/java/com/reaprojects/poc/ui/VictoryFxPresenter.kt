package com.reaprojects.poc.ui

/**
 * S22 (T71-T75): the human duel end-of-duel flow, reproduced from the
 * original capture `2026-10-29_04-22-09.mp4` (30 fps content).
 *
 * Phases (relative to sequence start):
 *  - LETTERING: dimmed field + "HAS GANADO" lettering, ~4.6 s.
 *  - REPLAY: replay-save prompt (waits for the user's answer).
 *  - BURST: particle burst, ~1.4 s.
 *  - PRIZE: caption + card back -> flip -> "NUEVO", ~4.5 s.
 *  - WIPE: slat wipe, ~0.6 s.
 *  - VICTORY: victory screen, stays until the user taps Continuar.
 *
 * The REPLAY phase is the only one that waits for input; [answer] advances it.
 */
class VictoryFxPresenter(
    private val clock: () -> Long = { System.nanoTime() / 1_000_000L },
) {

    data class VictoryFx(val phase: Phase, val progress: Float)

    enum class Phase {
        LETTERING, REPLAY, BURST, PRIZE, WIPE, VICTORY,
    }

    private var startAt = 0L
    private var active = false
    private var replayAnswered = false
    private var replayAt = 0L

    fun start() {
        startAt = clock()
        active = true
        replayAnswered = false
        replayAt = 0L
    }

    /** Records the replay prompt answer and advances the sequence. */
    fun answer(saveReplay: Boolean) {
        if (!active) return
        if (replayAnswered) return
        replayAnswered = true
        replayAt = clock()
    }

    val replayPending: Boolean get() = active && !replayAnswered

    fun tick(): VictoryFx? {
        if (!active) return null
        val now = clock()
        val elapsed = now - startAt

        // LETTERING: ~4.6 s (until the replay prompt opens).
        if (!replayAnswered) {
            if (elapsed < LETTERING_MS) {
                return VictoryFx(Phase.LETTERING, elapsed.toFloat() / LETTERING_MS)
            }
            return VictoryFx(Phase.REPLAY, 0f)
        }

        val sinceReplay = now - replayAt
        val burstStart = 0L
        val burstEnd = BURST_MS
        val prizeStart = burstEnd
        val prizeEnd = prizeStart + PRIZE_MS
        val wipeStart = prizeEnd
        val wipeEnd = wipeStart + WIPE_MS

        return when {
            sinceReplay < burstEnd ->
                VictoryFx(Phase.BURST, sinceReplay.toFloat() / BURST_MS)
            sinceReplay < prizeEnd ->
                VictoryFx(Phase.PRIZE, (sinceReplay - prizeStart).toFloat() / PRIZE_MS)
            sinceReplay < wipeEnd ->
                VictoryFx(Phase.WIPE, (sinceReplay - wipeStart).toFloat() / WIPE_MS)
            else -> VictoryFx(Phase.VICTORY, 1f)
        }
    }

    /** True once the sequence has reached the terminal victory screen. */
    fun isVictory(): Boolean {
        val f = tick() ?: return false
        return f.phase == Phase.VICTORY
    }

    /** Ms until the next timer-driven phase boundary; null when idle/done/waiting. */
    fun dueInMs(): Long? {
        if (!active) return null
        val now = clock()
        if (!replayAnswered) {
            val elapsed = now - startAt
            if (elapsed < LETTERING_MS) return (LETTERING_MS - elapsed).coerceAtLeast(1L)
            return null // waiting for the replay answer
        }
        val sinceReplay = now - replayAt
        val boundaries = listOf(BURST_MS, BURST_MS + PRIZE_MS, BURST_MS + PRIZE_MS + WIPE_MS)
        return boundaries.firstOrNull { it > sinceReplay }?.let { it - sinceReplay }?.coerceAtLeast(1L)
    }

    companion object {
        const val LETTERING_MS = 4670L
        const val BURST_MS = 1370L
        const val PRIZE_MS = 4500L
        const val WIPE_MS = 600L

        const val SLAT_PITCH = 16
        const val SLAT_STAGGER = 0.5f
        fun slatCount(): Int = 600 / SLAT_PITCH + 1
    }
}

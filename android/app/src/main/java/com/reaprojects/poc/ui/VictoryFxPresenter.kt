package com.reaprojects.poc.ui
import com.reaprojects.poc.data.GameClock

/**
 * S22: the human duel end-of-duel flow, reproduced from the original
 * capture `2026-10-29_04-22-09.mp4` (30 fps content).
 *
 * Phases (relative to sequence start):
 *  - LETTERING: dimmed field + "HAS GANADO" lettering, 4.67 s.
 *  - REPLAY: replay-save prompt (waits for the user's answer).
 *  - BURST: particle burst, 1.37 s.
 *  - PRIZE: caption + card back -> flip -> "NUEVO", 5.60 s
 *    (measured 17.23 -> 22.83 in the capture).
 *  - WIPE: slat wipe, 0.47 s (measured 22.83 -> 23.30).
 *  - VICTORY: victory screen, 6.90 s (measured 23.50 -> 30.20).
 *  - VANISH: fade to black, 0.50 s (measured 30.20 -> 30.70).
 *  - DONE: the caller leaves the screen (the original returns to the
 *    main menu at 30.80 - no prompt, no dialog).
 *
 * The REPLAY phase is the only one that waits for input; [answer] advances it.
 */
class VictoryFxPresenter(
    private val clock: () -> Long = { GameClock.now() },
) {

    data class VictoryFx(val phase: Phase, val progress: Float)

    enum class Phase {
        LETTERING, REPLAY, BURST, PRIZE, WIPE, VICTORY, VANISH, DONE,
    }

    private var startAt = 0L
    private var active = false
    private var replayAnswered = false
    private var replayAt = 0L

    private var holdPrize = false
    private var prizeReleasedAt = -1L

    /** [holdPrize]: the reward waits for a tap once it has fully played (reference state 6). */
    fun start(holdPrize: Boolean = false) {
        startAt = clock()
        active = true
        replayAnswered = false
        replayAt = 0L
        this.holdPrize = holdPrize
        prizeReleasedAt = -1L
    }

    /** True while the finished reward is parked, waiting for the tap. */
    val prizeWaiting: Boolean
        get() = active && replayAnswered && holdPrize && prizeReleasedAt < 0 &&
            clock() - replayAt >= BURST_MS + PRIZE_HOLD_AT_MS &&
            clock() - replayAt < BURST_MS + PRIZE_HOLD_AT_MS + MAX_HOLD_MS

    fun releasePrize() {
        if (prizeWaiting) prizeReleasedAt = clock()
    }

    /** Time since the replay answer, with the parked reward's wait taken out. */
    private fun effectiveSince(now: Long): Long {
        val real = now - replayAt
        if (!holdPrize) return real
        val holdStart = BURST_MS + PRIZE_HOLD_AT_MS
        if (real < holdStart) return real
        if (prizeReleasedAt < 0) return holdStart
        return real - (prizeReleasedAt - replayAt - holdStart)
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

        // LETTERING: 4.67 s (until the replay prompt opens).
        if (!replayAnswered) {
            if (elapsed < LETTERING_MS) {
                return VictoryFx(Phase.LETTERING, elapsed.toFloat() / LETTERING_MS)
            }
            return VictoryFx(Phase.REPLAY, 0f)
        }

        val sinceReplay = effectiveSince(now)
        val prizeStart = BURST_MS
        val prizeEnd = prizeStart + PRIZE_MS
        val wipeEnd = prizeEnd + WIPE_MS
        val victoryEnd = wipeEnd + VICTORY_MS
        val vanishEnd = victoryEnd + VANISH_MS

        return when {
            sinceReplay < prizeStart ->
                VictoryFx(Phase.BURST, sinceReplay.toFloat() / BURST_MS)
            sinceReplay < prizeEnd ->
                VictoryFx(Phase.PRIZE, (sinceReplay - prizeStart).toFloat() / PRIZE_MS)
            sinceReplay < wipeEnd ->
                VictoryFx(Phase.WIPE, (sinceReplay - prizeEnd).toFloat() / WIPE_MS)
            sinceReplay < victoryEnd ->
                VictoryFx(Phase.VICTORY, (sinceReplay - wipeEnd).toFloat() / VICTORY_MS)
            sinceReplay < vanishEnd ->
                VictoryFx(Phase.VANISH, (sinceReplay - victoryEnd).toFloat() / VANISH_MS)
            else -> VictoryFx(Phase.DONE, 1f)
        }
    }

    /** True once the sequence has reached the terminal victory screen. */
    fun isVictory(): Boolean {
        val f = tick() ?: return false
        return f.phase == Phase.VICTORY
    }

    /** True once the sequence has played out and the caller must leave. */
    fun isDone(): Boolean {
        val f = tick() ?: return false
        return f.phase == Phase.DONE
    }

    /** Ms until the next timer-driven phase boundary; null when idle/waiting. */
    fun dueInMs(): Long? {
        if (!active) return null
        val now = clock()
        if (!replayAnswered) {
            val elapsed = now - startAt
            if (elapsed < LETTERING_MS) return (LETTERING_MS - elapsed).coerceAtLeast(1L)
            return null // waiting for the replay answer
        }
        if (prizeWaitingAt(now)) return null // parked on the reward until the tap
        val sinceReplay = effectiveSince(now)
        val boundaries = listOf(
            BURST_MS,
            BURST_MS + PRIZE_MS,
            BURST_MS + PRIZE_MS + WIPE_MS,
            BURST_MS + PRIZE_MS + WIPE_MS + VICTORY_MS,
            BURST_MS + PRIZE_MS + WIPE_MS + VICTORY_MS + VANISH_MS,
        )
        return boundaries.firstOrNull { it > sinceReplay }?.let { it - sinceReplay }?.coerceAtLeast(1L)
    }

    private fun prizeWaitingAt(now: Long) =
        holdPrize && prizeReleasedAt < 0 && now - replayAt >= BURST_MS + PRIZE_HOLD_AT_MS

    companion object {
        /** Reference: the reward counter reaches its end after 160 ticks of 33 ms. */
        const val PRIZE_HOLD_AT_MS = 160 * 33L
        private const val MAX_HOLD_MS = 10 * 60_000L
        const val LETTERING_MS = 4670L
        const val BURST_MS = 1370L
        const val PRIZE_MS = 5600L
        const val WIPE_MS = 470L
        const val VICTORY_MS = 6900L
        const val VANISH_MS = 500L

        /**
         * Bust face animation, measured on the capture (T-new): the bubble
         * appears 0.60 s into the victory screen and the mouth cycles
         * `bare -> m_0 -> m_1 -> m_0`, 2 frames (67 ms) per state, 267 ms
         * period, for 4.94 s (24.13 .. 29.07 in the capture).
         */
        const val TALK_DELAY_MS = 600L
        const val TALK_MS = 4940L
        const val MOUTH_STEP_MS = 67L

        /** 0 = bare bust, 1 = `win_m_0`, 2 = `win_m_1`. */
        fun mouthState(elapsedMs: Long): Int {
            val t = elapsedMs - TALK_DELAY_MS
            if (t < 0 || t >= TALK_MS) return 0
            return when ((t / MOUTH_STEP_MS).toInt() % 4) {
                1 -> 1
                2 -> 2
                3 -> 1
                else -> 0
            }
        }

        const val SLAT_PITCH = 16
        const val SLAT_STAGGER = 0.5f
        fun slatCount(): Int = 600 / SLAT_PITCH + 1
    }
}

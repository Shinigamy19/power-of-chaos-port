package com.reaprojects.poc.ui
import com.reaprojects.poc.data.GameClock

/**
 * T36 (S13.5): the pill-column flip when the turn owner changes,
 * pure Kotlin (JVM-tested by [FlipPresenterTest]).
 *
 * Ground truth (original `duel/phase/phase.txt`, L76): each phase has
 * a 360x90 flip sheet = nine 40x90 frames - `pha_b_*` plays blue ->
 * red when the turn passes to the opponent, `pha_r_*` red -> blue
 * when it returns. The static `pha_s_*` cells own the column between
 * flips; the Activity skips its static render while a flip is active
 * so the transition is not overwritten mid-play.
 */
class FlipPresenter(
    private val clock: () -> Long = { GameClock.now() },
    /** Ms per frame and frame count: Yugi plays nine pill frames; Joey/Kaiba play a 30 Hz tick timeline. */
    private val frameMs: Long = FRAME_MS,
    private val frames: Int = FRAMES,
) {

    /** One visible flip frame: sheet direction + index into the nine. */
    data class Flip(val toRed: Boolean, val frame: Int)

    private var startAt = 0L
    private var active = false
    private var toRed = false

    /** Starts the flip for a turn passing to the opponent (true) or back. */
    fun onOwnerChanged(toOpponent: Boolean) {
        startAt = clock()
        toRed = toOpponent
        active = true
    }

    fun cancel() { active = false }

    val isActive: Boolean get() = active

    fun tick(): Flip? {
        if (!active) return null
        val elapsed = clock() - startAt
        val frame = (elapsed / frameMs).toInt()
        if (frame >= frames) {
            active = false
            return null
        }
        return Flip(toRed, frame)
    }

    /** Ms until the next frame boundary; null when idle/done. */
    fun dueInMs(): Long? {
        if (!active) return null
        val elapsed = clock() - startAt
        val next = ((elapsed / frameMs) + 1) * frameMs
        return (next - elapsed).coerceAtLeast(1L)
    }

    companion object {
        /** One flip frame (360 px sheet / nine frames at the pill rate). */
        const val FRAME_MS = 40L

        /** Frames in a flip sheet (measured 360x90 / 40 px cells). */
        const val FRAMES = 9
    }
}

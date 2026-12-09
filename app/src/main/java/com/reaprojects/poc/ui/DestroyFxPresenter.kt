package com.reaprojects.poc.ui
import com.reaprojects.poc.data.GameClock


/**
 * S15.4/T48: destruction that does NOT come from a battle (Dark Hole, an
 * effect that removes a monster). The battle timeline only animates a
 * destroyed monster when the same batch carries damage for its side, so an
 * effect removal used to show nothing at all.
 *
 * The animation is the shipped 7-frame explosion (`duel/effect/expl1..7`) at
 * the measured cadence of [BattleFxPresenter.EXPL_FRAME_MS] - the very
 * sequence T32 measured for battle destruction, which is the same
 * `explosion.txt` layer stack. One timeline per destroyed zone, so a
 * multi-target removal (Dark Hole) explodes every zone.
 *
 * PENDING MEASUREMENT: the `break.txt` layer (`shine.bmp`, the white break
 * flash) is NOT drawn here - its placement and duration were never captured
 * from the original; this class only claims the explosion.
 */
class DestroyFxPresenter(
    private val clock: () -> Long = { GameClock.now() },
) {

    /** One zone's explosion, [frame] in 0 until [FRAMES]. */
    data class Fx(val side: Int, val zone: Int, val frame: Int)

    private data class Timeline(val side: Int, val zone: Int, val startAt: Long)

    private val timelines = mutableListOf<Timeline>()

    val active: Boolean get() = timelines.isNotEmpty()

    /** Arms one explosion on [zone] of [side] (player 0/1) starting now. */
    fun onDestroyed(side: Int, zone: Int) {
        if (zone < 0 || side !in 0..1) return
        // A repeated event for the SAME zone restarts that zone only, never
        // stacks two explosions on top of each other (same rule as the flip).
        timelines.removeAll { it.side == side && it.zone == zone }
        timelines.add(Timeline(side, zone, clock()))
    }

    /** Current frames; finished timelines are dropped. */
    fun frames(): List<Fx> {
        val now = clock()
        timelines.removeAll { now - it.startAt >= FRAMES * FRAME_MS }
        return timelines.map { timeline ->
            val frame = ((now - timeline.startAt) / FRAME_MS).toInt().coerceIn(0, FRAMES - 1)
            Fx(timeline.side, timeline.zone, frame)
        }
    }

    /** Ms until the next frame boundary (ticker); null when idle. */
    fun dueInMs(): Long? {
        val now = clock()
        timelines.removeAll { now - it.startAt >= FRAMES * FRAME_MS }
        if (timelines.isEmpty()) return null
        val next = timelines.minOf { timeline ->
            val frame = ((now - timeline.startAt) / FRAME_MS).toInt()
            timeline.startAt + FRAME_MS * (frame + 1)
        }
        return (next - now).coerceAtLeast(0L)
    }

    fun cancel() {
        timelines.clear()
    }

    companion object {
        /** Measured in T32 (S13.1): 7 frames, 60 ms each. */
        const val FRAME_MS = BattleFxPresenter.EXPL_FRAME_MS
        const val FRAMES = BattleFxPresenter.EXPL_FRAMES
    }
}

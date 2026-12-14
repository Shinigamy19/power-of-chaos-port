package com.reaprojects.poc.ui
import com.reaprojects.poc.data.GameClock


/**
 * S15.4/T48: destruction that does NOT come from a battle (Dark Hole, an
 * effect that removes a monster). The battle timeline only animates a
 * destroyed monster when the same batch carries damage for its side, so an
 * effect removal used to show nothing at all.
 *
 * The animation is the reference's break effect ([BreakFx]): five shines and the card
 * shattering over 16 native ticks. One timeline per destroyed zone, so a multi-target
 * removal (Dark Hole) breaks every zone.
 */
class DestroyFxPresenter(
    private val clock: () -> Long = { GameClock.now() },
) {

    /** One zone's break, [frame] in 0 until [FRAMES]; the original's counter is `frame * 16`. */
    data class Fx(val side: Int, val zone: Int, val frame: Int, val cardId: Int = 0, val defense: Boolean = false) {
        val counter: Int get() = frame * 16
    }

    private data class Timeline(val side: Int, val zone: Int, val startAt: Long, val cardId: Int, val defense: Boolean)

    private val timelines = mutableListOf<Timeline>()

    val active: Boolean get() = timelines.isNotEmpty()

    /** Arms one explosion on [zone] of [side] (player 0/1) starting now. */
    fun onDestroyed(side: Int, zone: Int, cardId: Int = 0, defense: Boolean = false) {
        if (zone < 0 || side !in 0..1) return
        // A repeated event for the SAME zone restarts that zone only, never
        // stacks two explosions on top of each other (same rule as the flip).
        timelines.removeAll { it.side == side && it.zone == zone }
        timelines.add(Timeline(side, zone, clock(), cardId, defense))
    }

    /** Current frames; finished timelines are dropped. */
    fun frames(): List<Fx> {
        val now = clock()
        timelines.removeAll { now - it.startAt >= FRAMES * FRAME_MS }
        return timelines.map { timeline ->
            val frame = ((now - timeline.startAt) / FRAME_MS).toInt().coerceIn(0, FRAMES - 1)
            Fx(timeline.side, timeline.zone, frame, timeline.cardId, timeline.defense)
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
        /** The reference's break effect: counter +16 per native tick, 16 ticks. */
        const val FRAME_MS = 33L
        const val FRAMES = BreakFx.TICKS
    }
}

package com.reaprojects.poc.ui

/**
 * Timeline of the opponent's pre-duel speech, measured off the original's
 * footage (`2026-11-12_01-06-20.mp4`, silent, 60 fps; the scene starts at
 * 3.6 s):
 *  - ONE of the three speeches is shown, picked at random (the old port
 *    cycled all three on taps);
 *  - the bust slides in from the right edge in ~0.4 s, the bubble pops a
 *    beat later;
 *  - the yellow burst rays (`start_1`) blink 0.133 s on / 0.133 s off from
 *    5.2 s into the scene until the scene ends, ~7.4 s in, when blinds
 *    dissolve it into the janken screen.
 */
object StartTimeline {
    const val SLIDE_MS = 400L
    const val BUBBLE_AT_MS = 700L
    const val RAYS_FROM_MS = 5200L
    const val RAY_HALF_PERIOD_MS = 133L
    const val TOTAL_MS = 7400L

    /** Distance the bust travels in from the right edge, in frame pixels. */
    const val SLIDE_TRAVEL = 600f

    /** Which speech (0..2) the dice picked. */
    fun pickLine(bound: Int = StartFrame.LINE_COUNT, next: (Int) -> Int = { java.util.Random().nextInt(it) }): Int =
        next(bound).coerceIn(0, StartFrame.LINE_COUNT - 1)

    /** Rays lit at [ms] since the scene began? */
    fun raysOn(ms: Long): Boolean {
        if (ms < RAYS_FROM_MS) return false
        return ((ms - RAYS_FROM_MS) / RAY_HALF_PERIOD_MS) % 2 == 0L
    }
}

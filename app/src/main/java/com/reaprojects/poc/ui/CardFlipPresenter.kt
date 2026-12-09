package com.reaprojects.poc.ui
import com.reaprojects.poc.data.GameClock

/**
 * T53 (S16): the card flip, measured from the original.
 *
 * Ground truth (original capture `og/demo_b.mkv`, opponent monster zone 4,
 * frames 1461..1469 = 48.700..48.967 s at 30 fps): a face-down monster revealed
 * by an attack collapses to nothing and unfolds again, with the card's BOTTOM
 * edge pinned and its top edge travelling down and back up.  The silhouette was
 * measured against the same zone's marble in a card-free frame, so the numbers
 * are the card itself and not the painted field:
 *
 * ```
 * frame  top row  bottom row  height   height / 62
 *  1461     10        71        62        1.000   (last full frame)
 *  1462     12        71        60        0.968
 *  1463     17        71        55        0.887
 *  1464     25        71        47        0.758
 *  1465      -         -         0        0.000   (midpoint)
 *  1466     25        71        47        0.758
 *  1467     17        71        55        0.887
 *  1468     12        71        60        0.968
 *  1469     10        71        62        1.000   (first full frame)
 * ```
 *
 * So the flip is EIGHT 1/30 s frames long (267 ms), the curve is symmetric, and
 * the visible height is a bottom-anchored vertical squash: the card does not
 * rotate in the plane and does not shrink in width.  The capture dropped the
 * exact centre frame (the card's own ink measured 0.02 of the crop there - only
 * its cast shadow remained), so the centre sample is 0 by construction.
 *
 * [HEIGHT] is the measured curve itself, not a fitted formula, and [tick]
 * interpolates it linearly: the port reproduces the original's silhouette
 * sample for sample instead of approximating it.
 */
class CardFlipPresenter(
    private val clock: () -> Long = { GameClock.now() },
) {

    /**
     * One card mid-flip. [height] is the visible height factor anchored at the
     * card's BOTTOM edge (1 = full card, 0 = a hairline); [front] says which
     * face is showing, switching at the midpoint.
     */
    data class Flip(
        val player: Int,
        val zone: Int,
        val height: Float,
        val front: Boolean,
    )

    private data class Run(
        val player: Int,
        val zone: Int,
        val toFront: Boolean,
        val startAt: Long,
    )

    private val runs = ArrayList<Run>()

    /**
     * Starts the flip of one zone. A second call for the same zone replaces the
     * running one, so a state publish that lands mid-flip cannot stack.
     */
    fun onFlip(player: Int, zone: Int, toFaceUp: Boolean) {
        runs.removeAll { it.player == player && it.zone == zone }
        runs.add(Run(player, zone, toFaceUp, clock()))
    }

    fun cancel() {
        runs.clear()
    }

    val isActive: Boolean get() = runs.isNotEmpty()

    /** Every running flip, already sampled; finished runs are dropped. */
    fun tick(): List<Flip> {
        if (runs.isEmpty()) return emptyList()
        val now = clock()
        runs.removeAll { now - it.startAt >= DURATION_MS }
        return runs.map { run ->
            val frames = (now - run.startAt).toFloat() / FRAME_MS
            Flip(
                player = run.player,
                zone = run.zone,
                height = heightAt(frames),
                front = if (run.toFront) frames >= MID_FRAMES else frames < MID_FRAMES,
            )
        }
    }

    /** Ms until the next frame boundary of any running flip; null when idle. */
    fun dueInMs(): Long? {
        if (runs.isEmpty()) return null
        val now = clock()
        var best = Long.MAX_VALUE
        for (run in runs) {
            val elapsed = now - run.startAt
            val nextBoundary = (((elapsed / FRAME_MS) + 1f) * FRAME_MS).toLong()
            val wait = (nextBoundary - elapsed).coerceAtLeast(1L)
            if (wait < best) best = wait
        }
        return best
    }

    companion object {
        /** Measured frame rate of the original during animation. */
        const val FPS = 30f

        /** One frame of the original's animation clock. */
        const val FRAME_MS = 1000f / FPS

        /** Measured: eight frames from full card to full card. */
        const val FRAMES = 8

        /** The mid-point, where the face changes. */
        const val MID_FRAMES = FRAMES / 2f

        /** Whole animation, 8 x 33.33 ms = 267 ms. */
        const val DURATION_MS = 267L

        /**
         * Visible height factor per frame, 0..8, measured off the original
         * capture (see the class comment). Index [FRAMES] is the first full
         * frame after the flip.
         */
        val HEIGHT = floatArrayOf(
            1.000f, 0.968f, 0.887f, 0.758f, 0.000f,
            0.758f, 0.887f, 0.968f, 1.000f,
        )

        /** Linear interpolation of [HEIGHT] over [frames] in 0..[FRAMES]. */
        fun heightAt(frames: Float): Float {
            val f = frames.coerceIn(0f, FRAMES.toFloat())
            val lo = f.toInt().coerceAtMost(FRAMES - 1)
            val t = f - lo
            return HEIGHT[lo] + (HEIGHT[lo + 1] - HEIGHT[lo]) * t
        }
    }
}

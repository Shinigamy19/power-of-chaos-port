package com.reaprojects.poc.ui
import com.reaprojects.poc.data.GameClock

/**
 * T34 (S13.3): the original's turn-change banner and the full-screen
 * blue flash transition, pure Kotlin (JVM-tested by [TurnBannerPresenterTest]).
 *
 * ## Ground truth (original capture series `k093..k101`, L71/L73)
 *
 * On every turn change the original drops a centered bitmap wordmark
 * "TURNO DEL SIGUIENTE JUGADOR" over the field (measured anchor below)
 * whose glyph body CYCLES through a fixed palette, one step per ~frame
 * at 30fps: cyan (4,165,253) -> red (252,102,66) -> yellow
 * (239,221,113) -> cyan. Measured from the glyph cores at 400-frame
 * percentile brightness so the marble field does not pollute the mean.
 *
 * Separately (capture `s084`) a full-width speed band of solid blue
 * (62,62,255) with white diagonal streaks flashes across the screen as
 * a turn/scene transition. Measured: spans the full frame width, ~240
 * px tall centered on the 600-px frame.
 *
 * The wordmark ships no dedicated asset in the pack (verified: no
 * turn/next/player bitmap under any `duel/` or shared chrome dir) - the
 * original renders it from a runtime glyph run. The port reproduces it
 * with a drawn wordmark and the measured palette; the flash is a drawn
 * gradient band (no shipped asset).
 *
 * One timeline, two entry points:
 * - [onTurnChanged]: the banner dwell with its color cycle.
 * - [flash]: the transition band, independent of the banner.
 */
class TurnBannerPresenter(
    private val clock: () -> Long = { GameClock.now() },
) {

    /** One visible frame of the turn banner: cycle step + progress. */
    data class Banner(
        /** Palette index 0..[PALETTE].size-1 for this frame. */
        val colorIndex: Int,
        /** Interpolated ARGB of the glyph body at this frame. */
        val color: Int,
        /** 0..1 dwell progress (banner fades near the end). */
        val progress: Float,
    )

    /** One visible frame of the blue transition flash. */
    data class Flash(
        /** 0..1 sweep progress across the band. */
        val progress: Float,
        val color: Int,
    )

    private var bannerStartAt = 0L
    private var bannerActive = false
    private var flashStartAt = 0L
    private var flashActive = false

    /** Starts the banner dwell with the color cycle. */
    fun onTurnChanged() {
        bannerStartAt = clock()
        bannerActive = true
    }

    /** Starts the blue transition flash (independent of the banner). */
    fun flash() {
        flashStartAt = clock()
        flashActive = true
    }

    fun cancel() {
        bannerActive = false
        flashActive = false
    }

    fun bannerTick(): Banner? {
        if (!bannerActive) return null
        val elapsed = clock() - bannerStartAt
        if (elapsed >= BANNER_MS) {
            bannerActive = false
            return null
        }
        val step = elapsed / CYCLE_STEP_MS
        val colorIndex = (step % PALETTE.size).toInt()
        // Hold each palette color for the first HOLD_MS of its step,
        // then roll toward the next - so a frame sampled at the step
        // boundary shows the pure measured color (the original steps
        // per frame at 30fps, which reads as a hold-then-roll).
        val intoStep = (elapsed % CYCLE_STEP_MS).toFloat() / CYCLE_STEP_MS
        val roll = ((intoStep - HOLD_FRACTION) / (1f - HOLD_FRACTION)).coerceIn(0f, 1f)
        val nextIndex = (colorIndex + 1) % PALETTE.size
        val color = lerpColor(PALETTE[colorIndex], PALETTE[nextIndex], roll)
        val progress = elapsed.toFloat() / BANNER_MS
        return Banner(colorIndex, color, progress)
    }

    fun flashTick(): Flash? {
        if (!flashActive) return null
        val elapsed = clock() - flashStartAt
        if (elapsed >= FLASH_MS) {
            flashActive = false
            return null
        }
        return Flash(elapsed.toFloat() / FLASH_MS, FLASH_BLUE)
    }

    /** Ms until the next banner/flash boundary (Activity ticker); null when idle. */
    fun dueInMs(): Long? {
        val bounds = mutableListOf<Long>()
        if (bannerActive) {
            val intoBanner = clock() - bannerStartAt
            val nextCycle = ((intoBanner / CYCLE_STEP_MS) + 1) * CYCLE_STEP_MS
            bounds += minOf(nextCycle, BANNER_MS) - intoBanner
        }
        if (flashActive) bounds += FLASH_MS - (clock() - flashStartAt)
        return bounds.filter { it > 0 }.minOfOrNull { it }
    }

    companion object {
        /** Banner dwell: the original's `turn_change.wav` is 1.947 s / 58 frames
         *  (duel-parity.md L17), so 1.5 s cut the wordmark before the cue ended. */
        const val BANNER_MS = 1900L

        /** One palette step (measured ~1 frame at 30fps). */
        const val CYCLE_STEP_MS = 90L

        /** Fraction of a step holding the pure color before rolling. */
        const val HOLD_FRACTION = 0.45f

        /** Transition flash sweep inside the 1.947 s cue (shorter than the banner). */
        const val FLASH_MS = 1200L

        /** Measured glyph-body palette, cyan -> red -> yellow (ARGB). */
        val PALETTE = intArrayOf(
            0xFF04A5FD.toInt(),
            0xFFFC6642.toInt(),
            0xFFEFDD71.toInt(),
        )

        /** Measured solid blue of the transition band (s084). */
        val FLASH_BLUE = 0xFF3E3EFF.toInt()

        private fun argb(c: Int): IntArray = intArrayOf(
            (c shr 16) and 0xFF, (c shr 8) and 0xFF, c and 0xFF,
        )

        private fun lerpColor(a: Int, b: Int, t: Float): Int {
            val k = t.coerceIn(0f, 1f)
            val aa = argb(a); val bb = argb(b)
            val r = aa[0] + ((bb[0] - aa[0]) * k).toInt()
            val g = aa[1] + ((bb[1] - aa[1]) * k).toInt()
            val bl = aa[2] + ((bb[2] - aa[2]) * k).toInt()
            return (0xFF shl 24) or (r shl 16) or (g shl 8) or bl
        }
    }
}

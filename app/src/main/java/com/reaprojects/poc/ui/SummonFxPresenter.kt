package com.reaprojects.poc.ui

/**
 * T45 (S15.1): normal-summon effect of the original, pure Kotlin
 * (JVM-tested by [SummonFxPresenterTest]).
 *
 * Decoded from the shipped `Yugi_Pc.exe` (L82,
 * `odd/analysis/duel-effects-re.md`) instead of estimated from pixels:
 *
 * - update `0x438c40`: the instance keeps a counter at `[this+0x10]`,
 *   starts it at 0, adds 8 every frame and stays alive while it is
 *   `<= 0x100` (256). That is [TOTAL_FRAMES] = 33 frames.
 * - draw `0x4392d0`: returns immediately once the counter exceeds 64,
 *   so only [DRAW_FRAMES] = 9 frames render. Both width and height are
 *   `(counter + 64)` in 16.8 fixed point, pushed twice: a square that
 *   grows from [SIZE_BASE] to 128 px in [SIZE_STEP] steps.
 * - the counter/8 relationship makes the drawn window 264 ms at the
 *   original's 30 fps, which is the window measured from the capture
 *   corpus (`rival1.mkv`, shine burst growing t=0.70 s to t=0.97 s).
 *
 * S14.7: the original animates rival actions only, so [onSummon] with
 * [PLAYER] never produces a frame.
 */
class SummonFxPresenter(
    private val clock: () -> Long = { System.nanoTime() / 1_000_000L },
) {

    /** One rendered frame of the summon shine; null when not drawing. */
    data class Fx(
        val player: Int,
        val zone: Int,
        /** 0-based draw frame, `0..DRAW_FRAMES-1`. */
        val frame: Int,
        /** Square size in the original's 800x600 field pixels. */
        val size: Float,
        /** `eff_rainbow` + `eff_star0/1_y` layer stack, present every frame. */
        val shine: Boolean,
    )

    private var startAt = 0L
    private var active = false
    private var player = RIVAL
    private var zone = 0

    /** Starts the shine for a summon of [player] into [zone]. */
    fun onSummon(player: Int, zone: Int) {
        if (player != RIVAL) {
            // S14.7: only the rival's summons are animated.
            active = false
            return
        }
        this.player = player
        this.zone = zone
        startAt = clock()
        active = true
    }

    /** A rejected summon must not leave a shine parked on the field. */
    fun cancel() {
        active = false
    }

    fun tick(): Fx? {
        if (!active) return null
        val elapsed = clock() - startAt
        if (elapsed >= FRAME_MS * TOTAL_FRAMES) {
            active = false
            return null
        }
        val frame = (elapsed / FRAME_MS).toInt()
        if (frame >= DRAW_FRAMES) return null
        return Fx(
            player = player,
            zone = zone,
            frame = frame,
            size = SIZE_BASE + frame * SIZE_STEP,
            shine = true,
        )
    }

    /** Ms until the next frame boundary (for the Activity ticker); null when idle. */
    fun dueInMs(): Long? {
        if (!active) return null
        val elapsed = clock() - startAt
        val end = FRAME_MS * TOTAL_FRAMES
        if (elapsed >= end) {
            active = false
            return null
        }
        val next = minOf((elapsed / FRAME_MS + 1) * FRAME_MS, end)
        return next - elapsed
    }

    companion object {
        const val PLAYER = 0
        const val RIVAL = 1

        /** The original runs these effects at 30 fps. */
        const val FRAME_MS = 33L
        /** Counter 0..256 in steps of 8: the instance's whole lifetime. */
        const val TOTAL_FRAMES = 33
        /** Counter 0..64 in steps of 8: the frames that actually render. */
        const val DRAW_FRAMES = 9
        /** `(counter + 64)`: first drawn square. */
        const val SIZE_BASE = 64f
        /** `+8` per frame, from the counter step. */
        const val SIZE_STEP = 8f
    }
}

package com.reaprojects.poc.ui

/**
 * T11c/S11.2: the original flashes its phase banner art on every phase
 * CHANGE (~1.5 s, hidden afterwards - the timer lives in the Activity).
 * Assets: `duel/phase_name/e_<code>_<b|r>.bmp`, one bitmap per phase
 * (216..306 px wide), blue for the player's turn / red for the
 * opponent's - the `b`/`r` split is documented by the original's own
 * `phase_name.txt` comments (フェイズネーム（自分）= blue self /
 * フェイズネーム（相手）= red opponent).
 *
 * T54/S17 - the banner is BLITTED AT ITS NATIVE SIZE, CENTRED at
 * [CENTER_X]/[CENTER_Y] on the 800x600 frame, and its pure-green matte is
 * chroma-keyed. Measured from four independent captures (demo_b f1412,
 * rival1 f480, intro1 f219, summonA f316): the settled box is
 * x 393..656 / y 278..320 - exactly the 264x44 `e_ba_b.bmp` sprite - so
 * the centre is (524.5, 299.5) for every phase, NOT the frame centre and
 * NOT the left third the port used to draw it in.
 */
object PhaseBannerPresenter {

    /** Measured banner centre on the 800x600 frame (four captures). */
    const val CENTER_X = 525f
    const val CENTER_Y = 300f

    /**
     * Placement box for the ImageView. Wide/tall enough for the widest
     * sprite (`e_st_*`, 306x49) plus the two-copy entrance spread, so the
     * art is never clipped. `ScaleType.CENTER` keeps the sprite at its
     * native pixel size inside it - `FIT_CENTER` would magnify a 264x44
     * sprite to fill the box.
     */
    const val BOX_WIDTH = 460f
    const val BOX_HEIGHT = 120f

    /** Dwell of the whole banner, as before T54 (hidden by the Activity). */
    const val SHOW_MS = 1500L

    /**
     * `phase_name.txt` labels `e_ba_<b|r>1..7` バトルきらり ("battle
     * sparkle"): an EIGHT-frame brightness pulse shipped ONLY for Battle
     * Phase (no other phase has numbered frames). The capture pulses on the
     * same cadence - demo_b holds each level for two 30 Hz frames
     * (f1408..f1421 mean red 105.4 / 110.4 / 115.6 / 121.8 / 115.0 /
     * 110.6 / 105.4, then f1422 snaps back to 89.0 = frame 0 again).
     */
    const val SHIMMER_STEPS = 8
    const val SHIMMER_STEP_FRAMES = 2
    const val FRAME_MS = 1000f / 30f

    /** Phase whose banner carries the shipped sparkle frames. */
    private const val SHIMMER_PHASE = "battle"

    data class BannerState(val show: Boolean, val asset: String?) {
        companion object {
            val HIDDEN = BannerState(show = false, asset = null)
        }
    }

    /** One tick of the banner: which sprite to blit, and whether to blit. */
    data class BannerFrame(val asset: String, val visible: Boolean) {
        companion object {
            val HIDDEN = BannerFrame(asset = "", visible = false)
        }
    }

    /** Banner asset for [phase] (draw/standby/main1/battle/main2/end). */
    fun bannerAsset(phase: String, playerTurn: Boolean): String {
        val code = DuelFrame.PHASE_CODES[phase] ?: return ""
        return "duel/phase_name/e_${code}_${if (playerTurn) "b" else "r"}"
    }

    /** Only Battle Phase ships the numbered sparkle frames. */
    fun showsShimmer(phase: String): Boolean = phase == SHIMMER_PHASE

    /**
     * Sprite for [step] of the banner's life: step 0 is the plain
     * `e_<code>_<b|r>` art, 1..7 are the shipped `...1`..`...7` sparkle
     * frames (Battle Phase only; every other phase stays on step 0).
     */
    fun shimmerAsset(phase: String, playerTurn: Boolean, step: Int): String {
        val base = bannerAsset(phase, playerTurn)
        if (base.isEmpty() || !showsShimmer(phase)) return base
        val index = Math.floorMod(step, SHIMMER_STEPS)
        return if (index == 0) base else "$base$index"
    }

    /** Sparkle step [elapsedMs] into the banner (two 30 Hz frames each). */
    fun stepAt(elapsedMs: Long): Int =
        (elapsedMs / (SHIMMER_STEP_FRAMES * FRAME_MS)).toInt().coerceAtLeast(0)

    /** Sprite to blit [elapsedMs] after the banner appeared. */
    fun frame(elapsedMs: Long, phase: String, playerTurn: Boolean): BannerFrame {
        if (elapsedMs < 0L || elapsedMs >= SHOW_MS) return BannerFrame.HIDDEN
        val asset = shimmerAsset(phase, playerTurn, stepAt(elapsedMs))
        return if (asset.isEmpty()) BannerFrame.HIDDEN else BannerFrame(asset, true)
    }

    /**
     * True only when [phase] differs from [prevPhase] - the event that owns
     * the banner. The engine republishes the same phase after many actions
     * (summons, windows, audio steps); those are NOT phase changes and must
     * not restart or cut short the banner the original keeps on screen for
     * its whole measured dwell. [prevPhase] == null is the first publish and
     * is not a change either.
     */
    fun isPhaseChange(prevPhase: String?, phase: String): Boolean =
        prevPhase != null && prevPhase != phase

    /**
     * [prevPhase] == null means "no previous state" (first publish): no
     * banner, the duel-start art is out of T11c scope.
     */
    fun onState(prevPhase: String?, phase: String, playerTurn: Boolean): BannerState {
        if (prevPhase == null || prevPhase == phase) return BannerState.HIDDEN
        val asset = bannerAsset(phase, playerTurn)
        return if (asset.isEmpty()) BannerState.HIDDEN else BannerState(true, asset)
    }
}

package com.reaprojects.poc.ui

/**
 * T11c/S11.2: the original flashes its phase banner art on every phase
 * CHANGE (~1.5 s, hidden afterwards - the timer lives in the Activity).
 * Assets: `duel/phase_name/e_<code>_<b|r>.bmp`, one bitmap per phase
 * (239..306 px wide), blue for the player's turn / red for the
 * opponent's - the `b`/`r` split is documented by the original's own
 * `phase_name.txt` comments (自 = blue own / 敵 = red enemy).
 */
object PhaseBannerPresenter {

    data class BannerState(val show: Boolean, val asset: String?) {
        companion object {
            val HIDDEN = BannerState(show = false, asset = null)
        }
    }

    /** Banner asset for [phase] (draw/standby/main1/battle/main2/end). */
    fun bannerAsset(phase: String, playerTurn: Boolean): String {
        val code = DuelFrame.PHASE_CODES[phase] ?: return ""
        return "duel/phase_name/e_${code}_${if (playerTurn) "b" else "r"}"
    }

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

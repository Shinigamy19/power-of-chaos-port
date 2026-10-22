package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * T11c/S11.2: on every phase CHANGE the original flashes its phase
 * banner art (`duel/phase_name/e_<code>_<b|r>.bmp`, blue for the player's
 * turn / red for the opponent's - the `b`/`r` semantics come from
 * phase_name.txt comments: 自=blue own, 敌=red enemy) for ~1.5 s.
 */
class PhaseBannerPresenterTest {

    @Test
    fun `each phase maps to its original banner asset code`() {
        assertEquals("duel/phase_name/e_dr_b", PhaseBannerPresenter.bannerAsset("draw", playerTurn = true))
        assertEquals("duel/phase_name/e_st_b", PhaseBannerPresenter.bannerAsset("standby", playerTurn = true))
        assertEquals("duel/phase_name/e_m1_b", PhaseBannerPresenter.bannerAsset("main1", playerTurn = true))
        assertEquals("duel/phase_name/e_ba_b", PhaseBannerPresenter.bannerAsset("battle", playerTurn = true))
        assertEquals("duel/phase_name/e_m2_b", PhaseBannerPresenter.bannerAsset("main2", playerTurn = true))
        assertEquals("duel/phase_name/e_en_b", PhaseBannerPresenter.bannerAsset("end", playerTurn = true))
    }

    @Test
    fun `opponent turn banners use the red variant`() {
        assertEquals("duel/phase_name/e_dr_r", PhaseBannerPresenter.bannerAsset("draw", playerTurn = false))
        assertEquals("duel/phase_name/e_ba_r", PhaseBannerPresenter.bannerAsset("battle", playerTurn = false))
    }

    @Test
    fun `phase change shows the banner and same phase hides it`() {
        val shown = PhaseBannerPresenter.onState(prevPhase = "draw", phase = "standby", playerTurn = true)
        assertTrue(shown.show)
        assertEquals("duel/phase_name/e_st_b", shown.asset)

        val unchanged = PhaseBannerPresenter.onState(prevPhase = "standby", phase = "standby", playerTurn = true)
        assertFalse(unchanged.show)
    }

    @Test
    fun `first published state does not flash a banner`() {
        // prevPhase == null means "no previous state": the duel start art
        // (duel/effect/duel_start) is out of T11c scope, so no phase banner.
        assertFalse(PhaseBannerPresenter.onState(prevPhase = null, phase = "draw", playerTurn = true).show)
    }

    @Test
    fun `turn handoff also re-flashes the phase banner in red`() {
        // The AI's draw phase after the player ends the turn changes both
        // the seat and the phase; the banner must show (red variant).
        val shown = PhaseBannerPresenter.onState(prevPhase = "end", phase = "draw", playerTurn = false)
        assertTrue(shown.show)
        assertEquals("duel/phase_name/e_dr_r", shown.asset)
    }
}

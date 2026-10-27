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

    // ---- T54/S17: measured anchor, native size, Battle Phase sparkle ----

    @Test
    fun `banner anchor reproduces the measured settled box of e_ba_b`() {
        // The capture puts the 264x44 Battle Phase sprite at x 393..656 /
        // y 278..320 on the 800x600 frame (demo_b f1412, rival1 f480,
        // intro1 f219, summonA f316). Centring the sprite on the anchor
        // must land exactly there.
        val left = PhaseBannerPresenter.CENTER_X - 264f / 2f
        val top = PhaseBannerPresenter.CENTER_Y - 44f / 2f
        assertEquals(393f, left, 0.01f)
        assertEquals(278f, top, 0.01f)
    }

    @Test
    fun `placement box holds the widest banner sprite without clipping`() {
        // e_st_<b|r> is 306x49, the widest/tallest phase art; the box must
        // contain it so ScaleType.CENTER never crops it.
        assertTrue(PhaseBannerPresenter.BOX_WIDTH >= 306f)
        assertTrue(PhaseBannerPresenter.BOX_HEIGHT >= 49f)
    }

    @Test
    fun `only battle phase ships the sparkle frames`() {
        assertTrue(PhaseBannerPresenter.showsShimmer("battle"))
        for (phase in listOf("draw", "standby", "main1", "main2", "end")) {
            assertFalse(phase, PhaseBannerPresenter.showsShimmer(phase))
        }
    }

    @Test
    fun `battle sparkle walks the eight shipped frames and wraps`() {
        val base = "duel/phase_name/e_ba_b"
        assertEquals(base, PhaseBannerPresenter.shimmerAsset("battle", playerTurn = true, step = 0))
        for (i in 1..7) {
            assertEquals("$base$i", PhaseBannerPresenter.shimmerAsset("battle", playerTurn = true, step = i))
        }
        assertEquals(base, PhaseBannerPresenter.shimmerAsset("battle", playerTurn = true, step = 8))
        assertEquals("${base}3", PhaseBannerPresenter.shimmerAsset("battle", playerTurn = true, step = 11))
        assertEquals("duel/phase_name/e_ba_r4", PhaseBannerPresenter.shimmerAsset("battle", playerTurn = false, step = 4))
    }

    @Test
    fun `non battle phases never leave their single frame`() {
        assertEquals(
            "duel/phase_name/e_st_b",
            PhaseBannerPresenter.shimmerAsset("standby", playerTurn = true, step = 5),
        )
        assertEquals(
            "duel/phase_name/e_m2_r",
            PhaseBannerPresenter.shimmerAsset("main2", playerTurn = false, step = 99),
        )
    }

    @Test
    fun `sparkle step advances every two 30 Hz frames`() {
        // Measured: demo_b holds each of the eight levels for exactly two
        // frames (f1408..f1421), i.e. 66.6 ms per step.
        assertEquals(0, PhaseBannerPresenter.stepAt(0L))
        assertEquals(0, PhaseBannerPresenter.stepAt(66L))
        assertEquals(1, PhaseBannerPresenter.stepAt(67L))
        assertEquals(1, PhaseBannerPresenter.stepAt(133L))
        assertEquals(2, PhaseBannerPresenter.stepAt(134L))
        assertEquals(7, PhaseBannerPresenter.stepAt(533L))
        assertEquals(8, PhaseBannerPresenter.stepAt(534L))
    }

    @Test
    fun `frame hides at the end of the dwell and clamps the sparkle step`() {
        assertTrue(PhaseBannerPresenter.frame(0L, "battle", playerTurn = true).visible)
        assertEquals(
            "duel/phase_name/e_ba_b1",
            PhaseBannerPresenter.frame(67L, "battle", playerTurn = true).asset,
        )
        assertTrue(PhaseBannerPresenter.frame(PhaseBannerPresenter.SHOW_MS - 1, "battle", playerTurn = true).visible)
        assertFalse(PhaseBannerPresenter.frame(PhaseBannerPresenter.SHOW_MS, "battle", playerTurn = true).visible)
        assertFalse(PhaseBannerPresenter.frame(-1L, "battle", playerTurn = true).visible)
    }

    @Test
    fun `only a real phase change owns the banner`() {
        // A same-phase republish (summon, window, audio step) must not
        // restart or cut short the running banner; the first publish has no
        // banner at all.
        assertTrue(PhaseBannerPresenter.isPhaseChange("main1", "battle"))
        assertTrue(PhaseBannerPresenter.isPhaseChange("end", "draw"))
        assertFalse(PhaseBannerPresenter.isPhaseChange("battle", "battle"))
        assertFalse(PhaseBannerPresenter.isPhaseChange(null, "draw"))
    }
}

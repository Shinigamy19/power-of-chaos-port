package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Per-game chrome mappings (S11.1/S11.6/T12): the RPS "Selecciona tu
 * mano" header ships as LITERAL Spanish art in all three packs.
 *
 * T12 evidence (bundle `janken/` folders, decoded visually + CP932
 * `janken.txt` comments):
 * - yugi/joey: `bg_mid_m2_s.bmp` (400x100) is a header strip with the
 *   Spanish text baked in (the `_e` twin reads "select your hand").
 * - kaiba ships no `_s` mid strip (only English `bg_mid_m2_e`), but its
 *   extension block adds `jya_select2{e,f,g,i,s}.png` — `janken.txt`
 *   maps `jya_select2?.yga // SELECT YOUR HAND`, and the `_s` PNG
 *   (351x50, transparent) reads "Selecciona tu mano".
 */
class GamesChromeTest {

    @Test
    fun `RPS header art is the literal Spanish select-hand strip per game`() {
        assertEquals("janken/bg_mid_m2_s", Games.rpsHeader("yugi"))
        assertEquals("janken/jya_select2s", Games.rpsHeader("kaiba"))
        assertEquals("janken/bg_mid_m2_s", Games.rpsHeader("joey"))
    }
}

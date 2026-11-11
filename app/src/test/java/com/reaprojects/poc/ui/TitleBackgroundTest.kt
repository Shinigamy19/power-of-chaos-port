package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * Pins which title picture each game draws, from a measurement and not from
 * the file names.
 *
 * Yugi ships three nearly identical title pictures. `title.txt` labels
 * `TITLE2e.bmp` as the Shonen Jump promotional edition and `TITLE2g.bmp` as the
 * retail one. The installed original was captured through the GDI hook
 * (`tools/parity`, `drive.py shot`) and its logo strip (frame 230,20 240x70)
 * matches `title2g.bmp` EXACTLY (mean delta 0.00, 0% of pixels over the
 * threshold) and `title2e.bmp` by 18.75 / 21.7%: only `title2e` carries the
 * "SHONEN JUMP'S" caption. `title2f.bmp` and `title2g.bmp` are byte-identical.
 */
class TitleBackgroundTest {

    @Test
    fun `yugi draws the retail title, not the Shonen Jump edition`() {
        assertEquals("title/title2g", TitleActivity.TITLE_BACKGROUND["yugi"])
        assertFalse(TitleActivity.TITLE_BACKGROUND["yugi"]!!.endsWith("title2e"))
    }

    @Test
    fun `kaiba and joey keep their title pictures`() {
        // Regression guard: the yugi fix must not touch the other two games.
        assertEquals("title/title_e", TitleActivity.TITLE_BACKGROUND["kaiba"])
        assertEquals("title/title_1_e", TitleActivity.TITLE_BACKGROUND["joey"])
    }
}

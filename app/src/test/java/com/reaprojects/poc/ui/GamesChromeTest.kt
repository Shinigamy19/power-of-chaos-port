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

    @Test
    fun `list chrome anchors match the bundled list_scene txt per game`() {
        // T16 re-read of each pack's CP932 `list/list_scene.txt`
        // (6-digit XXXYYY coords, verbatim). The counter anchors are the
        // "収集率フォント, 表示右上位置" (collection-rate font, display
        // top-right) entries — get_font 761080 (yugi), perce_font
        // 790050 (kaiba), get_font 697030 (joey) — and the counter is
        // RIGHT-aligned to x with its top edge at y: kaiba pins the
        // top-edge model (its back art ends at y=48 and the counter
        // starts at y=50; centering would overlap). Pre-T16 the right
        // edges were invented (786/786/684) and pushed the counter off
        // its anchor.
        fun chrome(game: String) = Games.listChrome(game).let {
            Triple(it.counterRight, it.counterY, it.counterPath)
        }
        assertEquals(Triple(761, 80, "list/get_font"), chrome("yugi"))
        assertEquals(Triple(790, 50, "list/perce_font"), chrome("kaiba"))
        assertEquals(Triple(697, 30, "list/get_font"), chrome("joey"))

        fun pages(game: String) = Games.listChrome(game).let {
            Triple(it.pageCurrentX, it.pageTotalX, it.pageY)
        }
        assertEquals(Triple(480, 527, 561), pages("yugi"))
        assertEquals(Triple(577, 613, 559), pages("kaiba"))
        assertEquals(Triple(476, 530, 576), pages("joey"))

        fun title(game: String) = Games.listChrome(game).let { Triple(it.titleX, it.titleY, it.titlePath) }
        assertEquals(Triple(6, 7, "list/list_name_{l}"), title("yugi"))
        assertEquals(Triple(226, 9, "list/list_name_{l}"), title("kaiba"))
        assertEquals(Triple(205, 0, "list/{l}_cardlistmoji2"), title("joey"))

        fun back(game: String) = Games.listChrome(game).let { it.backX to it.backY }
        assertEquals(695 to 7, back("yugi"))
        assertEquals(738 to 6, back("kaiba"))
        assertEquals(692 to 0, back("joey"))
    }

    @Test
    fun `counter slash color matches each game's digit ink`() {
        // T16 strip probes: yugi get_font digits are tan/orange
        // (#EBBE78 ink), kaiba perce_font and joey get_font digits are
        // WHITE — the pre-T16 orange slash clashed on the blue/brick
        // chrome of kaiba/joey.
        assertEquals(0xC8481A, Games.listChrome("yugi").counterSlashColor)
        assertEquals(0xFFFFFF, Games.listChrome("kaiba").counterSlashColor)
        assertEquals(0xFFFFFF, Games.listChrome("joey").counterSlashColor)
    }
}

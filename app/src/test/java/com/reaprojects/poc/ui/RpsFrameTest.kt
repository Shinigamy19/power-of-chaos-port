package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * T19 rock-paper-scissors screen geometry. `janken.txt` ships no
 * coordinates, so the composition is reconstructed from the art sizes
 * (BMP headers) and must close EXACTLY on the 800x600 frame with no gap
 * and no overlap - that closure is what proves the reconstruction is
 * self-consistent instead of another cut-off layout.
 */
class RpsFrameTest {

    private val games = listOf("yugi", "kaiba", "joey")

    // -------------------------------------------------------------- T51 intro

    @Test
    fun `the intro hand is one 1_4x hand centred on the frame`() {
        // Measured mode 6: x=400, projection scale 7.0 vs the row's 5.0.
        val rect = RpsFrame.introHand
        assertEquals("1.4x the 200 px hand art", 280f, rect.width, 0.001f)
        assertEquals(280f, rect.height, 0.001f)
        assertEquals(200f * RpsFrame.INTRO_SCALE, rect.width, 0.001f)
        assertEquals(1.4f, RpsFrame.INTRO_SCALE, 0.001f)
        assertEquals("x is the measured centre", 400f, (rect.left + rect.right) / 2f, 0.001f)
        assertEquals("y is centred on the stage", 300f, (rect.top + rect.bottom) / 2f, 0.001f)
    }

    // ------------------------------------------------------------ background

    @Test
    fun `wall tiles stack cap, body, base three times for exactly 600px per side`() {
        // yugi/kaiba: 200x50 cap + 200x100 body + 200x50 base = 200 px, and
        // 3 x 200 = 600 = the full canvas height.
        val tiles = RpsFrame.backgroundTiles("yugi")
        for (side in listOf("bg_top_l", "bg_mid_l", "bg_bot_l", "bg_top_r", "bg_mid_r", "bg_bot_r")) {
            val matching = tiles.filter { it.path == "janken/$side" }
            assertEquals("$side must repeat three times", 3, matching.size)
        }
        val left = tiles.filter { it.path.endsWith("_l") }
        assertEquals(0f, left.minOf { it.rect.left }, 0.001f)
        assertEquals(200f, left.maxOf { it.rect.right }, 0.001f)
        assertEquals(0f, left.minOf { it.rect.top }, 0.001f)
        assertEquals(600f, left.maxOf { it.rect.bottom }, 0.001f)
    }

    @Test
    fun `centre stage column covers the full height with the label in its slot`() {
        // bg_top_m 400x200 + label strip 400x100 + bg_mid_m1 400x100 +
        // bg_bot_m 400x200 = 600 tall, 200+400+200 = 800 wide.
        val tiles = RpsFrame.backgroundTiles("kaiba").filter { it.rect.left >= 200f && it.rect.right <= 600f }
        assertEquals(200f, tiles.minOf { it.rect.left }, 0.001f)
        assertEquals(600f, tiles.maxOf { it.rect.right }, 0.001f)
        assertEquals(0f, tiles.minOf { it.rect.top }, 0.001f)
        assertEquals(600f, tiles.maxOf { it.rect.bottom }, 0.001f)
        // Stage bands must tile without a vertical hole.
        val bands = tiles.sortedBy { it.rect.top }
        var expected = 0f
        for (band in bands) {
            assertEquals("stage band at ${band.rect.top} starts where the previous ended", expected, band.rect.top, 0.001f)
            expected = band.rect.bottom
        }
        assertEquals(600f, expected, 0.001f)
    }

    @Test
    fun `the three games tile the whole 800x600 frame without gaps`() {
        for (game in games) {
            val tiles = RpsFrame.backgroundTiles(game)
            assertTrue("$game must ship background tiles", tiles.size >= 8)
            // Every tile stays inside the frame.
            for (tile in tiles) {
                assertTrue("$game/${tile.path} inside the frame", tile.rect.left >= -0.001f)
                assertTrue("$game/${tile.path} inside the frame", tile.rect.top >= -0.001f)
                assertTrue("$game/${tile.path} inside the frame", tile.rect.right <= 800.001f)
                assertTrue("$game/${tile.path} inside the frame", tile.rect.bottom <= 600.001f)
            }
            // Sample the four corners plus the stage centre: each must be
            // covered by at least one tile, otherwise the screen would show
            // the raw background color exactly where the user saw a cut.
            val probes = listOf(1f to 1f, 799f to 1f, 1f to 599f, 799f to 599f, 400f to 300f, 100f to 300f, 700f to 300f)
            for ((x, y) in probes) {
                assertTrue(
                    "$game: ($x,$y) must be covered",
                    tiles.any { it.rect.contains(x, y) },
                )
            }
        }
    }

    @Test
    fun `joey uses its own full-height columns instead of the stacked walls`() {
        val tiles = RpsFrame.backgroundTiles("joey")
        val left = tiles.single { it.path == "janken/bg_l1" }
        assertEquals(FrameRect(0f, 0f, 107f, 600f), left.rect)
        val right = tiles.single { it.path == "janken/bg_r1" }
        assertEquals(FrameRect(710f, 0f, 800f, 600f), right.rect)
        // Joey has no stacked `bg_top_l`/`bg_mid_l`/`bg_bot_l` family at all.
        assertTrue(tiles.none { it.path.startsWith("janken/bg_top_l") })
        assertTrue(tiles.none { it.path.startsWith("janken/bg_mid_l") })
        assertTrue(tiles.none { it.path.startsWith("janken/bg_bot_l") })
    }

    // ---------------------------------------------------------------- prompt

    @Test
    fun `label slot and art differ per game`() {
        // yugi/joey bake "Selecciona tu mano" into the 400x100 strip.
        assertEquals(FrameRect(200f, 200f, 600f, 300f), RpsFrame.labelRect("yugi"))
        assertEquals(FrameRect(200f, 250f, 600f, 350f), RpsFrame.labelRect("joey"))
        val yugi = RpsFrame.labelTile("yugi")
        assertNotNull(yugi)
        assertEquals("janken/bg_mid_m2_s", yugi!!.path)
        assertEquals(RpsFrame.labelRect("yugi"), yugi.rect)

        // kaiba ships only the English strip plus the transparent 351x50
        // Spanish PNG, centred on its slot.
        val kaiba = RpsFrame.labelTile("kaiba")
        assertNotNull(kaiba)
        assertEquals("janken/jya_select2s", kaiba!!.path)
        assertEquals(351f, kaiba.rect.width, 0.001f)
        assertEquals(50f, kaiba.rect.height, 0.001f)
        val slot = RpsFrame.labelRect("kaiba")
        assertEquals((slot.left + slot.right) / 2f, (kaiba.rect.left + kaiba.rect.right) / 2f, 0.001f)
        assertEquals((slot.top + slot.bottom) / 2f, (kaiba.rect.top + kaiba.rect.bottom) / 2f, 0.001f)
    }

    // ----------------------------------------------------------------- hands

    @Test
    fun `three opaque 200x200 hand tiles form one centred 600-wide row`() {
        // The `jya_*_1` tiles are opaque scene images (four different
        // corner colors, no chroma key), so they butt together as one
        // strip of table. Three of them need 600 px, which is wider than
        // the 400 px stage, so the row is centred on the frame.
        assertEquals(3, RpsFrame.hands.size)
        for (slot in RpsFrame.hands) {
            assertEquals(200f, slot.width, 0.001f)
            assertEquals(200f, slot.height, 0.001f)
            assertEquals(RpsFrame.hands[0].top, slot.top, 0.001f)
            assertEquals(RpsFrame.hands[0].bottom, slot.bottom, 0.001f)
        }
        assertEquals(100f, RpsFrame.hands[0].left, 0.001f)
        assertEquals(700f, RpsFrame.hands[2].right, 0.001f)
        // Contiguous: no seam, no overlap.
        assertEquals(RpsFrame.hands[0].right, RpsFrame.hands[1].left, 0.001f)
        assertEquals(RpsFrame.hands[1].right, RpsFrame.hands[2].left, 0.001f)
        // The row sits on the bottom band with a small margin, so the card
        // borders are not flush with the screen edge.
        assertEquals(384f, RpsFrame.hands[0].top, 0.001f)
        assertEquals(584f, RpsFrame.hands[0].bottom, 0.001f)
    }

    // ---------------------------------------------------------------- reveal

    @Test
    fun `the throws are stacked - rival above, player below`() {
        // T21: two upright hands side by side did not say which was whose.
        // The rival hangs from the top edge, the player rises from the
        // bottom.
        val ai = RpsFrame.AI_REVEAL
        val player = RpsFrame.PLAYER_REVEAL
        assertEquals("rival flush with the top edge", 0f, ai.top, 0.001f)
        assertEquals("player flush with the bottom edge", 600f, player.bottom, 0.001f)
        assertTrue("the rival is strictly above the player", ai.bottom < player.top)
        assertEquals(ai.width, player.width, 0.001f)
        assertEquals(ai.height, player.height, 0.001f)
        for (rect in listOf(ai, player)) {
            assertTrue("reveal inside the frame", rect.left >= 0f && rect.right <= 800f)
            assertTrue("reveal inside the frame", rect.top >= 0f && rect.bottom <= 600f)
        }
    }

    @Test
    fun `each throw keeps a fixed side - player right, rival left`() {
        // T22: the hands keep the original's horizontal positions but with
        // the sides INVERTED: the player's throw on the right (x=554), the
        // rival's on the left (x=264). Stacking must not move them to a
        // shared centre: X says WHO, the edge says the same vertically.
        val playerCx = (RpsFrame.PLAYER_REVEAL.left + RpsFrame.PLAYER_REVEAL.right) / 2f
        val aiCx = (RpsFrame.AI_REVEAL.left + RpsFrame.AI_REVEAL.right) / 2f
        assertEquals(554f, playerCx, 0.5f)
        assertEquals(264f, aiCx, 0.5f)
        assertTrue("the player's hand sits on the right", playerCx > 400f)
        assertTrue("the rival's hand sits on the left", aiCx < 400f)
        // The two slots never overlap horizontally.
        assertTrue(RpsFrame.AI_REVEAL.right < RpsFrame.PLAYER_REVEAL.left)
    }

    @Test
    fun `the rival throw is drawn upside down`() {
        assertEquals(180f, RpsFrame.AI_REVEAL_ROTATION, 0.001f)
    }

    @Test
    fun `banner and result line fit in the gap between the throws`() {
        // The three middle bands must not collide: banner 232..317, result
        // line 320..358, then the player's throw starts at 370.
        assertTrue(
            "banner below the rival's slot",
            RpsFrame.winBanner.top >= RpsFrame.AI_REVEAL.bottom,
        )
        assertTrue(
            "result line below the banner",
            RpsFrame.statusText.top >= RpsFrame.winBanner.bottom,
        )
        assertTrue(
            "player's throw below the result line",
            RpsFrame.PLAYER_REVEAL.top >= RpsFrame.statusText.bottom,
        )
        assertEquals(
            "the banner stays centred on the stage",
            400f, (RpsFrame.winBanner.left + RpsFrame.winBanner.right) / 2f, 0.001f,
        )
        assertEquals(85f, RpsFrame.winBanner.height, 0.001f)
        assertEquals(235f, RpsFrame.winBanner.width, 0.001f)
    }

    @Test
    fun `reveal art paths keep the pack relative prefix exactly once`() {
        // T19 regression: the activity prefixed "janken/" on top of an
        // already pack-relative path, so every reveal load resolved to
        // "janken/janken/jya_gu_4" and returned null - the throw art never
        // appeared. Pin the composition.
        assertEquals("janken/jya_gu_4", RpsFrame.revealArt("janken/jya_gu_1", 4))
        assertEquals("janken/jya_gu_5", RpsFrame.revealArt("janken/jya_gu_1", 5))
        assertEquals("janken/jya_cyo_4", RpsFrame.revealArt("janken/jya_cyo_1", 4))
        assertEquals("janken/jya_pa_5", RpsFrame.revealArt("janken/jya_pa_1", 5))
        assertTrue(
            "the prefix must appear once",
            RpsFrame.revealArt("janken/jya_gu_1", 4).count { it == '/' } == 1,
        )
    }

    @Test
    fun `win banner and choice panels own the lower band`() {
        assertEquals(FrameRect(282.5f, 232f, 517.5f, 317f), RpsFrame.winBanner)
        assertEquals(FrameRect(0f, 384f, 400f, 584f), RpsFrame.firstChoice)
        assertEquals(FrameRect(400f, 384f, 800f, 584f), RpsFrame.secondChoice)
        // They are the 400x200 `start_first_*` / `start_second_*` panels
        // exactly, side by side, with no gap and no overlap.
        assertEquals(RpsFrame.firstChoice.right, RpsFrame.secondChoice.left, 0.001f)
        assertEquals(400f, RpsFrame.firstChoice.width, 0.001f)
        assertEquals(200f, RpsFrame.firstChoice.height, 0.001f)
    }

}

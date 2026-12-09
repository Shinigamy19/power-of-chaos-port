package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Title menu navigation (S11.1/T11b/T12/T14): every menu entry maps to
 * exactly one navigation target, and every entry of every game owns a
 * defined slice of the ORIGINAL menu block art.
 *
 * T12 evidence (bundle `title/` folders, decoded visually): the original
 * does NOT ship per-entry art — `menu_{lang}_ani0` is ONE image with all
 * five Spanish entry labels baked in (frame + text), and `ani1..6` are
 * glow frames of the same block. `menu_{lang}_duel` / `_d_ani*` turned
 * out to be the DUEL MODE SUBMENU, not the Modo-Duelo entry and not a
 * pressed state.
 *
 * T14 evidence (submenu probed per game, CP932 `title.txt` + PIL crop
 * reads of the packed BMPs): tapping MODO DUELO in the original opens
 * that submenu instead of jumping to the RPS screen. Painted labels, as
 * painted: yugi/kaiba "DUELO INDIVIDUAL / TORNEO / MODO REPETICIÓN /
 * TUTORIAL"; joey paints the same first three plus "Duelo LAN entre 2
 * jugadores" (NO Tutorial) and a baked copper "Rango del Duelista"
 * rank plate between TORNEO and MODO REPETICIÓN (title.txt lists
 * `d_lv0.bmp 334431` as the original's dynamic rank overlay — display
 * only, not a menu row). Rest/glow art: yugi/kaiba `menu_s_duel` +
 * `menu_s_d_ani1..6` glow overlays; joey has no `_duel`, its
 * `menu_s_d_ani0` IS the rest frame and `d_ani1..6` are same-size glow
 * frames. Only Duelo Individual is built (RPS flow); the other modes
 * map to the honest "Próximamente" dialog.
 */
class TitlePresenterTest {

    @Test
    fun `every entry maps to its navigation target per game`() {
        for ((game, _) in Games.ALL) {
            val presenter = TitlePresenter(game)
            assertEquals(
                "$game: Modo Duelo opens the duel-mode submenu (T14)",
                TitleTarget.OpenDuelSubmenu(game),
                presenter.targetFor(TitleEntry.DUEL),
            )
            assertEquals(TitleTarget.DeckEditor(game), presenter.targetFor(TitleEntry.DECK_BUILD))
            assertEquals(TitleTarget.Collection(game), presenter.targetFor(TitleEntry.CARD_LIST))
            assertEquals(TitleTarget.Options(game), presenter.targetFor(TitleEntry.OPTIONS))
            assertEquals(TitleTarget.Exit, presenter.targetFor(TitleEntry.EXIT))
        }
    }

    @Test
    fun `entries keep the original menu order`() {
        assertEquals(
            listOf(
                TitleEntry.DUEL,
                TitleEntry.DECK_BUILD,
                TitleEntry.CARD_LIST,
                TitleEntry.OPTIONS,
                TitleEntry.EXIT,
            ),
            TitlePresenter("yugi").entries,
        )
    }

    @Test
    fun `menu block candidates prefer the Spanish art then the English one`() {
        for ((game, _) in Games.ALL) {
            assertEquals(
                "$game: Spanish first (s = es, L27), English as pack fallback",
                listOf("title/menu_s_ani0", "title/menu_e_ani0"),
                TitlePresenter(game).menuBlock(),
            )
        }
    }

    @Test
    fun `pressed glow candidates prefer the Spanish frame then the English one`() {
        for ((game, _) in Games.ALL) {
            assertEquals(
                listOf("title/menu_s_ani1", "title/menu_e_ani1"),
                TitlePresenter(game).menuBlockPressed(),
            )
        }
    }

    @Test
    fun `every entry owns a defined contiguous row of the block in every game`() {
        for ((game, _) in Games.ALL) {
            val presenter = TitlePresenter(game)
            for ((ordinal, entry) in TitleEntry.values().withIndex()) {
                val row = presenter.rowFor(entry)
                assertTrue("$game/$entry top >= 0", row.top >= 0f)
                assertTrue("$game/$entry bottom <= 1", row.bottom <= 1f)
                assertTrue("$game/$entry top < bottom", row.top < row.bottom)
                if (ordinal > 0) {
                    val prev = presenter.rowFor(TitleEntry.values()[ordinal - 1])
                    assertEquals(
                        "$game/$entry rows are contiguous (block art has no gaps)",
                        prev.bottom,
                        row.top,
                        0.0001f,
                    )
                }
            }
            assertEquals(
                "$game last row ends at the block bottom",
                1f,
                presenter.rowFor(TitleEntry.EXIT).bottom,
                0.0001f,
            )
        }
    }

    @Test
    fun `row bounds match the text bands measured in each game's menu art`() {
        // Fractions = midpoints between the bright text bands of the packed
        // `menu_s_ani0` (yugi 347x240, kaiba 347x240, joey 400x250); see the
        // TitlePresenter KDoc for the raw band coordinates.
        val expected = mapOf(
            "yugi" to listOf(0f, 0.2802f, 0.4333f, 0.5802f, 0.7354f, 1f),
            "kaiba" to listOf(0f, 0.2458f, 0.4125f, 0.5792f, 0.7458f, 1f),
            "joey" to listOf(0f, 0.207f, 0.394f, 0.587f, 0.783f, 1f),
        )
        for ((game, bounds) in expected) {
            val presenter = TitlePresenter(game)
            for ((ordinal, entry) in TitleEntry.values().withIndex()) {
                val row = presenter.rowFor(entry)
                assertEquals("$game/$entry top", bounds[ordinal], row.top, 0.001f)
                assertEquals("$game/$entry bottom", bounds[ordinal + 1], row.bottom, 0.001f)
            }
        }
    }

    // ------------------------------------------- T15 title.txt origins

    @Test
    fun `menu block origin matches the title txt anchor per game`() {
        // CP932 `title.txt` line 11 (`menu_?_ani0.bmp` + 6-digit XXXYYY
        // coord): yugi `227331`, kaiba `227330`, joey `200320`. These are
        // the block's TRUE top-left in the original — lower half of the
        // 800x600 canvas, below the logo (T15: the T12 centered column
        // overlapped yugi's baked-in logo).
        assertEquals(Games.BlockOrigin(227, 331), TitlePresenter("yugi").blockOrigin())
        assertEquals(Games.BlockOrigin(227, 330), TitlePresenter("kaiba").blockOrigin())
        assertEquals(Games.BlockOrigin(200, 320), TitlePresenter("joey").blockOrigin())
    }

    @Test
    fun `duel submenu block origin matches the title txt anchor per game`() {
        // CP932 `title.txt` line 19: yugi `menu_?_duel.bmp 227343`,
        // kaiba `menu_?_duel.bmp 227330`, joey `menu_?_d_ani0.bmp
        // 200320` (joey ships no `_duel` file — its `d_ani0` rest frame
        // carries the same anchor as its main block).
        assertEquals(Games.BlockOrigin(227, 343), TitlePresenter("yugi").duelBlockOrigin())
        assertEquals(Games.BlockOrigin(227, 330), TitlePresenter("kaiba").duelBlockOrigin())
        assertEquals(Games.BlockOrigin(200, 320), TitlePresenter("joey").duelBlockOrigin())
    }

    // ------------------------------------------------------- T14 submenu

    @Test
    fun `duel submenu entries follow each game's painted art`() {
        // yugi/kaiba paint Tutorial and no LAN row; joey paints LAN and no
        // Tutorial (verified by reading the packed menu_s_duel /
        // menu_s_d_ani0 BMPs of the three bundles).
        val tutorial = listOf(
            DuelEntry.INDIVIDUAL,
            DuelEntry.TORNEO,
            DuelEntry.REPLAY,
            DuelEntry.TUTORIAL,
        )
        assertEquals(tutorial, TitlePresenter("yugi").duelEntries)
        assertEquals(tutorial, TitlePresenter("kaiba").duelEntries)
        assertEquals(
            listOf(
                DuelEntry.INDIVIDUAL,
                DuelEntry.TORNEO,
                DuelEntry.REPLAY,
                DuelEntry.LAN,
            ),
            TitlePresenter("joey").duelEntries,
        )
    }

    @Test
    fun `duel submenu labels match the painted Spanish strings`() {
        // contentDescription/automation labels; the painted art is all-caps
        // (yugi/kaiba) or mixed-case (joey LAN row), natural case here.
        assertEquals("Duelo Individual", DuelEntry.INDIVIDUAL.label)
        assertEquals("Torneo", DuelEntry.TORNEO.label)
        assertEquals("Modo Repetición", DuelEntry.REPLAY.label)
        assertEquals("Tutorial", DuelEntry.TUTORIAL.label)
        assertEquals("Duelo LAN entre 2 jugadores", DuelEntry.LAN.label)
    }

    @Test
    fun `duel submenu block candidates prefer the Spanish rest art per game`() {
        assertEquals(
            listOf("title/menu_s_duel", "title/menu_e_duel"),
            TitlePresenter("yugi").duelBlock(),
        )
        assertEquals(
            listOf("title/menu_s_duel", "title/menu_e_duel"),
            TitlePresenter("kaiba").duelBlock(),
        )
        // Joey ships no `_duel` file: its `menu_s_d_ani0` IS the rest frame.
        assertEquals(
            listOf("title/menu_s_d_ani0", "title/menu_e_d_ani0"),
            TitlePresenter("joey").duelBlock(),
        )
    }

    @Test
    fun `duel submenu press glow uses the d_ani frames in every game`() {
        for ((game, _) in Games.ALL) {
            assertEquals(
                "$game glow prefers the Spanish frame (L27 language rule)",
                listOf("title/menu_s_d_ani1", "title/menu_e_d_ani1"),
                TitlePresenter(game).duelBlockPressed(),
            )
        }
    }

    @Test
    fun `every duel entry owns an in-bounds ordered slice of the submenu block`() {
        for ((game, _) in Games.ALL) {
            val presenter = TitlePresenter(game)
            var previousBottom = 0f
            for (entry in presenter.duelEntries) {
                val row = presenter.duelRowFor(entry)
                assertTrue("$game/$entry top >= 0", row.top >= 0f)
                assertTrue("$game/$entry bottom <= 1", row.bottom <= 1f)
                assertTrue("$game/$entry top < bottom", row.top < row.bottom)
                assertTrue(
                    "$game/$entry does not overlap the previous row",
                    row.top >= previousBottom - 0.0001f,
                )
                previousBottom = row.bottom
            }
            assertEquals("$game last row ends at the block bottom", 1f, previousBottom, 0.001f)
        }
    }

    @Test
    fun `duel row bounds match the bands measured in each game's submenu art`() {
        // yugi `menu_s_duel` (347x216) text bands 44-64/81-104/117-137/149-178
        // -> midpoints 72.5/110.5/143; kaiba (347x240) bands 39-60/84-109/
        // 131-152/176-199 -> 72/120/164; joey gold plates 0-42/51-93/150-192/
        // 200-242 of 250 with chain gaps -> 46.5/100/(banner)/144.5/196.
        val expected = mapOf(
            "yugi" to mapOf(
                DuelEntry.INDIVIDUAL to (0f to 0.3356f),
                DuelEntry.TORNEO to (0.3356f to 0.5116f),
                DuelEntry.REPLAY to (0.5116f to 0.6620f),
                DuelEntry.TUTORIAL to (0.6620f to 1f),
            ),
            "kaiba" to mapOf(
                DuelEntry.INDIVIDUAL to (0f to 0.30f),
                DuelEntry.TORNEO to (0.30f to 0.50f),
                DuelEntry.REPLAY to (0.50f to 0.6833f),
                DuelEntry.TUTORIAL to (0.6833f to 1f),
            ),
            "joey" to mapOf(
                DuelEntry.INDIVIDUAL to (0f to 0.186f),
                DuelEntry.TORNEO to (0.186f to 0.40f),
                DuelEntry.REPLAY to (0.578f to 0.784f),
                DuelEntry.LAN to (0.784f to 1f),
            ),
        )
        for ((game, rows) in expected) {
            val presenter = TitlePresenter(game)
            for ((entry, bounds) in rows) {
                val row = presenter.duelRowFor(entry)
                assertEquals("$game/$entry top", bounds.first, row.top, 0.001f)
                assertEquals("$game/$entry bottom", bounds.second, row.bottom, 0.001f)
            }
        }
    }

    @Test
    fun `joey's duel submenu reserves the rank banner band as non-interactive`() {
        // The baked copper "Rango del Duelista" plate (107-139 of 250, band
        // between the chain gaps 94-106 and 140-149) is a rank display in the
        // original, not a menu row: it belongs to no DuelEntry hit slice.
        assertEquals(MenuRow(0.40f, 0.578f), TitlePresenter("joey").duelBannerBand())
        assertNull(TitlePresenter("yugi").duelBannerBand())
        assertNull(TitlePresenter("kaiba").duelBannerBand())
    }

    @Test
    fun `duel glow overlay rect matches the title txt anchors per game`() {
        // yugi: d_ani1 is 347x148 anchored 227378 vs duel block 227343 ->
        // overlay at (0, +35) of the 347x216 block; kaiba: 353x198 at 224350
        // vs 227330 -> (-3, +20) of 347x240; joey: same size and anchor
        // (200320) -> full-block replacement.
        assertEquals(DuelGlowRect(0f, 0.1620f, 1f, 0.8472f), TitlePresenter("yugi").duelGlowRect())
        assertEquals(
            DuelGlowRect(-0.0086f, 0.0833f, 1.0086f, 0.9083f),
            TitlePresenter("kaiba").duelGlowRect(),
        )
        assertEquals(DuelGlowRect(0f, 0f, 1f, 1f), TitlePresenter("joey").duelGlowRect())
    }

    @Test
    fun `menu press glow overlay rect matches the title txt anchors per game`() {
        // T16: the MAIN block's `ani1` press frame is an OVERLAY, not a
        // full replacement — CP932 title.txt line 11/13: yugi
        // `menu_?_ani1 232358` (338x185) over `ani0 227331` (347x240)
        // -> overlay at (5, +27); kaiba `224350` (353x198) over `227330`
        // (347x240) -> (-3, +20) with the 6px overhang (the documented
        // kaiba +2% residual); joey `200320` same size and anchor ->
        // full-block replacement (rect = whole block). Swapping the
        // whole image to the smaller overlay (pre-T16) replaced the
        // block with a letterboxed glow strip — the user's click
        // artifact in all three games.
        assertEquals(
            DuelGlowRect(0.0144f, 0.1125f, 0.9885f, 0.8833f),
            TitlePresenter("yugi").menuGlowRect(),
        )
        assertEquals(
            DuelGlowRect(-0.0086f, 0.0833f, 1.0086f, 0.9083f),
            TitlePresenter("kaiba").menuGlowRect(),
        )
        assertEquals(DuelGlowRect(0f, 0f, 1f, 1f), TitlePresenter("joey").menuGlowRect())
    }

    @Test
    fun `pressing one row lights only that row's band, never the whole glow frame`() {
        // T18 regression: the packed `ani1` frames are fully opaque and their
        // bright bands light ALL FIVE rows at once, so showing the frame whole
        // lit every button on device. Each row now shows only its own cropped
        // band, and the bands must not overlap.
        for ((game, _) in Games.ALL) {
            val presenter = TitlePresenter(game)
            val rect = presenter.menuGlowRect()
            var previousBottom = rect.top
            for (entry in presenter.entries) {
                val slice = presenter.menuGlowSlice(entry)
                assertEquals("$game/$entry starts where the previous ended", previousBottom, slice.destination.top, 0.001f)
                assertTrue("$game/$entry inside the overlay", slice.destination.top >= rect.top - 0.001f)
                assertTrue("$game/$entry inside the overlay", slice.destination.bottom <= rect.bottom + 0.001f)
                assertTrue("$game/$entry has a band", slice.destination.bottom > slice.destination.top)
                assertTrue("$game/$entry source inside the bitmap", slice.source.top >= -0.001f)
                assertTrue("$game/$entry source inside the bitmap", slice.source.bottom <= 1.001f)
                // The bug was a full-frame overlay: one row must never be half
                // the bitmap in each of the five-row blocks.
                assertTrue(
                    "$game/$entry is a row band, not the whole frame",
                    slice.source.bottom - slice.source.top < 0.45f,
                )
                previousBottom = slice.destination.bottom
            }
        }
    }

    @Test
    fun `yugi's first main-block glow slice crops the top of the ani1 frame`() {
        // yugi ani1 is a 338x185 overlay at (5, +27) of the 347x240 block
        // (rect 0.1125..0.8833): row 0 (0..0.2802) lands at block 0.1125..0.2802,
        // i.e. bitmap rows 0..0.2176 -> 0..40 of 185.
        val slice = TitlePresenter("yugi").menuGlowSlice(TitleEntry.DUEL)
        assertEquals(0.1125f, slice.destination.top, 0.001f)
        assertEquals(0f, slice.source.top, 0.001f)
        assertEquals(0.2802f, slice.destination.bottom, 0.001f)
        assertEquals(0.2176f, slice.source.bottom, 0.001f)
    }

    @Test
    fun `duel submenu glow slices cover its rows and skip joey's rank plate`() {
        for ((game, _) in Games.ALL) {
            val presenter = TitlePresenter(game)
            val rect = presenter.duelGlowRect()
            for (entry in presenter.duelEntries) {
                val slice = presenter.duelGlowSlice(entry)
                assertTrue("$game/$entry inside the overlay", slice.destination.top >= rect.top - 0.001f)
                assertTrue("$game/$entry inside the overlay", slice.destination.bottom <= rect.bottom + 0.001f)
                assertTrue("$game/$entry has a band", slice.destination.bottom > slice.destination.top)
                assertTrue(
                    "$game/$entry is a row band, not the whole frame",
                    slice.source.bottom - slice.source.top < 0.55f,
                )
            }
        }
        // joey's baked "Rango del Duelista" plate (0.40..0.578) belongs to no
        // row: REPLAY starts below it.
        val replay = TitlePresenter("joey").duelGlowSlice(DuelEntry.REPLAY)
        assertEquals(0.578f, replay.destination.top, 0.001f)
    }

    @Test
    fun `duel submenu entry destinations - Duelo Individual, Duelo LAN and the rest`() {
        for ((game, _) in Games.ALL) {
            val presenter = TitlePresenter(game)
            assertEquals(
                "$game: Duelo Individual keeps the existing RPS flow",
                TitleTarget.StartRps(game),
                presenter.duelTargetFor(DuelEntry.INDIVIDUAL),
            )
            for (entry in presenter.duelEntries) {
                if (entry == DuelEntry.INDIVIDUAL) continue
                if (entry == DuelEntry.LAN) {
                    // S18/T55: LAN play is built - opens the two-phone lobby.
                    assertEquals(
                        "$game: Duelo LAN opens the LAN lobby",
                        TitleTarget.OpenLanLobby(game),
                        presenter.duelTargetFor(entry),
                    )
                    continue
                }
                if (entry == DuelEntry.REPLAY) {
                    // S22.1: replay viewer is built - opens the replay list.
                    assertEquals(
                        "$game: Modo Repeticion opens the replay viewer",
                        TitleTarget.OpenReplay(game),
                        presenter.duelTargetFor(entry),
                    )
                    continue
                }
                if (entry == DuelEntry.TUTORIAL) {
                    // Modo Tutorial is built - opens the tutorial menu.
                    assertEquals(
                        "$game: Tutorial opens the tutorial menu",
                        TitleTarget.OpenTutorial(game),
                        presenter.duelTargetFor(entry),
                    )
                    continue
                }
                assertEquals(
                    "$game/$entry -> honest coming-soon dialog",
                    TitleTarget.ComingSoon(game, entry.label),
                    presenter.duelTargetFor(entry),
                )
            }
        }
    }

    @Test
    fun `back exits the duel submenu to the main menu exactly once`() {
        val presenter = TitlePresenter("yugi")
        assertFalse(
            "back at the main menu falls through (system back)",
            presenter.onBack(),
        )
        presenter.openDuelSubmenu()
        assertTrue("submenu is open after Modo Duelo", presenter.submenuOpen)
        assertTrue("back is consumed inside the submenu", presenter.onBack())
        assertFalse("submenu closed after one back", presenter.submenuOpen)
        assertFalse("second back falls through to the system", presenter.onBack())
    }

    // --------------------------------- background effects (ti_ef_*)

    @Test
    fun `kaiba ships eleven title background effects at their title txt anchors`() {
        // CP932 `title.txt` (kaiba) lists the `ti_ef_*` effect families with
        // XXXYYY canvas coords; sizes and frame counts come from the packed
        // BMP headers: a..c and e..j ship `_00.._05` (6 frames), d ships
        // `_00.._04` (5), k is one unindexed frame. Order is the title.txt
        // line order (k sits between d and e). These are the animations the
        // original plays in the title background (user report: "pone las
        // animaciones en el background").
        val expected = listOf(
            TitleEffect("ti_ef_a", 0, 271, 64, 32, 6),
            TitleEffect("ti_ef_b", 128, 244, 24, 24, 6),
            TitleEffect("ti_ef_c", 188, 302, 24, 24, 6),
            TitleEffect("ti_ef_d", 164, 458, 24, 32, 5),
            TitleEffect("ti_ef_k", 666, 372, 48, 48, 1),
            TitleEffect("ti_ef_e", 667, 152, 96, 64, 6),
            TitleEffect("ti_ef_f", 635, 238, 24, 24, 6),
            TitleEffect("ti_ef_g", 744, 318, 56, 48, 6),
            TitleEffect("ti_ef_h", 41, 203, 48, 48, 6),
            TitleEffect("ti_ef_i", 89, 182, 32, 32, 6),
            TitleEffect("ti_ef_j", 121, 182, 32, 32, 6),
        )
        assertEquals(expected, TitlePresenter("kaiba").titleEffects())
    }

    @Test
    fun `only kaiba ships title background effects`() {
        // Bundle inventory: yugi's and joey's `title/` folders ship no
        // `ti_ef_*` files at all, so those two title screens draw no
        // effect layer.
        assertTrue(TitlePresenter("yugi").titleEffects().isEmpty())
        assertTrue(TitlePresenter("joey").titleEffects().isEmpty())
    }

    @Test
    fun `effect frame paths follow the packed file naming`() {
        val effects = TitlePresenter("kaiba").titleEffects()
        val a = effects.first { it.family == "ti_ef_a" }
        assertEquals("title/ti_ef_a_00", a.framePath(0))
        assertEquals("title/ti_ef_a_05", a.framePath(5))
        assertEquals("title/ti_ef_a_00", a.framePath(6)) // the loop wraps
        val k = effects.first { it.family == "ti_ef_k" }
        // Single-frame families ship one unindexed file (`ti_ef_k.bmp`).
        assertEquals("title/ti_ef_k", k.framePath(0))
        assertEquals("title/ti_ef_k", k.framePath(7))
    }

    @Test
    fun `effect frames advance once per effect tick and loop at the family length`() {
        val effects = TitlePresenter("kaiba").titleEffects()
        val a = effects.first { it.family == "ti_ef_a" } // 6 frames
        val d = effects.first { it.family == "ti_ef_d" } // 5 frames
        val k = effects.first { it.family == "ti_ef_k" } // 1 frame
        // 30 Hz ticks: `a` steps every 2 and shows for 12, then waits 24.
        assertEquals(0, a.frameAt(0))
        assertEquals(1, a.frameAt(67)) // tick 2
        assertEquals(5, a.frameAt(367)) // tick 11
        assertNull(a.frameAt(400)) // tick 12: group b's turn
        assertEquals(0, a.frameAt(1200)) // tick 36: back
        assertNull(d.frameAt(334)) // tick 10: `d`'s missing sixth frame
        val h = a.copy(family = "ti_ef_h")
        assertEquals(3, h.frameAt(400)) // tick 12, every 4 ticks, never hidden
        assertEquals(0, k.frameAt(10_000))
        assertEquals(0, k.alphaAt(0))
        assertEquals(255, k.alphaAt(1067)) // tick 32 of 64
        assertEquals(255, a.alphaAt(0))
    }

    // ------------------------------------- whole-square block placement

    @Test
    fun `menu block rect maps the title txt anchor through the background's stretch`() {
        // The background is drawn FIT_XY over the whole view, so the square
        // it bakes (kaiba `title_e`: dashed frame at exactly 227,330 +
        // 347x240 - measured dense-blue interior 229..571 x 333..565 - and
        // `menu_s_ani0` is that same 347x240 rect, title.txt `227330`)
        // lands at (x*vw/800, y*vh/600, w*vw/800, h*vh/600). The menu
        // block must map to that SAME rect on every aspect so it fills the
        // whole square; the previous aspect-preserving height cap shrank
        // it out of the square on 16:9 (the reported narrow panel that did
        // not cover the square).
        val p = TitlePresenter("kaiba")
        val origin = p.blockOrigin() // 227,330
        // 4:3 view: the native rect, exactly the old verified placement.
        assertEquals(
            CanvasRect(227f, 330f, 347f, 240f),
            p.canvasRect(origin.x, origin.y, 347, 240, 800, 600),
        )
        // 16:9 fullscreen: the block stretches WITH the background square.
        val wide = p.canvasRect(origin.x, origin.y, 347, 240, 2400, 1080)
        assertEquals(681f, wide.left, 0.001f)
        assertEquals(594f, wide.top, 0.001f)
        assertEquals(1041f, wide.width, 0.001f)
        assertEquals(432f, wide.height, 0.001f)
        // Its right edge lands on the square's right edge (574 * vw/800).
        assertEquals(574f * 2400f / 800f, wide.left + wide.width, 0.001f)
        // Portrait window: still exactly the square, never clipped.
        val portrait = p.canvasRect(origin.x, origin.y, 347, 240, 1080, 2400)
        assertEquals(306.45f, portrait.left, 0.01f)
        assertEquals(1320f, portrait.top, 0.001f)
        assertEquals(468.45f, portrait.width, 0.01f)
        assertEquals(960f, portrait.height, 0.001f)
        assertTrue(portrait.top + portrait.height <= 2400f)
        // The duel submenu maps the same way (yugi 227,343 + 347x216).
        val duel = TitlePresenter("yugi").canvasRect(227, 343, 347, 216, 1920, 1080)
        assertEquals(544.8f, duel.left, 0.01f)
        assertEquals(617.4f, duel.top, 0.01f)
        assertEquals(832.8f, duel.width, 0.01f)
        assertEquals(388.8f, duel.height, 0.01f)
    }

    // ---------------------------------------- no-duplicate logo rule

    @Test
    fun `the logo overlay is drawn only where the background lacks its painted name`() {
        // Per-pack background inspection (user report "no duplicar el
        // logo"): kaiba's `title_e` carries NO painted name, so the port
        // must draw `titlelogo_e` (web log L16 added it for that reason);
        // joey's `title_1_e` bakes the whole "POWER OF CHAOS / JOEY THE
        // PASSION" sign and yugi's `title2g` bakes its own, so both show
        // exactly one name - the background's.
        assertEquals("title/titlelogo_e", TitlePresenter("kaiba").titleLogoOverlay())
        assertNull(TitlePresenter("joey").titleLogoOverlay())
        assertNull(TitlePresenter("yugi").titleLogoOverlay())
    }

    @Test
    fun `coming-soon messages name the exact unbuilt feature`() {
        // These modes need engine scope that does not exist yet (tournament
        // ladder, replay recording, scripted tutorial, LAN play); the dialog
        // must say so honestly instead of pretending.
        val presenter = TitlePresenter("yugi")
        assertEquals(
            "El modo Torneo aún no está implementado en este port: falta el llavero de torneo.",
            presenter.soonMessage(DuelEntry.TORNEO),
        )
        assertEquals(
            "El modo Tutorial aún no está implementado en este port: " +
                "falta el guion de tutorial del original.",
            presenter.soonMessage(DuelEntry.TUTORIAL),
        )
        // Duelo LAN is built (S18/T55): it must never reach this dialog.
        try {
            presenter.soonMessage(DuelEntry.LAN)
            fail("Duelo LAN must not have a coming-soon message")
        } catch (e: IllegalStateException) {
            // expected: the target navigates to the lobby
        }
    }
}

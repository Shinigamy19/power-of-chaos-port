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

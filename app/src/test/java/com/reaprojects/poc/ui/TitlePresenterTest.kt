package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Title menu navigation (S11.1/T11b/T12): every menu entry maps to
 * exactly one navigation target, and every entry of every game owns a
 * defined slice of the ORIGINAL menu block art.
 *
 * T12 evidence (bundle `title/` folders, decoded visually): the original
 * does NOT ship per-entry art — `menu_{lang}_ani0` is ONE image with all
 * five Spanish entry labels baked in (frame + text), and `ani1..6` are
 * glow frames of the same block. `menu_{lang}_duel` / `_d_ani*` turned
 * out to be the DUEL MODE SUBMENU ("DUELO INDIVIDUAL / TORNEO / MODO
 * REPETICIÓN / TUTORIAL"), not the Modo-Duelo entry and not a pressed
 * state — so the old `menu_e_duel`-as-entry-art mapping is replaced by
 * the block + row-slice contract pinned here.
 */
class TitlePresenterTest {

    @Test
    fun `every entry maps to its navigation target per game`() {
        for ((game, _) in Games.ALL) {
            val presenter = TitlePresenter(game)
            assertEquals(TitleTarget.StartRps(game), presenter.targetFor(TitleEntry.DUEL))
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
}

package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Title menu navigation (S11.1/T11b): every menu entry maps to exactly
 * one navigation target, and the "Modo Duelo" entry carries chrome art
 * only for the games whose title folder ships `menu_e_duel.bmp` (yugi and
 * kaiba; joey falls back to a text button).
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
    fun `Modo Duelo carries menu art for yugi and kaiba but not joey`() {
        assertEquals("title/menu_e_duel.bmp", TitlePresenter("yugi").menuArt(TitleEntry.DUEL))
        assertEquals("title/menu_e_duel.bmp", TitlePresenter("kaiba").menuArt(TitleEntry.DUEL))
        assertNull(
            "joey's title folder ships no menu_e_duel.bmp: text fallback",
            TitlePresenter("joey").menuArt(TitleEntry.DUEL),
        )
    }

    @Test
    fun `no other entry ships menu art in any game`() {
        for ((game, _) in Games.ALL) {
            val presenter = TitlePresenter(game)
            for (entry in TitleEntry.values()) {
                if (entry == TitleEntry.DUEL) continue
                assertNull("$game/$entry must fall back to a text button", presenter.menuArt(entry))
            }
        }
    }
}

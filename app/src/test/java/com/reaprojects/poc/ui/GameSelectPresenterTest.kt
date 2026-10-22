package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Slimmed launcher (S11.1/T11b): each game column carries only the name,
 * the share line and the deck status line; the single ENTRAR action opens
 * THAT game's title screen. The per-column difficulty/full-deck widgets
 * and the JUGAR/EDITAR MAZO/COLECCION buttons moved to the title screen
 * (Opciones / menu entries) - the column model here has no surface for
 * them, which is what the presenter-level pin covers.
 */
class GameSelectPresenterTest {

    private val presenter = GameSelectPresenter()

    @Test
    fun `one column per game carrying that game's id`() {
        assertEquals(listOf("yugi", "kaiba", "joey"), presenter.columns.map { it.game })
        assertEquals(Games.ALL.map { it.second }, presenter.columns.map { it.label })
    }

    @Test
    fun `ENTRAR targets the title screen of the same game`() {
        for ((game, _) in Games.ALL) {
            assertEquals(SelectTarget.Title(game), presenter.enterTarget(game))
        }
    }

    @Test
    fun `share lines keep the S10 forward-compatibility wording`() {
        assertEquals(
            listOf(
                "Ganadas aquí: usables en Kaiba y Joey",
                "Incluye las cartas de Yugi que ganes",
                "Incluye cartas de Yugi y Kaiba (Full Deck amplía a todas)",
            ),
            presenter.columns.map { it.shareLine },
        )
    }
}

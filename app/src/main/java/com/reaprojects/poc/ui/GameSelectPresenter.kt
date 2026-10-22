package com.reaprojects.poc.ui

/** One game column on the slimmed launcher: name + S10 share line. */
data class GameColumn(val game: String, val label: String, val shareLine: String)

/** Where the single per-column action leads. */
sealed class SelectTarget {
    /** ENTRAR opens the game's own title menu (S11.1/T11b). */
    data class Title(val game: String) : SelectTarget()
}

/**
 * Slimmed game-select launcher (S11.1/T11b): each column carries only
 * the name, the S10 forward-sharing line (the pool count and deck status
 * lines are rendered from data the presenter does not own) and ONE
 * ENTRAR action that opens THAT game's title screen. The per-column
 * JUGAR/EDITAR MAZO/COLECCION buttons and the difficulty/full-deck
 * widgets moved into the title screen (menu entries + Opciones), so this
 * model deliberately has no surface for them.
 */
class GameSelectPresenter {

    val columns: List<GameColumn> = Games.ALL.map { (game, label) ->
        GameColumn(game, label, shareLine(game))
    }

    /** The single ENTRAR action targets the same game's title menu. */
    fun enterTarget(game: String): SelectTarget.Title = SelectTarget.Title(game)

    // S10 wording, moved verbatim from the former GameSelectActivity
    // buildColumn (the deck-status line stays data-driven in the Activity).
    private fun shareLine(game: String): String = when (game) {
        "yugi" -> "Ganadas aquí: usables en Kaiba y Joey"
        "kaiba" -> "Incluye las cartas de Yugi que ganes"
        else -> "Incluye cartas de Yugi y Kaiba (Full Deck amplía a todas)"
    }
}

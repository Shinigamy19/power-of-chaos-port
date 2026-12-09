package com.reaprojects.poc.ui

/** One game column on the slimmed launcher: name + S10 share line. */
data class GameColumn(val game: String, val label: String)

/** Where the single per-column action leads. */
sealed class SelectTarget {
    /** ENTRAR opens the game's own title menu (S11.1/T11b). */
    data class Title(val game: String) : SelectTarget()
}

/** One column per game and the single ENTRAR action to that game's title. */
class GameSelectPresenter {

    val columns: List<GameColumn> = Games.ALL.map { (game, label) ->
        GameColumn(game, label)
    }

    /** The single ENTRAR action targets the same game's title menu. */
    fun enterTarget(game: String): SelectTarget.Title = SelectTarget.Title(game)

}

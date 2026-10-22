package com.reaprojects.poc.ui

/**
 * One entry of the per-game title menu (S11.1/T11b), in the original's
 * order.
 */
enum class TitleEntry(val label: String) {
    DUEL("Modo Duelo"),
    DECK_BUILD("Construcción de Deck"),
    CARD_LIST("Lista de Cartas"),
    OPTIONS("Opciones"),
    EXIT("Salir"),
}

/** Navigation target of one title-menu entry. */
sealed class TitleTarget {
    /** "Modo Duelo" goes through the RPS first (S11.6), then the duel. */
    data class StartRps(val game: String) : TitleTarget()
    data class DeckEditor(val game: String) : TitleTarget()
    data class Collection(val game: String) : TitleTarget()
    data class Options(val game: String) : TitleTarget()

    /** "Salir" finishes back to the game-select launcher. */
    object Exit : TitleTarget()
}

/**
 * Title menu navigation + per-entry chrome-art mapping (S11.1/T11b);
 * JVM-testable, [TitleActivity] only renders what this returns.
 */
class TitlePresenter(private val game: String) {

    val entries: List<TitleEntry> = TitleEntry.values().toList()

    fun targetFor(entry: TitleEntry): TitleTarget = when (entry) {
        TitleEntry.DUEL -> TitleTarget.StartRps(game)
        TitleEntry.DECK_BUILD -> TitleTarget.DeckEditor(game)
        TitleEntry.CARD_LIST -> TitleTarget.Collection(game)
        TitleEntry.OPTIONS -> TitleTarget.Options(game)
        TitleEntry.EXIT -> TitleTarget.Exit
    }

    /**
     * Menu-button art for [entry], relative to the pack's
     * `chrome/<y|k|j>/` tree; null = the screen falls back to a styled
     * text button.
     *
     * Inventory evidence (title folders of the 3 bundles): only the
     * "Modo Duelo" entry ships dedicated art (`menu_e_duel.bmp`, both in
     * yugi `y/` and kaiba `k/`). Joey's `j/title` folder carries the
     * `menu_e_ani*` animation frames but NO `menu_e_duel.bmp`, so joey
     * falls back to a text button for that entry too.
     */
    fun menuArt(entry: TitleEntry): String? = when (entry) {
        TitleEntry.DUEL -> if (game == "joey") null else "title/menu_e_duel.bmp"
        else -> null
    }
}

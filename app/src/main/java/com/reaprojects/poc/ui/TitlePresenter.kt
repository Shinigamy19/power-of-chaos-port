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

/** Horizontal slice of the menu block assigned to one entry (fractions of block height). */
data class MenuRow(val top: Float, val bottom: Float)

/**
 * Title menu navigation + ORIGINAL menu-block art mapping (S11.1/T11b,
 * art fidelity T12); JVM-testable, [TitleActivity] only renders what
 * this returns.
 *
 * T12 inventory evidence (all three bundles' `chrome/<y|k|j>/title/`,
 * decoded visually — the old "per-entry art" reading was wrong):
 * - `menu_{e,f,g,i,s}_ani0` = ONE block image with ALL FIVE Spanish
 *   entry labels baked in (yugi/kaiba 347x240, joey 400x250);
 *   `ani1..6` = glow ANIMATION frames of the same block (verified: the
 *   five text bands sit at identical screen positions in `ani0` and
 *   `ani1`, title.txt coords overlap), NOT 7 entry slots.
 * - `menu_*_duel` (yugi/kaiba) and `menu_*_d_ani*` (all games) are the
 *   DUEL MODE SUBMENU ("DUELO INDIVIDUAL / TORNEO / MODO REPETICIÓN /
 *   TUTORIAL", joey adds a rank banner + "Duelo LAN") — `_d` = duel,
 *   not "pressed" — so that family is unusable as entry art and stays
 *   unused here (the port goes Modo Duelo → RPS without a submenu).
 * - Because the block carries the labels, the mapping is
 *   entry → ROW SLICE of the shared block; the fallback chain is
 *   block(Spanish) → block(English) → null = [TitleActivity]'s styled
 *   text-button column.
 *
 * Row bounds = midpoints between the bright text bands measured in each
 * game's packed `menu_s_ani0` (bright-band rows, ornamental edge bands
 * excluded): yugi bands 37-59/74-99/111-132/146-168/184-208 of 240,
 * kaiba 28-50/68-90/108-130/148-170/188-210 of 240, joey
 * 8-51/63-85/109-137/156-185/207-235 of 250.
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
     * Whole-menu block art candidates, relative to the pack's
     * `chrome/<y|k|j>/` tree, most-preferred first. All three packs
     * ship `menu_s_ani0` (Spanish = the port's language, L27) and
     * `menu_e_ani0`; empty result = the screen falls back to styled
     * text buttons.
     */
    fun menuBlock(): List<String> = listOf("title/menu_s_ani0", "title/menu_e_ani0")

    /**
     * Glow frame shown while a row is pressed (down state). The `_d`
     * family is NOT the pressed variant (it is the duel submenu, see
     * the class doc), so the press feedback uses `ani1` — the first
     * glow frame of the SAME block, whose five text bands align with
     * `ani0`'s (verified per game).
     */
    fun menuBlockPressed(): List<String> = listOf("title/menu_s_ani1", "title/menu_e_ani1")

    /** Row slice owned by [entry]; defined for every entry of every game. */
    fun rowFor(entry: TitleEntry): MenuRow {
        val bounds = when (game) {
            "kaiba" -> floatArrayOf(0f, 0.2458f, 0.4125f, 0.5792f, 0.7458f, 1f)
            "joey" -> floatArrayOf(0f, 0.207f, 0.394f, 0.587f, 0.783f, 1f)
            else -> floatArrayOf(0f, 0.2802f, 0.4333f, 0.5802f, 0.7354f, 1f)
        }
        val ordinal = entry.ordinal
        return MenuRow(bounds[ordinal], bounds[ordinal + 1])
    }
}

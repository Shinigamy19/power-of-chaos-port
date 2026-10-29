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

/**
 * One entry of the DUEL MODE SUBMENU that the original opens when
 * MODO DUELO is clicked (T14; the user demonstrated the original's
 * behavior with a screenshot). Painted labels, as painted in the art:
 * yugi/kaiba "DUELO INDIVIDUAL / TORNEO / MODO REPETICIÓN / TUTORIAL";
 * joey paints the same first three plus "Duelo LAN entre 2 jugadores"
 * (no Tutorial row) and a baked copper "Rango del Duelista" rank plate
 * that is display-only, not a row.
 *
 * [label] carries the natural-case string used for `contentDescription`
 * (accessibility + uiautomator, same pattern as T12).
 */
enum class DuelEntry(val label: String) {
    INDIVIDUAL("Duelo Individual"),
    TORNEO("Torneo"),
    REPLAY("Modo Repetición"),
    TUTORIAL("Tutorial"),
    LAN("Duelo LAN entre 2 jugadores"),
}

/** Navigation target of one title-menu entry. */
sealed class TitleTarget {
    /** MODO DUELO opens the duel-mode submenu (T14), not the RPS yet. */
    data class OpenDuelSubmenu(val game: String) : TitleTarget()

    /** "Duelo Individual" goes through the RPS first (S11.6), then the duel. */
    data class StartRps(val game: String) : TitleTarget()

    data class OpenReplay(val game: String) : TitleTarget()

    /**
     * Engine-scope mode not built yet (tournament ladder, replay
     * recording, scripted tutorial): the screen shows the honest
     * "Próximamente" dialog instead of dead navigation.
     */
    data class ComingSoon(val game: String, val label: String) : TitleTarget()

    /**
     * "Duelo LAN entre 2 jugadores" (S18/T55): opens the LAN lobby
     * ([com.reaprojects.poc.ui.LanLobbyActivity]) for THIS game's pack -
     * the row exists in the original yugi/kaiba submenu art and was a
     * "Próximamente" until LAN play was built.
     */
    data class OpenLanLobby(val game: String) : TitleTarget()

    data class DeckEditor(val game: String) : TitleTarget()
    data class Collection(val game: String) : TitleTarget()
    data class Options(val game: String) : TitleTarget()

    /** "Salir" finishes back to the game-select launcher. */
    object Exit : TitleTarget()
}

/** Horizontal slice of the menu block assigned to one entry (fractions of block height). */
data class MenuRow(val top: Float, val bottom: Float)

/**
 * Where a press-glow frame is placed OVER the rest art, as fractions
 * of the rest block (left, top, right, bottom). Measured from the
 * `title.txt` anchors: the glow frames of yugi/kaiba are SMALLER than
 * the rest block and sit at a different origin, so they are overlays,
 * not full replacements; joey's glow frames are same-size/same-anchor
 * (full replacement - the rect covers the whole block). Used by both
 * blocks: [TitlePresenter.duelGlowRect] (submenu) and
 * [TitlePresenter.menuGlowRect] (main block, T16).
 */
data class DuelGlowRect(val left: Float, val top: Float, val right: Float, val bottom: Float)

/**
 * Title menu navigation + ORIGINAL menu-block art mapping (S11.1/T11b,
 * art fidelity T12, duel submenu T14); JVM-testable, [TitleActivity]
 * only renders what this returns.
 *
 * T12 inventory evidence (all three bundles' `chrome/<y|k|j>/title/`,
 * decoded visually — the old "per-entry art" reading was wrong):
 * - `menu_{e,f,g,i,s}_ani0` = ONE block image with ALL FIVE Spanish
 *   entry labels baked in (yugi/kaiba 347x240, joey 400x250);
 *   `ani1..6` = glow ANIMATION frames of the same block (verified: the
 *   five text bands sit at identical screen positions in `ani0` and
 *   `ani1`, title.txt coords overlap), NOT 7 entry slots.
 * - `menu_*_duel` (yugi/kaiba) and `menu_*_d_ani*` (all games) are the
 *   DUEL MODE SUBMENU — `_d` = duel, not "pressed" — now implemented:
 *   see [duelBlock]/[duelBlockPressed]/[duelRowFor].
 *
 * T14 submenu inventory evidence (CP932 `title.txt` + PIL crop reads
 * of the packed BMPs, all three bundles):
 * - Rest art: yugi `menu_s_duel` 347x216 @227343, kaiba `menu_s_duel`
 *   347x240 @227330 (same anchor as the main block, same centering);
 *   joey has NO `_duel` file — its `menu_s_d_ani0` 400x250 @200320 IS
 *   the rest frame.
 * - Press glow `menu_s_d_ani1..6`: yugi 347x148 @227378 (overlay at
 *   +35y), kaiba 353x198 @224350 (overlay at -3x/+20y, 6px wider —
 *   the T12 "kaiba glow +2%" residual repeats here), joey 400x250
 *   @200320 (same-size frames). Rects pinned by [duelGlowRect].
 * - Text bands (bright rows, ornamental edges excluded): yugi
 *   44-64/81-104/117-137/149-178 of 216, kaiba 39-60/84-109/131-152/
 *   176-199 of 240; joey gold plates 0-42/51-93/150-192/200-242 of
 *   250 with chain-link gaps at 43-50/94-106/140-149/193-199 and the
 *   copper "Rango del Duelista" rank plate baked at 107-139
 *   (title.txt: `d_lv0.bmp 334431` = the original's dynamic rank
 *   overlay; display-only here).
 *
 * Main-block row bounds = midpoints between the bright text bands
 * measured in each game's packed `menu_s_ani0` (bright-band rows,
 * ornamental edge bands excluded): yugi bands 37-59/74-99/111-132/
 * 146-168/184-208 of 240, kaiba 28-50/68-90/108-130/148-170/188-210
 * of 240, joey 8-51/63-85/109-137/156-185/207-235 of 250.
 *
 * Back contract (T14): inside the submenu, the system back (gesture or
 * KEYCODE_BACK) closes it back to the main block — [onBack] returns
 * true when consumed, false at the main block where the system's
 * default (finish) applies. The submenu needs no painted "Atrás"
 * affordance: none of the three submenu arts has a back slot (yugi's
 * borders are hieroglyphs, kaiba's a plain frame, joey's plates fill
 * the block edge to edge).
 */
class TitlePresenter(private val game: String) {

    val entries: List<TitleEntry> = TitleEntry.values().toList()

    /** Submenu rows of this game, in painted order (see [DuelEntry]). */
    val duelEntries: List<DuelEntry> = when (game) {
        "joey" -> listOf(
            DuelEntry.INDIVIDUAL,
            DuelEntry.TORNEO,
            DuelEntry.REPLAY,
            DuelEntry.LAN,
        )
        else -> listOf(
            DuelEntry.INDIVIDUAL,
            DuelEntry.TORNEO,
            DuelEntry.REPLAY,
            DuelEntry.TUTORIAL,
        )
    }

    /** Whether the duel submenu is currently shown (T14 state machine). */
    var submenuOpen: Boolean = false
        private set

    /** MODO DUELO was clicked: the screen swaps to the submenu block. */
    fun openDuelSubmenu() {
        submenuOpen = true
    }

    /**
     * System back inside the submenu: closes it back to the main block
     * and reports the event consumed; at the main block reports false
     * so the caller falls through to the system default (finish).
     */
    fun onBack(): Boolean {
        if (!submenuOpen) return false
        submenuOpen = false
        return true
    }

    fun targetFor(entry: TitleEntry): TitleTarget = when (entry) {
        TitleEntry.DUEL -> TitleTarget.OpenDuelSubmenu(game)
        TitleEntry.DECK_BUILD -> TitleTarget.DeckEditor(game)
        TitleEntry.CARD_LIST -> TitleTarget.Collection(game)
        TitleEntry.OPTIONS -> TitleTarget.Options(game)
        TitleEntry.EXIT -> TitleTarget.Exit
    }

    /**
     * Destination of one submenu row: Duelo Individual keeps the RPS flow
     * and Duelo LAN opens the two-phone lobby (S18/T55); the remaining
     * painted modes are engine scope that does not exist yet (tournament
     * ladder, replay recording, scripted tutorial) and map to the honest
     * "Próximamente" dialog.
     */
    fun duelTargetFor(entry: DuelEntry): TitleTarget = when (entry) {
        DuelEntry.INDIVIDUAL -> TitleTarget.StartRps(game)
        DuelEntry.LAN -> TitleTarget.OpenLanLobby(game)
        DuelEntry.REPLAY -> TitleTarget.OpenReplay(game)
        else -> TitleTarget.ComingSoon(game, entry.label)
    }

    /**
     * Honest dialog body for an unbuilt mode: names the exact feature
     * that is missing instead of dead navigation. Pinned by tests.
     */
    fun soonMessage(entry: DuelEntry): String = when (entry) {
        DuelEntry.TORNEO ->
            "El modo Torneo aún no está implementado en este port: falta el llavero de torneo."
        DuelEntry.REPLAY ->
            "El modo Repetición aún no está implementado en este port: " +
                "falta la grabación y reproducción de duelos."
        DuelEntry.TUTORIAL ->
            "El modo Tutorial aún no está implementado en este port: " +
                "falta el guion de tutorial del original."
        DuelEntry.LAN ->
            error("Duelo LAN navega al lobby de red, nunca a Próximamente")
        DuelEntry.INDIVIDUAL ->
            error("Duelo Individual navega al RPS, nunca a Próximamente")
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
     * Frame coords of the main block's top-left corner (T15), the
     * packed CP932 `title.txt` anchor — see [Games.menuBlockOrigin]
     * for the per-game evidence. [TitleActivity] anchors the block
     * here on the fullscreen-stretched canvas instead of the T12
     * centered column, which overlapped yugi's baked-in logo.
     */
    fun blockOrigin(): Games.BlockOrigin = Games.menuBlockOrigin(game)

    /**
     * Glow frame shown while a row is pressed (down state) of the MAIN
     * block: `ani1` — the first glow frame of the SAME block, whose
     * five text bands align with `ani0`'s (verified per game). T16: it
     * is shown as an OVERLAY at [menuGlowRect], never as a full-image
     * replacement — yugi's and kaiba's `ani1` frames are SMALLER than
     * the rest block and sit at their own title.txt anchors (swapping
     * the whole image replaced the block with a letterboxed glow strip,
     * the click artifact reported in all three games).
     */
    fun menuBlockPressed(): List<String> = listOf("title/menu_s_ani1", "title/menu_e_ani1")

    /**
     * Placement of the main block's `ani1` press glow OVER the rest
     * art, as fractions of the rest block (T16, same mechanism as
     * [duelGlowRect]), from the CP932 `title.txt` anchors (line 11/13):
     * - yugi `menu_?_ani1 232358` (338x185) over `ani0 227331`
     *   (347x240) -> overlay at (+5, +27):
     *   5/347, 27/240, 343/347, 212/240.
     * - kaiba `224350` (353x198) over `227330` (347x240) -> (-3, +20)
     *   with the 6px horizontal overhang (the documented kaiba +2%
     *   residual; it bleeds onto the title bg exactly like the
     *   original, so the block container must not clip it).
     * - joey `200320` (400x250) same size and anchor as its `ani0`
     *   -> full-block replacement (rect = whole block), which is what
     *   the pre-T16 image swap already rendered for joey.
     */
    fun menuGlowRect(): DuelGlowRect = when (game) {
        "kaiba" -> DuelGlowRect(-0.0086f, 0.0833f, 1.0086f, 0.9083f)
        "joey" -> DuelGlowRect(0f, 0f, 1f, 1f)
        else -> DuelGlowRect(0.0144f, 0.1125f, 0.9885f, 0.8833f)
    }

    /**
     * T18: the part of a press-glow overlay that belongs to ONE menu row.
     *
     * The packed `ani1` frames are fully opaque and their bright bands
     * light ALL FIVE rows at the same time (measured: every frame shows
     * bands at the same rows `ani0` has text). Showing the frame whole is
     * therefore what lit every button on device - the reported bug. The
     * original feedback is per row, so the overlay is sliced: [source] is
     * the vertical band of the GLOW bitmap to crop, [destination] is where
     * that band lands in BLOCK fractions. Both come from the row's own
     * slice ([rowFor]) clipped to the overlay rect, so the crop always
     * matches the pixel that would have been drawn over that row.
     */
    data class GlowSlice(val source: MenuRow, val destination: MenuRow)

    /** Glow slice for [entry] of the main block (T18). */
    fun menuGlowSlice(entry: TitleEntry): GlowSlice = glowSlice(rowFor(entry), menuGlowRect())

    /** Glow slice for [entry] of the duel submenu (T18). */
    fun duelGlowSlice(entry: DuelEntry): GlowSlice = glowSlice(duelRowFor(entry), duelGlowRect())

    private fun glowSlice(row: MenuRow, rect: DuelGlowRect): GlowSlice {
        val top = maxOf(row.top, rect.top)
        val bottom = minOf(row.bottom, rect.bottom)
        val span = (rect.bottom - rect.top).coerceAtLeast(1e-6f)
        val s0 = ((top - rect.top) / span).coerceIn(0f, 1f)
        val s1 = ((bottom - rect.top) / span).coerceIn(0f, 1f).coerceAtLeast(s0)
        return GlowSlice(MenuRow(s0, s1), MenuRow(top, bottom.coerceAtLeast(top)))
    }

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

    // --------------------------------------------------- T14 submenu

    /**
     * Duel-submenu REST art candidates, relative to `chrome/<y|k|j>/`.
     * Yugi/kaiba ship `menu_s_duel` (347x216 / 347x240); joey ships no
     * `_duel` file — its `menu_s_d_ani0` (400x250, title.txt coord
     * 200320) IS the rest frame of the submenu. Spanish first (L27),
     * `menu_e_*` as pack fallback; empty result = the screen falls back
     * to styled text buttons like the main block.
     */
    fun duelBlock(): List<String> = when (game) {
        "joey" -> listOf("title/menu_s_d_ani0", "title/menu_e_d_ani0")
        else -> listOf("title/menu_s_duel", "title/menu_e_duel")
    }

    /**
     * Frame coords of the duel-submenu block's top-left corner (T15),
     * the packed CP932 `title.txt` anchor (line 19) — see
     * [Games.duelBlockOrigin]. The submenu swaps to its OWN anchor
     * (yugi 343 below the main block's 331; kaiba/joey coincide with
     * the main block).
     */
    fun duelBlockOrigin(): Games.BlockOrigin = Games.duelBlockOrigin(game)

    /**
     * Press glow of the submenu: the `d_ani` family's first frame
     * (`menu_s_d_ani1`, English fallback), all three games. Its
     * placement over the rest art differs per game — see
     * [duelGlowRect].
     */
    fun duelBlockPressed(): List<String> =
        listOf("title/menu_s_d_ani1", "title/menu_e_d_ani1")

    /**
     * Row slice owned by [entry] of the submenu block. Measured from
     * the packed rest art (see the class doc for raw bands): yugi/kaiba
     * midpoints between text bands; joey midpoints between the
     * chain-link gaps of its gold plates. Joey's rows are NOT
     * contiguous — the baked "Rango del Duelista" rank plate owns the
     * 0.40..0.578 band and belongs to no entry (see [duelBannerBand]).
     */
    fun duelRowFor(entry: DuelEntry): MenuRow = duelRows.getValue(entry)

    private val duelRows: Map<DuelEntry, MenuRow> = when (game) {
        "kaiba" -> mapOf(
            DuelEntry.INDIVIDUAL to MenuRow(0f, 0.30f),
            DuelEntry.TORNEO to MenuRow(0.30f, 0.50f),
            DuelEntry.REPLAY to MenuRow(0.50f, 0.6833f),
            DuelEntry.TUTORIAL to MenuRow(0.6833f, 1f),
        )
        "joey" -> mapOf(
            DuelEntry.INDIVIDUAL to MenuRow(0f, 0.186f),
            DuelEntry.TORNEO to MenuRow(0.186f, 0.40f),
            DuelEntry.REPLAY to MenuRow(0.578f, 0.784f),
            DuelEntry.LAN to MenuRow(0.784f, 1f),
        )
        else -> mapOf(
            DuelEntry.INDIVIDUAL to MenuRow(0f, 0.3356f),
            DuelEntry.TORNEO to MenuRow(0.3356f, 0.5116f),
            DuelEntry.REPLAY to MenuRow(0.5116f, 0.6620f),
            DuelEntry.TUTORIAL to MenuRow(0.6620f, 1f),
        )
    }

    /**
     * Joey only: the baked copper "Rango del Duelista" plate
     * (107-139 of 250) is a duelist-RANK display in the original
     * (`d_lv0.bmp` overlays it dynamically) — not a menu row, so no
     * hit slice covers it. Null in yugi/kaiba (no such plate).
     */
    fun duelBannerBand(): MenuRow? = when (game) {
        "joey" -> MenuRow(0.40f, 0.578f)
        else -> null
    }

    /**
     * Placement of the `d_ani1` glow frame OVER the rest block, as
     * fractions of the rest block, from the `title.txt` anchors:
     * yugi overlay at (0, +35) of the 347x216 block (glow 347x148);
     * kaiba at (-3, +20) of 347x240 (glow 353x198 — 6px wider, same
     * +2% residual as kaiba's main-block ani1); joey same size/anchor
     * (full replacement — rect = whole block).
     */
    fun duelGlowRect(): DuelGlowRect = when (game) {
        "kaiba" -> DuelGlowRect(-0.0086f, 0.0833f, 1.0086f, 0.9083f)
        "joey" -> DuelGlowRect(0f, 0f, 1f, 1f)
        else -> DuelGlowRect(0f, 0.1620f, 1f, 0.8472f)
    }
}

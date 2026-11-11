package com.reaprojects.poc.ui

/**
 * T11d/S11 frame geometry for the two re-skinned screens, composed in the
 * virtual 800x600 frame and transformed with the SAME L38 full-bleed
 * per-axis policy as the duel screen ([FrameMapper]: sx = w/800,
 * sy = h/600, zero offsets; proportion-bearing children get
 * `scaleX = aspectCounter` pivot-centered). Backgrounds stretch edge to
 * edge; tiles, counters and button labels are aspect-locked.
 *
 * Evidence sources per element are documented inline: bitmap sizes read
 * from BMP headers, painted cells measured by a pixel scan of
 * `list/list_bg.bmp`, and per-slot coordinates read from the bundled
 * `deck_c` and `list` .txt configs (6-digit XXXYYY x-then-y).
 *
 * Pure Kotlin on purpose: JVM-tested (S11FrameTest), no Android deps.
 */

/**
 * S11.5 card list (`list/list_bg.bmp` + `list/list_scene.txt`).
 *
 * The 800x600 `list_bg.bmp` paints the whole screen INCLUDING the card
 * grid; a pixel scan of its dark cell borders measured: first cell
 * (230,108), cell 50x71, pitch 55x87, TEN columns (borders at
 * 230/285/340/395/450/505/560/615/670/725, right edge 774), 5 rows
 * (last border y=527) -> 50 cells per page. Confirmed against the
 * original's own screen (`s9/kb_try.png`): ten card columns with faces
 * at x 233/287/343/398/453/508/563/618/672/727 and a "1 / 4" page
 * counter for the 155-card pool (155/50 = 3.1 -> 4 pages).
 * `list_scene.txt`'s `card_waku_s.bmp 230108` (the 58x80 green-chroma
 * selection frame) independently confirms the origin. T17: the pre-fix
 * 9 columns left the tenth painted column empty - the "columna de más"
 * the user reported.
 */
object CollectionFrame {

    /** Title `list_name_e.bmp` 267x68 at (6,7) - `list_scene.txt 006007`. */
    val title = FrameRect(6f, 7f, 273f, 75f)

    const val GRID_X0 = 230f
    const val GRID_Y0 = 108f
    const val CELL_W = 50f
    const val CELL_H = 71f
    const val PITCH_X = 55f
    const val PITCH_Y = 87f
    const val GRID_COLS = 10
    const val GRID_ROWS = 5

    /** 10x5 painted cells = 50 cards per page (measured, see class doc). */
    const val PAGE_SIZE = GRID_COLS * GRID_ROWS

    fun cellRect(col: Int, row: Int): FrameRect {
        val left = GRID_X0 + col * PITCH_X
        val top = GRID_Y0 + row * PITCH_Y
        return FrameRect(left, top, left + CELL_W, top + CELL_H)
    }

    /** Grid index of the painted cell containing (x,y), or null in the gutters. */
    fun cellIndex(x: Float, y: Float): Int? {
        if (x < GRID_X0 || y < GRID_Y0) return null
        val col = ((x - GRID_X0) / PITCH_X).toInt()
        val row = ((y - GRID_Y0) / PITCH_Y).toInt()
        if (col !in 0 until GRID_COLS || row !in 0 until GRID_ROWS) return null
        // Reject the gutters: cells are 50x71 inside a 55x87 pitch.
        val localX = x - (GRID_X0 + col * PITCH_X)
        val localY = y - (GRID_Y0 + row * PITCH_Y)
        if (localX >= CELL_W || localY >= CELL_H) return null
        return row * GRID_COLS + col
    }

    /**
     * `card_waku_s.bmp` 58x80 selection frame. `list_scene.txt 230108`
     * anchors it AT the cell origin in the original's uniform scale; the
     * rect is re-centered on the cell here so the L38 aspect lock (uniform
     * sy size, stretched center) still hugs the 50x71 tile instead of
     * drifting right/bottom under the non-uniform container.
     */
    fun selectionFrame(index: Int): FrameRect {
        val cell = cellRect(index % GRID_COLS, index / GRID_COLS)
        val cx = (cell.left + cell.right) / 2f
        val cy = (cell.top + cell.bottom) / 2f
        return FrameRect(cx - 29f, cy - 40f, cx + 29f, cy + 40f)
    }

    /**
     * Page arrows `pe_yaji_l1.bmp` / `pe_yaji_r1.bmp` 89x50 at the yugi
     * `list_scene.txt` coordinates 368537 / 553537.
     */
    val pagePrev = FrameRect(368f, 537f, 457f, 587f)
    val pageNext = FrameRect(553f, 537f, 642f, 587f)

    /**
     * Page-counter digit anchors: `list_scene.txt` `page_font.bmp 480561`
     * (current page) and `527561` (total); the "/" between them is PAINTED
     * in list_bg's bottom box (measured box x 464..567, y 550..595).
     * Digit cell size comes from the strip at runtime (width/10 x height).
     */
    const val PAGE_CURRENT_X = 480f
    const val PAGE_TOTAL_X = 527f
    const val PAGE_DIGIT_Y = 561f

    /**
     * Owned counter "NN / MMM" digits (get_font): yugi anchors it at
     * (761,80) - the 120px strip would overflow the right edge there, so
     * the anchor is treated as the counter's RIGHT region and the row is
     * right-aligned to [COUNTER_RIGHT]; per-game anchors live in
     * [Games.listChrome].
     */
    fun backButton(game: String): FrameRect {
        val c = Games.listChrome(game)
        val art = Games.backArtSize(game)
        return FrameRect(
            c.backX.toFloat(), c.backY.toFloat(),
            (c.backX + art.first).toFloat(), (c.backY + art.second).toFloat(),
        )
    }

    /** Detail description area: `list/list_detail.txt` null.bmp corners 011381 / 196587. */
    val detailText = FrameRect(11f, 381f, 196f, 587f)

    /** Full-card art box: the painted panel top-left of the description area; art is 200x290 native. */
    val detailArt = FrameRect(8f, 88f, 208f, 378f)

    /**
     * "Other games" toggle slot (S10): the strip between the title band and
     * the grid (title bottom 75, grid top 108), clear of the counter at the
     * right. Inference from the painted list_bg, documented as such.
     */
    val foreignToggle = FrameRect(285f, 78f, 485f, 104f)
}

/**
 * S11.4 deck construction (art under `deck_c/kabegami` plus the
 * `deck_c` button configs `btn_*.txt`).
 *
 * Layout facts from evidence:
 * - `kaban.bmp` (the list panel) is 189x600 and `right.bmp` (its
 *   scrollbar) 31x600 - `kaban_list.txt` lists them in that order, so
 *   the deck list takes the left column 0..189 and the scrollbar sits
 *   at 209..224 (~15px); a gap separates the panel (189) from the
 *   scrollbar; the browser therefore starts at x=262, right of the
 *   type-counter strip at 224..258.
 * - The `btn_*.txt` configs (6-digit XXXYYY) place Export/Import top
 *   left and Back bottom left ON that column: yugi export 007059,
 *   import 112059, back 060553 (see [Games.deckButtons]).
 * - `kabegami_c.bmp` 467x600 is the parchment wallpaper, stretched
 *   full-bleed (L38 organic-background policy). Its painted SideDeck /
 *   FusionDeck labels sit bottom-right; the painted piles never share
 *   the grid area (grid bottom ~301, piles from y~341).
 * - Screen evidence (`y_deck2.png`, 800x600): the pool grid is 10 small
 *   minis across x 262..709, 4 rows (40 cards/page); the LEFT counter
 *   strip carries the category filters (`kabegami/f_*_1.bmp` icons,
 *   e.g. Normal/Efecto/Magia/Trampa/Ritual counts with a total below);
 *   the swap arrows sit top-right (side-deck toggle); Side/Fusion
 *   counts sit bottom-left over the labels. No top pill row and no
 *   bottom Filtrar/GUARDAR/CANCELAR row exist in the original: GUARDAR
 *   stacks above Atrás on the left panel, Filtrar toggles the search
 *   strip under the grid.
 * - Tiles use `waku_l_*.bmp` 56x78 (green chroma key) - the frame that
 *   fits the 50x72 mini card art natively - drawn into the 42x62 slot
 *   (measured mini size on the screen, S19.11; the frame's screen size
 *   at 800x600 is its native size).
 */
object DeckEditorFrame {

    /** `kaban.bmp` 189x600 deck-list panel (kaban_list.txt first entry). */
    val deckListPanel = FrameRect(0f, 0f, 189f, 600f)

    /**
     * Left panel art (`kabegami_l_?.bmp` 217x600, Spanish `_s` first):
     * banner, EXPORTAR/IMPORTAR, stone texture, brown panel + its
     * scrollbar and ATRAS with eyes, all painted like the original.
     */
    val leftPanelArt = FrameRect(0f, 0f, 217f, 600f)

    /**
     * Left scrollbar: the gold `kaban_bar*` strip (18 wide) beside the
     * brown detail panel (measured gold bar x203-216, y386-540 in the
     * original capture). NOT `right.bmp` - that blue strip lives at the
     * far right edge (see [rightScrollbar]).
     */
    val listScrollbar = FrameRect(203f, 386f, 221f, 540f)

    /**
     * `right.bmp` 31x600 blue scrollbar at the screen's right edge, drawn
     * natively 1:1 (measured on the original capture: blue 776-784,
     * striped track 786-792, cyan edge 798-800).
     */
    val rightScrollbar = FrameRect(769f, 0f, 800f, 600f)

    /**
     * Wallpaper (`kabegami_c.bmp` 467x600) in (217,0)-(691,600).
     *
     * Left edge at 217, not 224: the art's own first columns ARE the
     * dark divider measured on the original (x217..222 = 000000/
     * 1C1C1D/1E2022, matching `kabegami_c` x0..3 = 0F0F10/080606).
     * Starting it at 224 left the parchment underlay showing as a flat
     * cream band between the left panel art and the wallpaper.
     *
     * It ends at 691 before the detail column: stretching it to 800
     * pushed the SideDeck/FusionDeck labels under the detail panel and
     * cut the words.
     */
    val wallpaperRect = FrameRect(217f, 0f, 691f, 600f)

    /**
     * Left panel idle composition (measured on the original capture):
     * vortex card back (18,98)-(202,378), brown detail panel
     * (18,386)-(202,540) with the gold scrollbar at its right edge, and
     * the Atrás banner below (y545+). The text list is hidden in idle
     * (the original shows the empty brown panel); [listContent] is the
     * clip for the selected-card detail when open.
     */
    val vortexRect = FrameRect(18f, 98f, 202f, 378f)
    val brownRect = FrameRect(18f, 386f, 202f, 540f)
    val listContent = FrameRect(18f, 98f, 202f, 540f)

    /** Title banner top-left: dark plaque with gold border (18,8)-(219,54). */
    val headerTitle = FrameRect(18f, 8f, 219f, 54f)

    // ----------------------------------------- left type-counter strip
    // S19.31: the category filters are the capsules PAINTED in
    // `kabegami_c.bmp` (gem on top, dark plate under it); the port only
    // paints the number on each plate. Geometry read from the art itself
    // (art x = wallpaper x - 217, 1:1 vertically):
    //   plates at art y 75-99, 122-146, 169-193, 216-240, 263-287
    //   (pitch 47, plate height 25, gem 22 above it), total plate
    //   354-378, side-deck plate 460-484, fusion-deck plate 566-590.
    const val COUNTER_X0 = 222f
    const val COUNTER_X1 = 256f
    /** Capsule top of row 0 (plate top - gem height). */
    const val COUNTER_Y0 = 53f
    const val COUNTER_H = 47f
    const val COUNTER_PITCH = 47f
    const val COUNTER_ROWS = 5
    /** Number plate inside a capsule (relative to the capsule top). */
    const val COUNTER_PLATE_TOP = 22f
    const val COUNTER_PLATE_H = 25f

    /** Normal/Efecto/Magia/Trampa/Ritual capsule (index 0..4). */
    fun counterRow(index: Int): FrameRect {
        val top = COUNTER_Y0 + index * COUNTER_PITCH
        return FrameRect(COUNTER_X0, top, COUNTER_X1, top + COUNTER_H)
    }

    /** Plate of row [index] where its count is centred. */
    fun counterPlate(index: Int): FrameRect {
        val top = COUNTER_Y0 + index * COUNTER_PITCH + COUNTER_PLATE_TOP
        return FrameRect(COUNTER_X0, top, COUNTER_X1, top + COUNTER_PLATE_H)
    }

    /** Total capsule under the five type rows (the "40" with the chain). */
    val counterTotal = FrameRect(COUNTER_X0, 331f, COUNTER_X1, 378f)

    /** Number plate of [counterTotal]. */
    val counterTotalPlate = FrameRect(COUNTER_X0, 354f, COUNTER_X1, 379f)

    // ------------------------------------------------- right-edge toggles
    /**
     * S19.29: the original's pink swap double-arrows are the `kaban.bmp`
     * top-left art (pink span x7..35, y7..29 in the 189x600 sheet).
     *
     * The capture shows magenta only (691,7)-(718,30) on 805x598, i.e.
     * 28x24 px == the 29x23 native span at 1:1 — so the sprite is NOT
     * stretched. Crop (4,4,34,28) lands at 1:1 starting on the detail
     * column's cream interior (the port's column border is at x=690).
     */
    val lateralToggle = FrameRect(688f, 4f, 722f, 32f)

    /**
     * Filtrar toggle: shows the search strip under the grid. Next to
     * the pager (the original has no such button atop the detail
     * column - only the pink swap arrows).
     */
    val filterToggle = FrameRect(454f, 406f, 514f, 434f)

    /**
     * L165 (frida capture of the original): the swap arrows EXPAND the trunk
     * by drawing the same `kaban.bmp` column 100px further left (exact
     * match, x 680 -> 580); the scrollbar strip stays put.
     */
    const val TRUNK_EXPAND_DX = -100f

    /**
     * L165: the expanded trunk's filter, `filter_mini.bmp` (113x32) pasted at
     * (620,2). It filters by CARD KIND: the big gem is every card, the 3x2
     * grid holds Normal/Effect/Fusion over Spell/Trap/Ritual (yellow, red,
     * purple / green, pink, blue: the card frame colours; normal, effect and
     * spell were checked by clicking them on the original).
     */
    val filterMini = FrameRect(620f, 2f, 733f, 34f)

    /** Hit rects of the [filterMini] gems, in frame coordinates. */
    val filterMiniHits: List<Pair<DeckCategory, FrameRect>> = run {
        val x0 = filterMini.left
        val y0 = filterMini.top
        fun cell(col: Int, row: Int) = FrameRect(
            x0 + 29f + col * 28f, y0 + row * 16f, x0 + 29f + (col + 1) * 28f, y0 + (row + 1) * 16f,
        )
        listOf(
            DeckCategory.TODAS to FrameRect(x0, y0, x0 + 29f, filterMini.bottom),
            DeckCategory.NORMAL to cell(0, 0),
            DeckCategory.EFECTO to cell(1, 0),
            DeckCategory.FUSION to cell(2, 0).copy(right = filterMini.right),
            DeckCategory.MAGIA to cell(0, 1),
            DeckCategory.TRAMPA to cell(1, 1),
            DeckCategory.RITUAL to cell(2, 1).copy(right = filterMini.right),
        )
    }

    /** L165: the sort button (`icon_sort.bmp`, 30x31 per mode) right of the gems. */
    val sortIcon = FrameRect(732f, 3f, 762f, 34f)

    /**
     * L165: expanded row pieces, row-local (rows are 56px; the mini keeps
     * [rowMini]). Name above; below it ATK / DEF in dark red, then the
     * attribute icon, the race icon and the level star with its number.
     * Spells and traps show their attribute icon plus the subtype icon.
     */
    val rowNameWide = FrameRect(46f, 9f, 176f, 26f)
    val rowAtkWide = FrameRect(34f, 31f, 71f, 49f)
    val rowSlashWide = FrameRect(71f, 31f, 77f, 49f)
    val rowDefWide = FrameRect(77f, 31f, 99f, 49f)
    val rowAttrIcon = FrameRect(104f, 31f, 120f, 47f)
    val rowRaceIcon = FrameRect(121f, 31f, 137f, 47f)
    val rowStar = FrameRect(141f, 31f, 160f, 47f)
    val rowLevel = FrameRect(160f, 29f, 176f, 49f)

    /** Scroll viewport of the right list: 9 rows of 56px (fy 88..592). */
    val detailScrollBox = FrameRect(687f, 88f, 800f, 592f)

    /**
     * S19.29: the original's filter modal, asset `deck_c/filter_small_?/
     * w_filter_small.bmp` (385x121), centred on the 800x600 frame the way
     * `FUN_00455380` places it (x = centreX - 385/2, y = centreY - 121/2).
     */
    val filterPanel = FrameRect(207f, 239f, 592f, 360f)

    /**
     * The six green plaques painted in [filterPanel], panel-relative
     * (x, y, w, h), template-matched against `w_filter_small.bmp`:
     * left column Nombre/ATK/DEF, right column Tipo/Atributo/Nivel.
     * These are the `filters_btn_*` hit targets (99x27, 92x27, 124x27).
     */
    private val FILTER_SLOTS = arrayOf(
        floatArrayOf(71f, 13f, 99f, 27f),
        floatArrayOf(71f, 46f, 99f, 27f),
        floatArrayOf(71f, 81f, 99f, 27f),
        floatArrayOf(224f, 13f, 92f, 27f),
        floatArrayOf(208f, 46f, 124f, 27f),
        floatArrayOf(224f, 81f, 92f, 27f),
    )

    /** Absolute frame rect of filter plaque [index] (0..5). */
    fun filterSlotRect(index: Int): FrameRect {
        val slot = FILTER_SLOTS[index]
        return FrameRect(
            filterPanel.left + slot[0],
            filterPanel.top + slot[1],
            filterPanel.left + slot[0] + slot[2],
            filterPanel.top + slot[1] + slot[3],
        )
    }

    // ------------------------------------------- right detail stat column
    // S19.12: the original's right column (assets `kaban_detail.txt` +
    // `detail_bar.txt`): a scrollable list of the DECK as rows
    // (card mini + ATK/DEF, blank for spells/traps), with the `bar*` art
    // scrollbar (bar_up/bar_down 16x14 arrows + bar/bar_long track/thumb).
    // Deck evidence: all five stat rows visible in y_deck2.png are deck
    // cards (Trap Master 500/1100, Ansatsu 1700/1200, Mammoth/Silver Fang
    // 1200/800, Summoned Skull 2500/1200) and bar_long (135px) is the thumb
    // for a ~40-row list (11 visible / 0.265 ~= 41), not the 155-row trunk.
    // In the port the grid is the pool (accepted S19.4 model), so the
    // column shows the deck as its stat view, synced with the left list.
    /** Detail panel: rows area (scrollbar strip is its right 16px). */
    val detailPanel = FrameRect(690f, 64f, 800f, 600f)

    /**
     * Txx: the original's right column is `kaban.bmp` blitted 1:1 FIXED at
     * (680,0) - measured on the original captures: the column is byte-identical
     * to the kaban sheet in every scroll state (the parchment column with the
     * row separators baked in). No per-row slot backgrounds and no flat fill.
     */
    val kabanColumn = FrameRect(680f, 0f, 869f, 600f)

    /**
     * The top row slot above the rows' viewport (fy 32..88). L165: the
     * original draws the FIRST visible item here (at first=0 that is the
     * first card: "Agujero de trampa" with its name in the expanded trunk);
     * the viewport below continues with the next items. It is an ordinary
     * row: same pieces and the same taps as [DETAIL_ROW_H] rows.
     */
    val detailTopZone = FrameRect(687f, 32f, 800f, 88f)

    /** The row-local mini rect (the original's mini at fx 687..721, row+7..+57). */
    val rowMini = FrameRect(0f, 7f, 35f, 57f)

    /**
     * Row-local ATK/DEF digit boxes (measured on the original's trunk:
     * right edge fx 758, `500` at fy 163..176 and `1100` at 180..193 for a
     * row whose mini starts at fy 152).
     */
    val rowAtk = FrameRect(48f, 18f, 71f, 31f)
    val rowDef = FrameRect(48f, 35f, 71f, 48f)

    /** The thumb's home rect (18x68 at 777,63; the original's thumb fx 777..794). */
    val detailThumbRect = FrameRect(777f, 63f, 795f, 131f)

    /** One detail row: the card mini plus ATK/DEF digits ([rowAtk]/[rowDef]). */
    const val DETAIL_ROW_H = 56f
    const val DETAIL_ROW_PITCH = 56f
    /**
     * Scrollbar arrows: `bar_up`/`bar_down` 16x14 at native size,
     * coinciding with the red arrows painted in `right.bmp`
     * (bands y50-62 and y569-581).
     */
    val detailScrollUp = FrameRect(776f, 49f, 792f, 63f)
    val detailScrollDown = FrameRect(776f, 568f, 792f, 582f)
    /** Scrollbar track art between the arrows (`bar`/`bar_long`, FIT_XY). */
    val detailTrack = FrameRect(776f, 63f, 792f, 568f)

    const val GRID_X0 = 266f
    const val GRID_Y0 = 26f
    const val GRID_COLS = 10
    const val GRID_ROWS = 4

    /**
     * Original pool cards are FULL cards (name + art + text box), not
     * mini thumbnails: measured on the original capture (border-color
     * scan): left edges 267,306,345,...618 (pitch 39, width 39 touching),
     * row tops 26,121,216,311 (pitch 95), bottom 93 (height 68). Span
     * x266-656, y26-379. The old 42x62 mini + waku frame + count strip
     * read as a different screen.
     */
    const val TILE_W = 39f
    const val TILE_H = 68f
    const val TILE_PITCH_X = 39f
    const val TILE_PITCH_Y = 95f

    /** Count strip under each tile ("poseidas - en mazo"). */
    const val TILE_COUNT_H = TILE_PITCH_Y - TILE_H   // 27 frame px

    const val PAGE_SIZE = GRID_COLS * GRID_ROWS     // 40

    fun tileRect(col: Int, row: Int): FrameRect {
        val left = GRID_X0 + col * TILE_PITCH_X
        val top = GRID_Y0 + row * TILE_PITCH_Y
        return FrameRect(left, top, left + TILE_W, top + TILE_H)
    }

    /** Pager under the grid (horizontal; the right edge belongs to the detail column). */
    val pagePrev = FrameRect(266f, 406f, 304f, 434f)
    val pageLabel = FrameRect(308f, 406f, 408f, 434f)
    val pageNext = FrameRect(412f, 406f, 450f, 434f)

    /** GUARDAR stacks above Atrás on the left panel (95x39 like the back art). */
    val buttonSave = FrameRect(60f, 506f, 155f, 545f)

    /** Side-deck count plate (painted gold oval in `kabegami_c`, art y 460-484). */
    val sideCount = FrameRect(222f, 460f, 256f, 485f)

    /** Fusion-deck count plate (painted gold oval, art y 566-590). */
    val fusionCount = FrameRect(222f, 566f, 256f, 591f)
    /** First fusion card mini shown beside its count. */
    val fusionMini = FrameRect(264f, 543f, 306f, 600f)
}

/**
 * S19.14 deck-editor dialogs (original `deck_c` art): the success window
 * (`export/w_success_s.bmp` 386x88) after saving/exporting/importing, and
 * the warning window (`warning/w_warning_s.bmp` 344x192, placed at
 * (53,45) by `warning.txt`) for invalid decks / bad files. The original's
 * file-browser dialogs (w_export/w_import lists) are NOT ported: the
 * Android SAF picker covers browsing (S19.9) - these two windows are the
 * outcomes the original shows as windows. Button coords are
 * window-relative (parsed from the dlg_*.txt 6-digit XXXYYY configs); the
 * dialog builder scales them by the display.
 */
object DeckDialogFrame {

    /** `w_success_s.bmp` 386x88, centered (the original centers dialogs). */
    val successWindow = FrameRect(207f, 256f, 593f, 344f)

    /** `success_o_1.bmp` 75x20 at `dlg_ok_ok_export.txt` 155056. */
    val successOk = FrameRect(207f + 155f, 256f + 56f, 207f + 155f + 75f, 256f + 56f + 20f)

    /** `w_warning_s.bmp` 344x192 at `warning.txt` 053045. */
    val warningWindow = FrameRect(53f, 45f, 53f + 344f, 45f + 192f)

    /** Warning message area (measured on the window art: the dark panel). */
    val warningMessage = FrameRect(53f + 25f, 45f + 55f, 53f + 300f, 45f + 150f)

    /** `success_o_1.bmp` at `dlg_text_ok.txt` 135158 (dismiss). */
    val warningOk = FrameRect(53f + 135f, 45f + 158f, 53f + 135f + 75f, 45f + 158f + 20f)

    /** Port-only second button (Guardar igual), no original art. */
    val warningForce = FrameRect(53f + 225f, 45f + 158f, 53f + 225f + 75f, 45f + 158f + 20f)
}

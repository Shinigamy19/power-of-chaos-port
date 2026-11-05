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
 *   at 189..220; the browser therefore starts at x=230, the same x the
 *   list screen's painted grid starts at.
 * - The `btn_*.txt` configs (6-digit XXXYYY) place Export/Import top
 *   left and Back bottom left ON that column: yugi export 007059,
 *   import 112059, back 060553 (see [Games.deckButtons]).
 * - `kabegami_c.bmp` 467x600 is the parchment wallpaper, stretched
 *   full-bleed (L38 organic-background policy). Measured pixel scan (S19.1):
 *   its painted Deck / SideDeck / FusionDeck piles land at x 617..788
 *   (360 * 800/467 = 617) and y 341..600 after the stretch, so the tile
 *   grid must never cross x=617.
 * - Tiles use `waku_l_*.bmp` 56x78 (green chroma key) - the frame that
 *   fits the 50x72 mini card art natively - drawn into the 60x78 slot
 *   (4 frame px of horizontal stretch on the border only).
 */
object DeckEditorFrame {

    /** `kaban.bmp` 189x600 deck-list panel (kaban_list.txt first entry). */
    val deckListPanel = FrameRect(0f, 0f, 189f, 600f)

    /** `right.bmp` 31x600 scrollbar right of the panel. */
    val listScrollbar = FrameRect(189f, 0f, 220f, 600f)

    /**
     * Deck-list content clip: below the Export/Import buttons (btn_*.txt
     * y + art height <= 88 for every game) and above Back (y=548 min).
     * The kaban art behind is covered by an opaque parchment fill so the
     * painted slot outlines never double up under the scrolling rows.
     */
    val listContent = FrameRect(4f, 95f, 185f, 548f)

    /**
     * S19.2: three disjoint header bands, ALL starting right of the deck
     * list panel (`kaban.bmp` 189 wide + its `right.bmp` scrollbar at
     * 189..220, drawn OVER the header strip).
     *
     * The header TextViews are ASPECT-LOCKED (`lockAspect`: scaleX =
     * aspectCounter = sy/sx = 0.6 with a CENTERED pivot), so a band's
     * ON-SCREEN box is NOT its layout box: for `sx=3.0, sy=1.8` the net
     * visual box is `3*left + 0.6*W .. 3*left + 2.4*W` in device px - i.e.
     * the visual box is 1.8*W wide and shifted right by 0.6*W, while the
     * TEXT inside it shrinks by the same 0.6 and therefore still needs
     * `textWidth` LAYOUT px to fit. The band width is a LOCAL budget:
     *
     *     title  250 px = "Construcción de Deck · Yugi the Destiny"
     *     status  78 px = "40/40-60 · válido"          (10 px)
     *     legend  81 px = "poseídas · en mazo"         (9 px)
     *
     * Text widths measured with the emulator's OWN font (the image maps
     * sans-serif to the Roboto VARIABLE file, so weight 700 comes from its
     * `wght` axis) at the band's text size, and corroborated on device: the
     * old 206 px title band clipped after "…Yugi the", whose prefix
     * measures 201 px (<= 206) while the full string measures 251 (> 206) -
     * exactly the truncation the screenshot shows (S19 evidence, L94).
     *
     * Bands: title 224..480 (256 for the 251 px title, 5 px slack), status
     * 486..636 (150 for 78), legend 644..796 (152 for 81). Disjoint in
     * layout space AND in net visual space (the visual boxes are
     * 825.6..1286.4 / 1548..1818 / 2023.2..2296.8 device px at 2400x1080,
     * all clear of the scrollbar's visual right edge at 660).
     */
    val headerTitle = FrameRect(224f, 4f, 480f, 40f)
    val headerStatus = FrameRect(486f, 4f, 636f, 40f)
    val headerLegend = FrameRect(644f, 4f, 796f, 40f)

    /** Four type tabs (Monstruos / Hechizos / Trampas / Fusión), 80 wide each. */
    val tabsRow = FrameRect(230f, 44f, 550f, 74f)

    /** Filter strip (query + owned-only), hidden until Filtrar is toggled. */
    val filterStrip = FrameRect(560f, 44f, 795f, 74f)

    /** S19.10: seven kbtn categories + the side-deck yajirusi toggle. */
    const val KBTN_COUNT = 8

    fun tabRect(index: Int): FrameRect {
        val width = tabsRow.width / KBTN_COUNT
        val left = tabsRow.left + index * width
        return FrameRect(left, tabsRow.top, left + width, tabsRow.bottom)
    }

    const val GRID_X0 = 230f
    const val GRID_Y0 = 84f
    const val GRID_COLS = 6
    const val GRID_ROWS = 4

    /**
     * Tile pitch is tight on X on purpose: the aspect lock makes tiles
     * render at `W*sy` while the pitch stretches at `sx`, so a wide frame
     * gap becomes an even wider screen gap (60px at pitch 70 / sx=3.0 vs
     * sy=1.8). Pitch 64 leaves 4 frame px -> 12 screen px beside a
     * 108-px-wide tile (~11%), visually a normal grid.
     */
    const val TILE_W = 60f
    const val TILE_H = 78f
    const val TILE_PITCH_X = 64f
    const val TILE_PITCH_Y = 89f

    /** Count strip under each tile ("poseidas - en mazo", legend in the header). */
    const val TILE_COUNT_H = TILE_PITCH_Y - TILE_H   // 11 frame px

    const val PAGE_SIZE = GRID_COLS * GRID_ROWS     // 32

    fun tileRect(col: Int, row: Int): FrameRect {
        val left = GRID_X0 + col * TILE_PITCH_X
        val top = GRID_Y0 + row * TILE_PITCH_Y
        return FrameRect(left, top, left + TILE_W, top + TILE_H)
    }

    /** Page controls under the grid, left of the wallpaper labels (x>=625). */
    val pagePrev = FrameRect(230f, 444f, 262f, 474f)
    val pageLabel = FrameRect(266f, 444f, 400f, 474f)
    val pageNext = FrameRect(404f, 444f, 436f, 474f)

    /** Styled button row: Filtrar / GUARDAR / CANCELAR (no original art for these labels). */
    val buttonFilter = FrameRect(230f, 484f, 350f, 516f)
    val buttonSave = FrameRect(356f, 484f, 476f, 516f)
    val buttonCancel = FrameRect(482f, 484f, 602f, 516f)
}

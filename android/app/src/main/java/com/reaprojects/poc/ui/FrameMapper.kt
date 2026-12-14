package com.reaprojects.poc.ui

/**
 * T11c/S11 (L31 exact parity, L38 amended to FULL-BLEED): the duel
 * screen composes INSIDE a virtual 800x600 frame (the original game's
 * native resolution) and transformed ONCE onto the view with PER-AXIS
 * scale (sx = viewW/800, sy = viewH/600) - no letterbox, no offsets,
 * content origin at the screen origin. Every element still sits at the
 * coordinates measured from the original's live 800x600 capture
 * (`s9/orig_title.png`): the organic marble backgrounds stretch to fill
 * the whole screen (intended, L38) while aspect-locked children
 * counter-scale by [FrameTransform.aspectCounter] to keep their original
 * proportions at the height-based scale sy. Android touch dispatch
 * follows the view transform, so touches arrive here per axis
 * (x/sx, y/sy); [FrameTransform.toFrameX]/[toFrameY] pin that inverse
 * on the JVM.
 *
 * Pure Kotlin on purpose: JVM-tested (FrameMapperTest), no Android deps.
 */

/**
 * Full-bleed frame<->view mapping for one view size (L38): [sx] maps
 * frame x -> screen x, [sy] maps frame y -> screen y; there are NO
 * letterbox offsets (the letterbox build's `scale`/`offsetX`/`offsetY`
 * are gone with the spec change).
 */
data class FrameTransform(val sx: Float, val sy: Float) {

    /**
     * Counter-scale that restores a UNIFORM net aspect under the
     * non-uniform container: a child with scaleX = [aspectCounter]
     * (pivot centered) renders with net x-scale
     * `aspectCounter * sx == sy`, equal to its y-scale. For 2400x1080:
     * sx=3.0, sy=1.8, counter=0.6.
     */
    val aspectCounter: Float get() = sy / sx

    fun toFrameX(viewX: Float): Float = viewX / sx
    fun toFrameY(viewY: Float): Float = viewY / sy
    fun toViewX(frameX: Float): Float = frameX * sx
    fun toViewY(frameY: Float): Float = frameY * sy
}

object FrameMapper {

    const val FRAME_WIDTH = 800
    const val FRAME_HEIGHT = 600

    /**
     * Full-bleed per-axis scale: sx = viewW/800, sy = viewH/600, zero
     * offsets (L38). Requires a laid-out (positive) view size.
     */
    fun compute(viewWidth: Int, viewHeight: Int): FrameTransform {
        require(viewWidth > 0 && viewHeight > 0) {
            "view size must be laid out first: ${viewWidth}x$viewHeight"
        }
        return FrameTransform(
            viewWidth / FRAME_WIDTH.toFloat(),
            viewHeight / FRAME_HEIGHT.toFloat(),
        )
    }
}

/** Rectangle in 800x600 frame coordinates. */
data class FrameRect(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
    val centerX: Float get() = (left + right) / 2f
    val centerY: Float get() = (top + bottom) / 2f
    fun contains(x: Float, y: Float): Boolean = x >= left && x < right && y >= top && y < bottom
}

/**
 * Every duel-screen element at its ORIGINAL coordinates, measured from
 * the live capture of the installed game at exactly 800x600
 * (`s9/orig_title.png`, L31). Sources per element:
 *
 * - Left assembly: `duel/detail/detail.bmp` is exactly 230x600 and paints
 *   the panel frame (interior 5..205), the gold right border (215..223)
 *   and BOTH life widgets (winged orb holder + 5 canisters). The field art
 *   `duel/field/fie_normal.bmp` is exactly 570x600 -> drawn at (230,0)
 *   the two tile the whole 800-wide screen with zero remainder; this is
 *   also why the phase-pill column overlaps detail.bmp's right frame.
 * - Card art in the panel: the FULL card at NATIVE 200x290 at (5,66),
 *   uncut. Earlier revisions clipped it at 118 px wide on the belief that
 *   the reference cut the title mid-letter; the clean duel capture
 *   `s10/orig_c_frame.png` shows `Sword of Dark Destruction` whole, with
 *   the card's left edge on x=5 and its green frame from x=12, so the
 *   panel interior is 200 wide and nothing is cropped.
 * - Panel runtime art STRETCHES with the chrome (T20a rule: detail.bmp
 *   is stretched by the full-bleed transform, so the life digits, the
 *   liquid, the pills, the card, the text and the stats divider all
 *   stretch with it). Nothing inside the panel is aspect-locked: a locked
 *   child rendered only 120 of the 200 interior px wide, floating in the
 *   marble (verified on device, `s10/s7_frame.png`, card at x 45..165
 *   vs the original's 5..205). Hand-field card sprites keep their
 *   aspect lock; panel fixture content does not.
 * - Life digits: rendered as text over the canisters (measured "8000" at
 *   ~(88..160, 5..45)); `life/lp_123.bmp` (220x30 = 10 digits) exists but
 *   text rendering keeps LP exact for any value - documented deviation.
 * - Phase pills: `duel/phase/pha_{b,r}_{code}.bmp` are 360x90 sheets of
 *   8 frames of 45x90 (3D flip animation, chroma-green keyed). Frame 0 =
 *   idle, frame 1 = lit (the current phase); `b` = own turn (blue),
 *   `r` = enemy turn (red) - semantics from `phase/phase.txt` comments
 *   (自=blue own / 敵=red enemy). Pill column measured at x 113..137 with
 *   body centers y = 111/175/244/310/380/448.
 * - Phase banner: `duel/phase_name/e_<code>_<b|r>.bmp` centered at the
 *   measured banner position (the reference "Standby Phase" spans
 *   ~(285..530, 270..310), center (407,290)).
 * - Field grid (T11c-cal2 re-measure, 2x crop of the painted cells):
 *   5 zones/row; the gold frame band sits at 326..330 and PAINTED CELLS
 *   start at x=330 (not 347), with cell borders at 407/485/560/638/717
 *   -> pitch 77.4; row tops 87 (opp S/T), 189 (opp monsters), 307 (my
 *   monsters), 406 (my S/T), painted row bottoms 186/284/405/505.
 *   ZONE_HEIGHT is pinned to 96 so the inter-row seams stay un-hittable
 *   (max 3 px short of the painted bottoms - cards are drawn fit-center
 *   so the difference is invisible).
 * - Piles (T11c-cal2 re-measure on the salmon border of the back
 *   sprite; L34 was right, the L32 table was wrong in 3 of 4): four
 *   50x72 backs arranged DIAGONALLY - opp deck (257,96)-(307,168),
 *   opp GY (735,104)-(785,176), my deck (743,416)-(793,488), my GY
 *   (265,424)-(315,496). Counts render under each pile like the
 *   original ("34" under the opp deck, "33" under the my deck, ghost
 *   digits under the GYs).
 * - Own hand (T11c-cal2 re-measure): art 93x135 at x0=271, pitch 103,
 *   top y=529 (card frame grey border starts ~269-271, art 273..365,
 *   10 px seam, next art 376; top border ~526, art from ~531; 93x135
 *   keeps the native 200x290 aspect). The row is CUT at the frame
 *   bottom exactly like the original. Scrollable past the cap.
 * - Opponent hand: 67x60 backs at y=-8 (top cut, like the original),
 *   x0=247 pitch 75 - measured (L32; NOT re-measured in T11c-cal2 - see
 *   the task log: a 2x crop suggests ~99 wide at pitch 111 from x=309,
 *   left as a declared parity gap).
 */
object DuelFrame {

    const val DETAIL_PANEL_WIDTH = 206
    const val DETAIL_ART_WIDTH = 230
    const val FIELD_ART_X = 230
    const val FIELD_ART_WIDTH = 570

    /**
     * Card art slot in the panel: the native 200x290 card at (5,66),
     * measured off the clean duel capture (`orig_c_frame.png`): the card's
     * outer edge starts on x=5/y=66 and its bottom edge ends on y=356, with
     * `detail.bmp`'s divider line on row 362 directly underneath.
     */
    val DETAIL_CARD = FrameRect(5f, 66f, 205f, 356f)

    /** Text block: x 6, name from 368, description from 406, ~20 px pitch. */
    const val DETAIL_TEXT_LEFT = 6f
    const val DETAIL_TEXT_WIDTH = 176f
    const val DETAIL_NAME_TOP = 368f
    const val DETAIL_NAME_HEIGHT = 34f
    const val DETAIL_DESC_TOP = 406f
    const val DETAIL_DESC_BOTTOM = 492f

    /**
     * Stats block, measured on the captures with a MONSTER in the panel
     * (`s9/o_now.png`, `s9/orig_b.png`): the game draws `line.bmp` (177x1
     * pure white) at y=512 and the ATAQUE/DEFENSA line at y 515..523.
     * Spell cards show neither (`s9/orig_c.png` has no divider at 512).
     * The line is RIGHT-anchored: its ink ends at x=179 in both samples,
     * so the text box runs to 179 and the view right-aligns inside it.
     */
    val DETAIL_STATS_DIVIDER = FrameRect(7f, 512f, 184f, 513f)
    const val DETAIL_STATS_TOP = 514f
    const val DETAIL_STATS_RIGHT = 179f

    /**
     * T29: the detail panel's own scrollbar TRACK. `duel/detail/scroll_bar.bmp`
     * is 48x162: columns x0..15 are a full-height stone track (zero pure-black
     * pixels, so a black chroma key is safe) and columns x16..47 carry the
     * up/down arrows on a pure-black matte. Both original demo captures
     * (`s10/orig_c_frame.png`, `s10/orig_state.png`) show the same IDENTICAL
     * stone band in the panel at the measured slot below - byte-equal from
     * y=362 down, i.e. static, and with NO orange arrow pixels anywhere in
     * x184..212, y340..560. So the panel blits only the track column (the
     * arrows belong to the card-list dialogs, `duel/list/list_scroll.txt`).
     * The band is stretched to this measured slot: its internal dark seams
     * land at x188/x204 and its cap frames at y~364/380/508-510 in the
     * capture; the exact source-to-slot scale is not recoverable (no
     * scroll/overflow sample exists), so the 16x162 track column is simply
     * drawn fill into 21x166.
     */
    val DETAIL_SCROLL_TRACK = FrameRect(186f, 357f, 207f, 523f)

    /**
     * T20: life widgets. `detail.bmp` paints the winged orb + five
     * canisters EMPTY; the digits and the liquid are runtime art, and the
     * game's own `duel/life/lifepoint.txt` gives their placement:
     *
     *     LP_123.bmp    220 26 563    (X, Y2P, Y1P)
     *     LP_CRYSTAL.yga 28 13 549    (X, Y2P, Y1P)
     *
     * - `lp_123.bmp` is 220x30 = TEN 22x30 glyphs (0..9) on a pure
     *   #FF0000 matte, RIGHT-aligned on X=222: the five canisters sit at
     *   x = 112 + 22*i, so a 4-digit total leaves the first one empty and
     *   fills the other four, exactly as the original capture shows.
     *   Both values were confirmed by an exhaustive alignment search
     *   against the live 800x600 capture: 100% of the glyph interiors land
     *   on the capture's dark pixels at X=222 / Y2P=26 / Y1P=563.
     * - `lp_crystal.png` is 48x43 and is NOT a solid sprite: alpha 255 on
     *   the eagle's gold ring, and the sphere interior is a hole
     *   (alpha < 200 over rows 2..37). The glass therefore draws OVER the
     *   liquid, and the liquid is clipped to that interior. Position from
     *   the same file, re-confirmed at (28,13) by placement search.
     * - The liquid RISES FROM THE BOTTOM: the capture shows a nearly full
     *   blue sphere at LP=7100 and an almost black one with a thin bottom
     *   sliver at LP=1200. Level = lp/8000 of the interior height.
     */
    object LifeFrame {

        /** Base life points; the gauge is full at this value. */
        const val MAX_LP = 8000

        const val DIGIT_WIDTH = 22f
        const val DIGIT_HEIGHT = 30f

        /** Right edge of the digit cluster (lifepoint.txt X). */
        const val DIGITS_RIGHT = 222f

        /** Digit rows (lifepoint.txt Y2P / Y1P). */
        const val DIGITS_TOP_OPP = 26f
        const val DIGITS_TOP_ME = 563f

        /** Crystal art slots (lifepoint.txt X / Y2P / Y1P, 48x43). */
        val CRYSTAL_OPP = FrameRect(28f, 13f, 76f, 56f)
        val CRYSTAL_ME = FrameRect(28f, 549f, 76f, 592f)

        /**
         * Liquid opacity over the black orb. Measured from the capture: the
         * sphere interior averages (15.1, 40.6, 69.3) at LP=7100 while
         * `lp_water.bmp`'s own body averages (21.9, 61.8, 108.2), a ratio of
         * 0.64 - so the water is blended at ~0.65 over the black hole.
         */
        const val LIQUID_ALPHA = 0.6f

        /** The five canisters start here: DIGITS_RIGHT - 5 * DIGIT_WIDTH. */
        const val DIGITS_LEFT = DIGITS_RIGHT - 5 * DIGIT_WIDTH

        /**
         * Where a game puts its `lp_123` strip: each pack's `lifepoint.txt` gives the right edge X and the
         * top Y of the 2P/1P rows, and the strip's own cell size (strip width / 10) is the glyph size.
         */
        data class DigitLayout(val right: Float, val topOpp: Float, val topMe: Float, val cellW: Float, val cellH: Float) {
            val left: Float get() = right - 5 * cellW
        }

        val YUGI_DIGITS = DigitLayout(DIGITS_RIGHT, DIGITS_TOP_OPP, DIGITS_TOP_ME, DIGIT_WIDTH, DIGIT_HEIGHT)

        /** lifepoint.txt of kaiba (143,23,561; 190x16 strip) and joey (186,1,528; 260x34 strip). */
        fun digitLayout(game: String): DigitLayout = when (game) {
            "kaiba" -> DigitLayout(143f, 23f, 561f, 19f, 16f)
            "joey" -> DigitLayout(186f, 1f, 528f, 26f, 34f)
            else -> YUGI_DIGITS
        }

        /** One digit of a life total: which glyph, and the canister it fills. */
        data class Digit(val value: Int, val index: Int, val rect: FrameRect)

        /**
         * Digits of [lp] placed RIGHT-ALIGNED across the five canisters:
         * LP 7100 -> canister 0 empty, then 7, 1, 0, 0. Values outside
         * 0..99999 are clamped, and 0 still occupies the last canister.
         */
        fun digits(lp: Int, top: Float, layout: DigitLayout = YUGI_DIGITS): List<Digit> {
            val clamped = lp.coerceIn(0, 99999)
            val text = clamped.toString()
            val first = 5 - text.length
            return text.mapIndexed { k, ch ->
                val slot = first + k
                Digit(
                    value = ch - '0',
                    index = slot,
                    rect = canisterRect(slot, top, layout),
                )
            }
        }

        /** The whole five-canister digit strip for one side. */
        fun digitsRect(top: Float, layout: DigitLayout = YUGI_DIGITS): FrameRect =
            FrameRect(layout.left, top, layout.right, top + layout.cellH)

        /** Rect of canister [index]'s digit slot (0 = leftmost). */
        fun canisterRect(index: Int, top: Float, layout: DigitLayout = YUGI_DIGITS): FrameRect {
            val left = layout.left + layout.cellW * index
            return FrameRect(left, top, left + layout.cellW, top + layout.cellH)
        }

        /** Liquid level 0..1 for [lp]; negative life reads as an empty gauge. */
        fun liquidFraction(lp: Int): Float =
            (lp.toFloat() / MAX_LP).coerceIn(0f, 1f)
    }

    /**
     * T20: the phase pills are the game's own `duel/phase/pha_s_*.bmp`
     * static sprites and `phase.txt` is their placement data - the same
     * `X(3) Y(3)` format as `lifepoint.txt`:
     *
     *     pha_s_dr.bmp 207049   -> x=207 y=49   (Draw Phase)
     *     pha_s_st.bmp 207131   -> x=207 y=131  (Standby)
     *     pha_s_m1.bmp 207213   -> x=207 y=213  (Main 1)
     *     pha_s_ba.bmp 207295   -> x=207 y=295  (Battle)
     *     pha_s_m2.bmp 207377   -> x=207 y=377  (Main 2)
     *     pha_s_en.bmp 207459   -> x=207 y=459  (End)
     *
     * Each sheet is 80x180 = four 40x90 cells: two owners (the blue-gem row
     * 0, the red-gem row 90) by two states (tan body at x=0, the whitened
     * "current phase" body at x=40). The old port drew a 45x90 frame of the
     * `pha_b_*`/`pha_r_*` FLIP-ANIMATION sheets at (111,..)-(139,..), which
     * landed mid-animation and in the middle of the panel instead of at the
     * measured column.
     */
    val PHASE_ORDER = listOf("draw", "standby", "main1", "battle", "main2", "end")
    val PHASE_CODES = mapOf(
        "draw" to "dr", "standby" to "st", "main1" to "m1",
        "battle" to "ba", "main2" to "m2", "end" to "en",
    )
    const val PILL_LEFT = 207f
    const val PILL_RIGHT = 247f
    const val PILL_TOP = 49f
    const val PILL_STEP = 82f
    const val PILL_HALF_HEIGHT = 45f

    /** Cell size inside the `pha_s_*` sheets. */
    const val PILL_CELL_WIDTH = 40f
    const val PILL_CELL_HEIGHT = 90f

    /** Joey's `phase.txt` puts 40x75 cells at (221, 82 + 75n); the other games use [PILL_TOP]/[PILL_STEP]. */
    fun pillCellHeight(game: String = ""): Float = when (game) {
        "joey" -> 75f
        "kaiba" -> 65f
        else -> PILL_CELL_HEIGHT
    }

    /** Kaiba's `ph_{b,r}_*` strips are 232x65: eight 29x65 cells at (220, 69 + 80n). */
    fun pillCellWidth(game: String = ""): Float = if (game == "kaiba") 29f else PILL_CELL_WIDTH

    fun pillTop(index: Int, game: String = ""): Float = when (game) {
        "joey" -> 82f + 75f * index
        "kaiba" -> 69f + 80f * index
        else -> PILL_TOP + PILL_STEP * index
    }

    fun phasePillRect(index: Int, game: String = ""): FrameRect {
        val top = pillTop(index, game)
        val left = when (game) {
            "joey" -> 221f
            "kaiba" -> 220f
            else -> PILL_LEFT
        }
        return FrameRect(left, top, left + pillCellWidth(game), top + pillCellHeight(game))
    }

    fun hitPhasePill(x: Float, y: Float, game: String = ""): Int? {
        for (i in PHASE_ORDER.indices) {
            if (phasePillRect(i, game).contains(x, y)) return i
        }
        return null
    }

    val BANNER_CENTER_X = 407f
    val BANNER_CENTER_Y = 290f

    const val ZONE_X0 = 330f
    const val ZONE_WIDTH = 77.4f
    const val ZONE_HEIGHT = 96f
    const val OPP_ST_TOP = 87f
    const val OPP_MON_TOP = 189f
    const val MY_MON_TOP = 307f
    const val MY_ST_TOP = 406f

    /**
     * T28 (S11.2 zone cards): cards drawn INSIDE the grid zones are the
     * 50x72 mini sprite at NATIVE size, not a fit-center of the whole
     * slot. Measured on `s10/orig_c_frame.png` (original demo with cards
     * in zone): the face-up monster in MY_MON zone 1 renders at
     * (343..394, 315..387) and the face-up spell in MY_ST zone 1 at
     * (344..394, 424..496) - both 50 wide, both centred on the slot's X
     * centre (368.7), with the sprite bottom 16 frame-px above the slot
     * bottom in the monster row (a 15 px lane holds the ATK/DEF digits,
     * glyph area measured at y 387..401) and 6 frame-px in the S/T row.
     * Both placements fall out of this one rule: bottom = slot.bottom -
     * (stats lane ? 16 : 6), top = bottom - 72. Without the measurement
     * the port fit the art into the full 77.4x96 slot (66.7x96 drawn) -
     * visibly oversized.
     */
    const val ZONE_CARD_WIDTH = 50f
    const val ZONE_CARD_HEIGHT = 72f
    const val ZONE_CARD_STATS_GAP = 16f
    const val ZONE_CARD_GAP = 6f

    fun zoneCardRect(slot: FrameRect, withStats: Boolean): FrameRect {
        val bottom = if (withStats) slot.bottom - ZONE_CARD_STATS_GAP else slot.bottom - ZONE_CARD_GAP
        val left = (slot.left + slot.right) / 2f - ZONE_CARD_WIDTH / 2f
        return FrameRect(left, bottom - ZONE_CARD_HEIGHT, left + ZONE_CARD_WIDTH, bottom)
    }

    /**
     * Defense position rotates the same native sprite into a 72x50 box about the SAME centre as the
     * upright sprite. Measured on `12-44-46` at 8.0 s (a face-down defense monster, 1.8 video px per
     * frame px): the horizontal card spans slot.top + 17.8 .. + 64.4 with the stats lane below it,
     * i.e. centred 52..55 px above the slot bottom; bottom-aligning it like the upright sprite put it
     * about 14 px too low.
     */
    fun zoneCardRotatedRect(slot: FrameRect, withStats: Boolean): FrameRect {
        val bottom = if (withStats) slot.bottom - ZONE_CARD_STATS_GAP else slot.bottom - ZONE_CARD_GAP
        val centreX = (slot.left + slot.right) / 2f
        val centreY = bottom - ZONE_CARD_HEIGHT / 2f
        return FrameRect(
            centreX - ZONE_CARD_HEIGHT / 2f, centreY - ZONE_CARD_WIDTH / 2f,
            centreX + ZONE_CARD_HEIGHT / 2f, centreY + ZONE_CARD_WIDTH / 2f,
        )
    }

    /**
     * T30: the ATK/DEF digits are GLYPHS from the shipped bitmap-font
     * sheets (`duel/font/duel_fontm_b/r/k.bmp`), not text. Each sheet is
     * 10 digits x 7px wide x 10 rows (`fontm_k` = 11 glyphs: digits + '/')
     * on the game's standard green matte (141,179,40); the glyph itself
     * carries the outline baked in. Measured on `s10/orig_c_frame.png`
     * ("2000 / 800" under MY_MON zone 1): the demo draws the 10-row sheet
     * STRETCHED to 12 rows (ink at y 393..402, sheet ink rows 1..8 -> the
     * glyph box is 7x12 anchored at top y = 392 = slot.bottom - 11 with
     * MY_MON slot-1 bottom at 403) and NOT at native height.
     *
     * Line layout measured in the same capture (slot centre 368.7):
     * ATK cluster ends at x362, the "/" dark core sits at 367..371, DEF
     * starts at 373; the whole line is 7*4 + 15 + 7*4 = 71 px wide and
     * centred on the slot's X centre. The slash zone is 15 px (4 px pad
     * + one 7 px glyph + 4 px pad).
     */
    const val STATS_GLYPH_W = 7
    const val STATS_GLYPH_SHEET_H = 10
    const val STATS_GLYPH_DRAW_H = 12
    const val STATS_TOP_GAP = 11f

    /**
     * T30 cluster offsets from the slot's X centre - MEASURED, not
     * inferred from box math: with slot centre 368.7 the demo ink is
     * ATK 335..362, slash core 367..371, DEF 373..398, i.e. the ATK
     * box starts at centre - 35, the slash glyph at centre - 3 and the
     * DEF cluster at centre + 3 (each cluster advancing at pitch
     * STATS_GLYPH_W; slash zone ends under the DEF row's outline
     * column - the original's spacing is not centered padding).
     */
    val STATS_ATK_OFFSET = -35f
    val STATS_SLASH_OFFSET = -3f
    val STATS_DEF_OFFSET = +3f

    /**
     * T31: the composed pile chassis. The piles are NOT a bare card back:
     * `duel/card/deck.bmp` / `grave.bmp` (120x82) are a pages/shelf
     * chassis around a 50x72 opening and `duel/card/deck_shadow.bmp`
     * (60x82) is the cast shadow sheet (white matte). The original duel
     * composition ("my deck" side, `s10/orig_c_frame.png`) is a 60x82
     * image built as: shadow sheet first, the pages strip (source
     * columns 0..9) at the left, the 50x10 shelf strip (source
     * x10..59, y72..81) under the back (50x72 from cards/back_mini),
     * drawn at (slot.left - 10, slot.top). That puts the pages on the
     * LEFT of MY piles (screen right edge) and - mirrored - on the
     * RIGHT of the OPP piles (screen left edge), both measured in the
     * capture (my deck pages at x736..743 minus shadow; opp deck pages
     * ending x313). The count label is centred on that 60-wide
     * composition (measured: "30" run centre ~760-763 for MY_DECK; opp
     * "31" centre 288 vs computed 287) with its duel_fonts glyph tops
     * at slot.bottom + 7 (measured white core y495..503 under MY_DECK
     * slots at 488, opp "31" ink 176..184 at 168); the digits are
     * `duel/font/duel_fonts.bmp` slices, one glyph 6x8 per counter
     * digit, white core with the black outline baked in.
     */
    const val PILE_CHASSIS_W = 60
    const val PILE_CHASSIS_H = 82
    const val PILE_PAGES_W = 10
    const val PILE_SHELF_H = 10
    const val PILE_COUNT_TOP_GAP = 7f
    const val COUNT_GLYPH_W = 6
    const val COUNT_GLYPH_H = 8

    data class ZoneRef(val player: Int, val zone: Int, val monsterRow: Boolean)

    /**
     * The pile a tap landed on: a graveyard or, with [fusion], the Fusion Deck
     * (`DuelCardTable.PILES`: fusion, deck, graveyard, banished; the deck and
     * the banished pile have no viewer here).
     */
    data class PileRef(val player: Int, val fusion: Boolean = false)

    /**
     * Where a pile's tap lands: its slot plus the 10 px the pile grows toward the
     * screen edge and up (`ClassicPile.plan`: pages go right of a right-hand pile,
     * left of a left-hand one, and every pile rises by its depth).
     */
    fun pileHitRect(slot: FrameRect): FrameRect {
        val right = (slot.left + slot.right) / 2f > 400f
        return FrameRect(
            if (right) slot.left else slot.left - PILE_DEPTH_MAX,
            slot.top - PILE_DEPTH_MAX,
            if (right) slot.right + PILE_DEPTH_MAX else slot.right,
            slot.bottom,
        )
    }

    /**
     * The Fusion Deck slot. Joey seats it 6 px off the classic spot (REA `JoeyPile.base_position`:
     * centre x 284 for the player, 766 for the rival).
     */
    fun fusionSlot(player: Int, joey: Boolean = false): FrameRect {
        val classic = if (player == 1) OPP_FUSION else MY_FUSION
        if (!joey) return classic
        val x = if (player == 1) 766f else 284f
        return FrameRect(x - 25f, classic.top, x + 25f, classic.bottom)
    }

    /** The graveyard slot; Joey's sits at centre y 366 (player) / 234 (rival). */
    fun graveSlot(player: Int, joey: Boolean = false): FrameRect {
        val classic = if (player == 1) OPP_GY else MY_GY
        if (!joey) return classic
        val y = if (player == 1) 234f else 366f
        return FrameRect(classic.left, y - 36f, classic.right, y + 36f)
    }

    /** Opponent first, like [hitZone]; graveyard before fusion deck. */
    fun hitPile(x: Float, y: Float, joey: Boolean = false): PileRef? {
        for (player in intArrayOf(1, 0)) {
            if (pileHitRect(graveSlot(player, joey)).contains(x, y)) return PileRef(player)
            if (pileHitRect(fusionSlot(player, joey)).contains(x, y)) return PileRef(player, fusion = true)
        }
        return null
    }

    /** `ClassicPile.plan`: a pile of 40 cards or more is this deep. */
    const val PILE_DEPTH_MAX = 10f

    /**
     * S20.1: the graveyard viewer's panel box in frame px. The original's
     * viewer was never captured (L88), so this is a port decision: a modal
     * list over the field, aspect-locked like every other in-duel panel, so
     * it renders at the field's 1.8x and its 12 px title comes out ~21 device
     * px - readable, unlike a 1:1 frame box would be.
     */
    const val GRAVE_LEFT = 250f
    const val GRAVE_TOP = 120f
    const val GRAVE_W = 300
    const val GRAVE_H = 360

    fun zoneRect(player: Int, zone: Int, monsterRow: Boolean): FrameRect {
        val top = when {
            player == 1 && !monsterRow -> OPP_ST_TOP
            player == 1 -> OPP_MON_TOP
            !monsterRow -> MY_ST_TOP
            else -> MY_MON_TOP
        }
        val left = ZONE_X0 + zone * ZONE_WIDTH
        return FrameRect(left, top, left + ZONE_WIDTH, top + ZONE_HEIGHT)
    }

    fun hitZone(x: Float, y: Float): ZoneRef? {
        // Opponent rows first (top of screen), then the player's.
        for (player in intArrayOf(1, 0)) {
            for (monsterRow in booleanArrayOf(true, false)) {
                for (zone in 0..4) {
                    if (zoneRect(player, zone, monsterRow).contains(x, y)) {
                        return ZoneRef(player, zone, monsterRow)
                    }
                }
            }
        }
        return null
    }

    val OPP_DECK = FrameRect(257f, 96f, 307f, 168f)
    /** Pile and field slots: `DuelGeometry` (59ba98..59bbb8) centres, 50x72 around them. */
    val OPP_GY = FrameRect(265f, 204f, 315f, 276f)
    val MY_GY = FrameRect(735f, 324f, 785f, 396f)
    val OPP_FUSION = FrameRect(735f, 104f, 785f, 176f)
    val MY_FUSION = FrameRect(265f, 424f, 315f, 496f)
    val MY_DECK = FrameRect(743f, 416f, 793f, 488f)

    /**
     * The field zones (slot 10 of the original's board), measured on the empty
     * squares of the playmat: the rival's left of its monster row, ours right
     * of ours.
     */
    val OPP_FIELD = FrameRect(735f, 204f, 785f, 276f)
    val MY_FIELD = FrameRect(265f, 324f, 315f, 396f)

    /**
     * T31: the old per-pile text anchors are GONE - the count labels now
     * come from the composed pile chassis rule: centred on the 60-wide
     * composition with top at slot.bottom + 7 (duel_fonts glyphs), so the
     * label follows the samemirroring as the art.
     */
    const val HAND_X0 = 271f

    /**
     * T38 (S14.1, measured hv201/m4, L77): the original's selected
     * hand card lifts so its top goes 529 -> ~469 (60 px) and wears
     * the celeste #5CDCE8 staple; the rail runs ~96 px down the card.
     */
    const val HAND_SELECTED_LIFT = 60f
    const val HAND_SELECTED_RAIL_H = 96f
    const val HAND_TOP = 529f
    const val HAND_WIDTH = 93f
    const val HAND_HEIGHT = 135f
    const val HAND_PITCH = 103f

    /**
     * T26 (S12.4): the row is CENTRED at 523.5 and the span follows the
     * original's measured box: `span = min((N-1) * 111 + 93, 505)`.
     * Three live original captures with the plate-band method (dark
     * boundary columns through the name-plate rows):
     *
     * - 4 cards (`s10/orig_c_frame.png`): boundaries 311,406,422,516,
     *   533,627,644,738 -> cards ~94 wide, pitch ~110.7, x0=311
     *   (centre 524) - pitch capped at ~111, span 426 < 505.
     * - 5 cards (L34): x0=271, pitch 103, span 505 (271..776).
     * - 6 cards (`s10/orig_state.png`): boundaries 272,354,436,519,601,
     *   684,778 -> pitch 82.4, last card at FULL 93 width to 778,
     *   x0=272: cards touch (pitch < 93) once the span is capped.
     *
     * The old model used a 564-wide budget (230..794): a 6-card hand
     * rendered pitch 94.2 from x0=243 instead of the original's 82.4
     * from 271. Clamps below stay as pure safety - the span formula
     * keeps every hand inside 271..776.
     */
    const val HAND_ROW_CENTRE = 523.5f
    const val HAND_ROW_MIN_LEFT = 230f
    const val HAND_ROW_MAX_RIGHT = 794f

    /** T26: the original row's fixed span (271..776) and pitch cap (4-card row). */
    const val HAND_ROW_SPAN = 505f
    const val HAND_MAX_PITCH = 111f

    fun handPitch(count: Int): Float {
        val n = count.coerceIn(1, MAX_HAND_CARDS)
        if (n <= 1) return HAND_PITCH
        val span = minOf((n - 1) * HAND_MAX_PITCH + HAND_WIDTH, HAND_ROW_SPAN)
        return (span - HAND_WIDTH) / (n - 1)
    }

    /** Left edge of a hand of [count] cards, centred and kept on screen. */
    fun handRowLeft(count: Int): Float {
        val n = count.coerceIn(1, MAX_HAND_CARDS)
        val span = (n - 1) * handPitch(n) + HAND_WIDTH
        return (HAND_ROW_CENTRE - span / 2f)
            .coerceIn(HAND_ROW_MIN_LEFT, maxOf(HAND_ROW_MIN_LEFT, HAND_ROW_MAX_RIGHT - span))
    }

    /**
     * Hard iteration cap (L35 ANR rule): no loop that generates hand
     * views may ever exceed this, whatever the state publishes.
     */
    const val MAX_HAND_CARDS = 12
    const val MAX_OPP_HAND_CARDS = 12

    /** Scroll viewport for the own-hand strip (raw frame px). */
    val HAND_VIEWPORT = FrameRect(
        HAND_ROW_MIN_LEFT, HAND_TOP - 4f,
        FrameMapper.FRAME_WIDTH.toFloat(), HAND_TOP + HAND_HEIGHT + 4f,
    )

    fun handCardRect(index: Int): FrameRect = handCardRect(index, 5)

    /** Card [index] of a hand of [count] cards; defaults to the 5-card row. */
    fun handCardRect(index: Int, count: Int = 5): FrameRect {
        val pitch = handPitch(count)
        val left = handRowLeft(count) + pitch * index
        return FrameRect(left, HAND_TOP, left + HAND_WIDTH, HAND_TOP + HAND_HEIGHT)
    }

    /**
     * Opponent hand (T20 re-measure, 3x crop of `s9/o_top.png`): five backs
     * spanning x 273..767, so width 93 and pitch 103. The original draws
     * the back at NATIVE width and CLIPS the slot 72 px tall with the
     * back's BOTTOM on the slot's bottom (T27): the visible band is the
     * card's LOWER half - vortex hole at the strip's top, arcs below,
     * KONAMI on the bottom rim (the earlier top-anchored reading showed
     * the upper half and read as upside down). The top edge of the SLOT
     * sits at y=1, one pixel under the screen edge.
     */
    const val OPP_HAND_X0 = 273f
    const val OPP_HAND_TOP = 1f
    const val OPP_HAND_WIDTH = 93f
    const val OPP_HAND_HEIGHT = 72f
    const val OPP_HAND_PITCH = 103f

    fun oppHandCardRect(index: Int): FrameRect {
        val left = OPP_HAND_X0 + OPP_HAND_PITCH * index
        return FrameRect(left, OPP_HAND_TOP, left + OPP_HAND_WIDTH, OPP_HAND_TOP + OPP_HAND_HEIGHT)
    }

    /** Bottom-right original-styled control pair (documented inference). */
    val END_CONTROLS = FrameRect(636f, 504f, 796f, 542f)
}

/**
 * T11c-cal2: the duel screen's SCREEN-space geometry, derived from
 * [FrameMapper] + [DuelFrame] through the SAME constants the Activity
 * and the Canvas layer lay out with - one source of truth for drawing,
 * hit-testing and the JVM-pinned layout tests (DuelLayoutTest).
 *
 * The rects are the RAW stretched layout (x_screen = x_frame*sx,
 * y_screen = y_frame*sy, L38 full-bleed); for the NET visual rect of an
 * aspect-LOCKED element use [DuelLayout.aspectLockedRect].
 *
 * Pure Kotlin on purpose: JVM-tested, no Android deps.
 */
data class DuelScreenRects(
    val bgFull: FrameRect,
    val fieldCanvas: FrameRect,
    val detailClip: FrameRect,
    val fieldArt: FrameRect,
    val handRow: FrameRect,
    val handFirstCard: FrameRect,
    val handSecondCard: FrameRect,
    val endPair: FrameRect,
    val oppDeck: FrameRect,
    val oppGy: FrameRect,
    val myDeck: FrameRect,
    val myGy: FrameRect,
)

object DuelLayout {

    /** Every key element's rect in VIEW pixels for one view size (RAW stretched layout). */
    fun screenRects(viewWidth: Int, viewHeight: Int): DuelScreenRects {
        val t = FrameMapper.compute(viewWidth, viewHeight)
        fun map(rect: FrameRect) = FrameRect(
            t.toViewX(rect.left), t.toViewY(rect.top),
            t.toViewX(rect.right), t.toViewY(rect.bottom),
        )
        val frame = FrameRect(0f, 0f, FrameMapper.FRAME_WIDTH.toFloat(), FrameMapper.FRAME_HEIGHT.toFloat())
        return DuelScreenRects(
            bgFull = map(frame),
            fieldCanvas = map(frame),
            detailClip = map(FrameRect(0f, 0f, DuelFrame.DETAIL_PANEL_WIDTH.toFloat(), FrameMapper.FRAME_HEIGHT.toFloat())),
            fieldArt = map(FrameRect(DuelFrame.FIELD_ART_X.toFloat(), 0f, (DuelFrame.FIELD_ART_X + DuelFrame.FIELD_ART_WIDTH).toFloat(), FrameMapper.FRAME_HEIGHT.toFloat())),
            handRow = map(DuelFrame.HAND_VIEWPORT),
            handFirstCard = map(DuelFrame.handCardRect(0)),
            handSecondCard = map(DuelFrame.handCardRect(1)),
            endPair = map(DuelFrame.END_CONTROLS),
            oppDeck = map(DuelFrame.OPP_DECK),
            oppGy = map(DuelFrame.OPP_GY),
            myDeck = map(DuelFrame.MY_DECK),
            myGy = map(DuelFrame.MY_GY),
        )
    }

    /**
     * L38 aspect lock: the NET screen rect of an element whose view got
     * `scaleX = aspectCounter` (pivot centered) inside the non-uniformly
     * scaled container. The container stretches the CENTER proportionally
     * (cx*sx, cy*sy) while the counter-scale keeps a UNIFORM visual size
     * at the height-based scale sy:
     *
     * - net width  = frameW * counter * sx = frameW * sy
     * - net height = frameH * 1        * sy = frameH * sy
     *
     * This is the geometry [DuelActivity.lockAspect] produces for views
     * and DuelView's `withAspect` canvas wrapper produces for sprites;
     * pin it against hand cards / piles in DuelLayoutTest.
     */
    fun aspectLockedRect(viewWidth: Int, viewHeight: Int, rect: FrameRect): FrameRect {
        val t = FrameMapper.compute(viewWidth, viewHeight)
        val cx = (rect.left + rect.right) / 2f
        val cy = (rect.top + rect.bottom) / 2f
        val halfW = rect.width * t.sy / 2f
        val halfH = rect.height * t.sy / 2f
        return FrameRect(
            cx * t.sx - halfW, cy * t.sy - halfH,
            cx * t.sx + halfW, cy * t.sy + halfH,
        )
    }
}

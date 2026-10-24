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
    fun contains(x: Float, y: Float): Boolean = x >= left && x < right && y >= top && y < bottom
}

/**
 * Every duel-screen element at its ORIGINAL coordinates, measured from
 * the live capture of the installed game at exactly 800x600
 * (`s9/orig_title.png`, L31). Sources per element:
 *
 * - Left assembly: `duel/detail/detail.bmp` is exactly 230x600 and paints
 *   the panel frame (0..118), the grey-marble right strip (118..230) and
 *   BOTH life widgets (winged orb holder + 5 canisters). The field art
 *   `duel/field/fie_normal.bmp` is exactly 570x600 -> drawn at (230,0)
 *   the two tile the whole 800-wide screen with zero remainder; this is
 *   also why the phase-pill column overlaps detail.bmp's right frame.
 * - Card art in the panel: full card art drawn at NATIVE 200x290 at
 *   (3,62) and CLIPPED by the 118-wide panel (the reference shows the
 *   card title cut mid-letter - evidence of native size + clip).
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

    const val DETAIL_PANEL_WIDTH = 118
    const val DETAIL_ART_WIDTH = 230
    const val FIELD_ART_X = 230
    const val FIELD_ART_WIDTH = 570

    /** Card art slot in the panel; art drawn at native size, clipped. */
    val DETAIL_CARD = FrameRect(3f, 62f, 118f, 352f)
    const val DETAIL_NAME_TOP = 356f
    const val DETAIL_DESC_TOP = 380f
    const val DETAIL_DESC_BOTTOM = 542f
    const val DETAIL_STATS_TOP = 496f

    /** Winged-orb holder in detail.bmp; the crystal art (48x43) sits on top. */
    val LP_CRYSTAL_OPP = FrameRect(14f, 4f, 62f, 47f)
    val LP_CRYSTAL_ME = FrameRect(14f, 549f, 62f, 592f)
    val LP_TEXT_OPP = FrameRect(84f, 4f, 176f, 46f)
    val LP_TEXT_ME = FrameRect(84f, 549f, 176f, 591f)

    val PHASE_ORDER = listOf("draw", "standby", "main1", "battle", "main2", "end")
    val PHASE_CODES = mapOf(
        "draw" to "dr", "standby" to "st", "main1" to "m1",
        "battle" to "ba", "main2" to "m2", "end" to "en",
    )
    val PHASE_PILL_CENTERS_Y = floatArrayOf(111f, 175f, 244f, 310f, 380f, 448f)
    const val PILL_LEFT = 111f
    const val PILL_RIGHT = 139f
    const val PILL_HALF_HEIGHT = 22f

    fun phasePillRect(index: Int): FrameRect {
        val cy = PHASE_PILL_CENTERS_Y[index]
        return FrameRect(PILL_LEFT, cy - PILL_HALF_HEIGHT, PILL_RIGHT, cy + PILL_HALF_HEIGHT)
    }

    fun hitPhasePill(x: Float, y: Float): Int? {
        for (i in PHASE_PILL_CENTERS_Y.indices) {
            if (phasePillRect(i).contains(x, y)) return i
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

    /** Card art drawn on a field slot (mini art is 50x72 -> 64x76 keeps aspect). */
    const val FIELD_CARD_WIDTH = 64f
    const val FIELD_CARD_HEIGHT = 76f

    data class ZoneRef(val player: Int, val zone: Int, val monsterRow: Boolean)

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
    val OPP_GY = FrameRect(735f, 104f, 785f, 176f)
    val MY_DECK = FrameRect(743f, 416f, 793f, 488f)
    val MY_GY = FrameRect(265f, 424f, 315f, 496f)

    /**
     * Count-label anchors (T11c-cal2): the original renders the deck
     * count centered-right below its pile and a faint graveyard count
     * near the GY pile's lower-left; these per-pile (dx, dy) offsets
     * from the pile rect reproduce the measured positions.
     */
    const val OPP_DECK_COUNT_DX = 27f
    const val OPP_DECK_COUNT_DY = 14f
    const val OPP_GY_COUNT_DX = 4f
    const val OPP_GY_COUNT_DY = 8f
    const val MY_DECK_COUNT_DX = 7f
    const val MY_DECK_COUNT_DY = 15f
    const val MY_GY_COUNT_DX = 8f
    const val MY_GY_COUNT_DY = 8f

    const val HAND_X0 = 271f
    const val HAND_TOP = 529f
    const val HAND_WIDTH = 93f
    const val HAND_HEIGHT = 135f
    const val HAND_PITCH = 103f

    /**
     * Hard iteration cap (L35 ANR rule): no loop that generates hand
     * views may ever exceed this, whatever the state publishes.
     */
    const val MAX_HAND_CARDS = 12
    const val MAX_OPP_HAND_CARDS = 12

    /** Scroll viewport for the own-hand strip (raw frame px). */
    val HAND_VIEWPORT = FrameRect(
        HAND_X0 - 10f, HAND_TOP - 4f,
        FrameMapper.FRAME_WIDTH.toFloat(), HAND_TOP + HAND_HEIGHT + 4f,
    )

    fun handCardRect(index: Int): FrameRect {
        val left = HAND_X0 + HAND_PITCH * index
        return FrameRect(left, HAND_TOP, left + HAND_WIDTH, HAND_TOP + HAND_HEIGHT)
    }

    /**
     * Opponent hand (T20 re-measure, 3x crop of `s9/o_top.png`): five backs
     * spanning x 273..767, so width 93 and pitch 103. The original draws
     * the back at NATIVE width and CLIPS the slot 72 px tall, so only the
     * top half of the vortex is visible - the earlier 67x60 fit-center
     * draw shrank the whole back into the slot and read as a different
     * game. The top edge sits at y=1, one pixel under the screen edge.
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

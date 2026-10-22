package com.reaprojects.poc.ui

/**
 * T11c/S11 (amended by L31 - exact parity): the duel screen is composed
 * INSIDE a virtual 800x600 frame (the original game's native resolution)
 * and transformed once onto the view with UNIFORM scale + centering
 * (letterbox, never stretched). Every element therefore sits at the
 * coordinates measured from the original's live 800x600 capture
 * (`s9/orig_title.png`), and Android touch dispatch follows the view
 * transform automatically.
 *
 * Pure Kotlin on purpose: JVM-tested (FrameMapperTest), no Android deps.
 */

/** Uniform frame->view mapping for one view size. */
data class FrameTransform(val scale: Float, val offsetX: Float, val offsetY: Float) {

    fun toFrameX(viewX: Float): Float = (viewX - offsetX) / scale
    fun toFrameY(viewY: Float): Float = (viewY - offsetY) / scale
    fun toViewX(frameX: Float): Float = frameX * scale + offsetX
    fun toViewY(frameY: Float): Float = frameY * scale + offsetY
}

object FrameMapper {

    const val FRAME_WIDTH = 800
    const val FRAME_HEIGHT = 600

    /**
     * s = min(w/800, h/600) plus the centering offsets of the letterboxed
     * frame. Requires a laid-out (positive) view size.
     */
    fun compute(viewWidth: Int, viewHeight: Int): FrameTransform {
        require(viewWidth > 0 && viewHeight > 0) {
            "view size must be laid out first: ${viewWidth}x$viewHeight"
        }
        val scale = minOf(viewWidth / FRAME_WIDTH.toFloat(), viewHeight / FRAME_HEIGHT.toFloat())
        val offsetX = (viewWidth - FRAME_WIDTH * scale) / 2f
        val offsetY = (viewHeight - FRAME_HEIGHT * scale) / 2f
        return FrameTransform(scale, offsetX, offsetY)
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
 * - Field grid: 5 zones/row of 76 px from x=347 (outer painted border
 *   347..726 measured), row tops 80 (opp S/T), 178 (opp monsters),
 *   307 (my monsters), 405 (my S/T) - measured from the painted zone
 *   rectangles + the played cards (my monster cell 347..423 x 307..395,
 *   opp rightmost cell 651..727 x 80..168). Residual tolerance +/-8 px.
 * - Piles: opp deck (163,93)-(233,153), opp GY (283,90)-(345,152),
 *   my deck (735,425)-(800,500), my GY (735,330)-(792,405) - measured.
 * - Own hand: cards 85x123 (full 200x290 aspect scaled) starting x=147,
 *   top y=477, pitch 87 - measured from the framed hand row; scrollable
 *   when more than 7 cards.
 * - Opponent hand: 67x60 backs at y=-8 (top cut, like the original),
 *   x0=247 pitch 75 - measured.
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

    const val ZONE_X0 = 347f
    const val ZONE_WIDTH = 76f
    const val ZONE_HEIGHT = 88f
    const val OPP_ST_TOP = 80f
    const val OPP_MON_TOP = 178f
    const val MY_MON_TOP = 307f
    const val MY_ST_TOP = 405f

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

    val OPP_DECK = FrameRect(163f, 93f, 233f, 153f)
    val OPP_GY = FrameRect(283f, 90f, 345f, 152f)
    val MY_DECK = FrameRect(735f, 425f, 800f, 500f)
    val MY_GY = FrameRect(735f, 330f, 792f, 405f)

    const val HAND_X0 = 147f
    const val HAND_TOP = 477f
    const val HAND_WIDTH = 85f
    const val HAND_HEIGHT = 123f
    const val HAND_PITCH = 87f

    fun handCardRect(index: Int): FrameRect {
        val left = HAND_X0 + HAND_PITCH * index
        return FrameRect(left, HAND_TOP, left + HAND_WIDTH, HAND_TOP + HAND_HEIGHT)
    }

    const val OPP_HAND_X0 = 247f
    const val OPP_HAND_TOP = -8f
    const val OPP_HAND_WIDTH = 67f
    const val OPP_HAND_HEIGHT = 60f
    const val OPP_HAND_PITCH = 75f

    fun oppHandCardRect(index: Int): FrameRect {
        val left = OPP_HAND_X0 + OPP_HAND_PITCH * index
        return FrameRect(left, OPP_HAND_TOP, left + OPP_HAND_WIDTH, OPP_HAND_TOP + OPP_HAND_HEIGHT)
    }

    /** Bottom-right original-styled control pair (documented inference). */
    val END_CONTROLS = FrameRect(636f, 504f, 796f, 542f)
}

package com.reaprojects.poc.ui

/**
 * T19 rock-paper-scissors screen geometry, composed in the virtual
 * 800x600 frame under the same L38 full-bleed per-axis transform as the
 * rest of the port.
 *
 * The original's `janken.txt` lists the pieces but ships NO coordinates,
 * so the composition is reconstructed from the art itself (sizes read
 * from the BMP headers) and the arithmetic closes EXACTLY on 800x600:
 * - side walls (yugi/kaiba): one 200x50 cap + one 200x100 body + one
 *   200x50 base = a 200 px band, repeated THREE times = 600 = canvas
 *   height, 200 px wide each;
 * - centre stage: `bg_top_m` 400x200 + the "Selecciona tu mano" strip
 *   400x100 + `bg_mid_m1` 400x100 + `bg_bot_m` 400x200 = 600 tall;
 * - 200 + 400 + 200 = 800 wide.
 * Joey is composed from the coordinates its own `janken.txt` does carry.
 *
 * Sized from the art:
 * - the three `jya_gu/pa/cyo_1` hand tiles are OPAQUE 200x200 images
 *   (their four corners are four different scene colors, NOT one chroma
 *   key), so they form one continuous 600-wide strip of table across
 *   the bottom band - three of them cannot fit inside the 400-wide
 *   stage without shrinking, and the original does not shrink chrome;
 * - `jya_eye_1..3` (200x200) are the opponent's eyes in the top frame;
 * - `jya_gu/pa/cyo_4` (the player's throw) and `_5` (the opponent's) ARE
 *   chroma cut-outs - black corners, transparent - so they float over
 *   the bottom band once the hands are hidden;
 * - `jya_win_?` (235x85) is the win banner;
 * - `start_first_*` / `start_second_*` are 400x200 panels: side by side
 *   they own the whole bottom band as the winner's turn-order choice.
 */
/** [front] is drawn over the rows; [belt] animates `belt1..6`, forwards (1) or backwards (-1). */
data class RpsTile(val path: String, val rect: FrameRect, val front: Boolean = false, val belt: Int = 0)

object RpsFrame {

    /**
     * S21.10/T81: the pick screen's measured GRID - four 200x200 slots per
     * row, off the original's capture (`app/build/janken_capture.mkv`, frame
     * at t=31 s): the "eyes" row sits at y 50..250 and the hands row at
     * y 360..560, four slots at ~200 px pitch across the full width (the
     * captured tiles start at x=8/208/408/608 with a ~10 px chrome margin).
     * T19/T21 had ONE eye and THREE hands; the capture shows four of each.
     */
    val eyes: List<FrameRect> = (0..3).map { i ->
        FrameRect(i * 200f, 50f, i * 200f + 190f, 250f)
    }

    /** "Selecciona tu mano" strip slot, measured at x 200..600 / y 265..330. */
    val label = FrameRect(200f, 265f, 600f, 365f)

    /** Four 200x200 opaque hand tiles in one row (measured pitch 200). */
    val hands: List<FrameRect> = (0..3).map { i ->
        FrameRect(10f + i * 200f, 360f, 200f + i * 200f, 560f)
    }

    /**
     * Reveal slots (T79): MEASURED off the original's reveal screen in the
     * janken capture (`app/build/janken_capture.mkv`, frame at t=36.6 s,
     * 800x600): the throws are STACKED and CENTRED - the rival's hand hangs
     * from the top of a black panel rotated 180 degrees with its centre at
     * x=395, and the player's rises from the bottom at x=400. T21/T22 had
     * them at 33%/69% of the width (centres 264/554), which the capture
     * disproves; X says WHO through the vertical stacking (top = rival,
     * bottom = you), not through a side.
     *
     * The black panel behind them is [REVEAL_PANEL] (180..620 x 50..550),
     * measured on the same frame.
     *
     * Slots are 110x240: the tallest cut-out is `jya_pa_5` (174x279) and
     * FIT_CENTER inside the slot keeps its aspect.
     */
    val AI_REVEAL = FrameRect(340f, 45f, 450f, 285f)
    val PLAYER_REVEAL = FrameRect(345f, 300f, 455f, 550f)

    /** Measured black backdrop of the reveal screen. */
    val REVEAL_PANEL = FrameRect(180f, 40f, 620f, 560f)

    /** The opponent's throw is drawn upside down (owner = the top side). */
    const val AI_REVEAL_ROTATION = 180f

    /** `jya_win_?` 235x85 banner, centred in the gap between the throws. */
    val winBanner = FrameRect(282.5f, 232f, 517.5f, 317f)

    /**
     * Winner's turn-order plates, 400x200 each, STACKED in the centre
     * column over the eye row (first) and the hand row (second), measured
     * off the original's footage (4:3 game window inside a 16:9 recording:
     * x 200..600, first y 50..250, second y 350..550).
     */
    val firstChoice = FrameRect(200f, 50f, 600f, 250f)
    val secondChoice = FrameRect(200f, 350f, 600f, 550f)

    /** Where the chosen plate settles before the duel: the screen centre. */
    const val CHOSEN_CENTRE_Y = 200f

    /** Status line ("¡Empate! Elige de nuevo") between banner and your throw. */
    val statusText = FrameRect(200f, 320f, 600f, 358f)

    /** Centred `jya_select2?` label size in the kaiba bundle (351x50 PNG). */
    const val KAIBA_LABEL_W = 351f
    const val KAIBA_LABEL_H = 50f

    /** Label slot; Joey's strip sits at its native y 250. */
    fun labelRect(game: String): FrameRect = when (game) {
        "joey" -> FrameRect(200f, 250f, 600f, 350f)
        else -> label
    }

    /**
     * The label art: yugi/joey bake "Selecciona tu mano" into the 400x100
     * `bg_mid_m2_s` strip, kaiba ships only the English strip plus the
     * transparent Spanish `jya_select2s` (351x50), centred on the slot.
     */
    fun labelTile(game: String): RpsTile? {
        val slot = labelRect(game)
        if (game != "kaiba") return RpsTile("janken/bg_mid_m2_s", slot)
        val cx = (slot.left + slot.right) / 2f
        val cy = (slot.top + slot.bottom) / 2f
        return RpsTile(
            "janken/jya_select2s",
            FrameRect(
                cx - KAIBA_LABEL_W / 2f, cy - KAIBA_LABEL_H / 2f,
                cx + KAIBA_LABEL_W / 2f, cy + KAIBA_LABEL_H / 2f,
            ),
        )
    }

    /**
     * `jya_gu_4` / `jya_gu_5`: the player's throw is frame 4, the AI's 5.
     * Returns a PACK-RELATIVE path (the `janken/` prefix is already inside
     * the hand tile path); prefixing it again is what kept the reveal art
     * from ever loading.
     */
    fun revealArt(handTile: String, frame: Int): String =
        handTile.removeSuffix("_1") + "_$frame"

    /** Background tiles in draw order (walls first, stage last). */
    fun backgroundTiles(game: String): List<RpsTile> =
        if (game == "joey") joeyTiles() else wallTiles()

    private fun wallTiles(): List<RpsTile> {
        val out = mutableListOf<RpsTile>()
        for (i in 0..2) {
            val y = i * 200f
            out += RpsTile("janken/bg_top_l", FrameRect(0f, y, 200f, y + 50f))
            out += RpsTile("janken/bg_mid_l", FrameRect(0f, y + 50f, 200f, y + 150f))
            out += RpsTile("janken/bg_bot_l", FrameRect(0f, y + 150f, 200f, y + 200f))
            out += RpsTile("janken/bg_top_r", FrameRect(600f, y, 800f, y + 50f))
            out += RpsTile("janken/bg_mid_r", FrameRect(600f, y + 50f, 800f, y + 150f))
            out += RpsTile("janken/bg_bot_r", FrameRect(600f, y + 150f, 800f, y + 200f))
        }
        out += RpsTile("janken/bg_top_m", FrameRect(200f, 0f, 600f, 200f))
        out += RpsTile("janken/bg_mid_m1", FrameRect(200f, 200f, 600f, 300f))
        out += RpsTile("janken/bg_mid_m1", FrameRect(200f, 300f, 600f, 400f))
        out += RpsTile("janken/bg_bot_m", FrameRect(200f, 400f, 600f, 600f))
        return out
    }

    /**
     * Joey, from its `janken.txt` coordinates and draw routine 0x45e9f0: conveyor
     * belts show through the green holes of the middle pieces, and the corner
     * columns ([RpsTile.front]) are drawn over the scrolling rows.
     */
    private fun joeyTiles(): List<RpsTile> {
        fun tile(name: String, x: Int, y: Int, w: Int, h: Int, front: Boolean = false, belt: Int = 0) = RpsTile(
            "janken/$name", FrameRect(x.toFloat(), y.toFloat(), (x + w).toFloat(), (y + h).toFloat()), front, belt,
        )
        val belts = (0..600 step 200).flatMap { x ->
            listOf(tile("belt1", x, 0, 200, 50, belt = 1), tile("belt1", x, 550, 200, 50, belt = 1))
        } + listOf(0, 600).flatMap { x ->
            listOf(tile("belt6", x, 250, 200, 50, belt = -1), tile("belt6", x, 300, 200, 50, belt = -1))
        }
        return belts + listOf(
            tile("bg_top", 106, 0, 473, 50),
            tile("bg_mid_l", 106, 269, 74, 62),
            tile("bg_mid_r", 620, 269, 90, 62),
            tile("bg_bot", 219, 550, 491, 50),
            tile("bg_mid_m1", 200, 250, 400, 100),
            tile("bg_l1", 0, 0, 107, 600, front = true),
            tile("bg_l2", 107, 444, 113, 156, front = true),
            tile("bg_r1", 710, 0, 90, 600, front = true),
            tile("bg_r2", 579, 0, 131, 184, front = true),
        )
    }

    /** Joey's turn-order plates are 300x200, flanked by upright belts. */
    fun choiceRect(game: String, first: Boolean): FrameRect {
        val base = if (first) firstChoice else secondChoice
        return if (game == "joey") FrameRect(250f, base.top, 550f, base.bottom) else base
    }

    /** The walls that hide Joey's side tiles on the turn-order screen (0x45e9f0). */
    fun choiceWalls(game: String): List<RpsTile> = if (game != "joey") emptyList() else
        listOf(50f, 350f).flatMap { y ->
            listOf(
                RpsTile("janken/bg_kabe_l", FrameRect(-1f, y, 208f, y + 200f)),
                RpsTile("janken/bg_kabe_r", FrameRect(591f, y, 800f, y + 200f)),
            )
        }

    /** Top of the hands row: Joey's belts start right under it, at y 550. */
    fun handsTop(game: String): Float = if (game == "joey") 350f else hands[0].top
}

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
 * Joey ships no `bg_*_l/r` wall family: `bg_l1` (107x600) and `bg_r1`
 * (90x600) are already full-height columns and its `bg_kabe_l/r` walls
 * (209x200) fill the band between them.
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
data class RpsTile(val path: String, val rect: FrameRect)

object RpsFrame {

    /** Opponent eye frames (`jya_eye_1..3`, 200x200) inside the top frame. */
    val eye = FrameRect(300f, 10f, 500f, 210f)

    /** "Selecciona tu mano" strip slot (400x100), centred on the stage. */
    val label = FrameRect(200f, 200f, 600f, 300f)

    /**
     * Three 200x200 opaque hand tiles in one row. They need 600 px, which
     * is wider than the 400 px stage, so the row is centred on the frame
     * (100..700) and overlaps the decorative side walls - the alternative
     * would be scaling the original chrome down, which this port does not
     * do (L49).
     */
    val hands: List<FrameRect> = listOf(
        FrameRect(100f, 384f, 300f, 584f),
        FrameRect(300f, 384f, 500f, 584f),
        FrameRect(500f, 384f, 700f, 584f),
    )

    /**
     * Reveal slots (T21): the throws are STACKED, not side by side. The
     * rival owns the TOP of this frame exactly like it owns the top of the
     * duel screen, and two upright hands next to each other never said
     * which one was whose ("como para que se entienda que mano pertenece a
     * quien"). [AI_REVEAL] therefore hangs from the top edge and
     * [AI_REVEAL_ROTATION] turns it 180 degrees so the fingers point DOWN,
     * reading as a hand coming from the opponent; [PLAYER_REVEAL] rises
     * from the bottom edge.
     *
     * T22: each hand keeps a fixed HORIZONTAL POSITION, measured off the
     * original's reveal screen (player's throw at 33% of the width, rival's
     * at 69%). Stacking them at a shared centre threw that away, so the two
     * axes now carry different information: X says WHO and the edge says
     * the same thing vertically (bottom = you, top = opponent).
     *
     * The sides are the INVERSE of the original's: the player's hand is on
     * the RIGHT (centre x=554) and the rival's on the LEFT (centre x=264).
     *
     * Slots are 200x230: the tallest cut-out is `jya_pa_5` (174x279) and
     * FIT_CENTER inside 200x230 keeps its aspect at 143x230.
     */
    val AI_REVEAL = FrameRect(164f, 0f, 364f, 230f)
    val PLAYER_REVEAL = FrameRect(454f, 370f, 654f, 600f)

    /** The opponent's throw is drawn upside down (owner = the top side). */
    const val AI_REVEAL_ROTATION = 180f

    /**
     * T51 pre-RPS intro slot (original janken "mode 6"): ONE hand at
     * x=400 with projection scale 7.0 against the three-hand row's 5.0,
     * i.e. 1.4x the 200x200 hand art = 280x280. x is the MEASURED centre
     * (400) so the slot is 260..540; the record does not fix its y, so it
     * is centred on the stage band (160..440). A tap skips the beat.
     */
    val introHand = FrameRect(260f, 160f, 540f, 440f)

    /** 7.0 / 5.0: the measured projection-scale ratio of mode 6. */
    const val INTRO_SCALE = 1.4f

    /** `jya_win_?` 235x85 banner, centred in the gap between the throws. */
    val winBanner = FrameRect(282.5f, 232f, 517.5f, 317f)

    /**
     * Winner's turn-order panels, 400x200 each, side by side. They tile
     * the bottom band and stretch with the background (like the menu
     * plates), instead of being aspect-locked free-standing sprites -
     * that is what keeps them filling the width with no seam.
     */
    val firstChoice = FrameRect(0f, 384f, 400f, 584f)
    val secondChoice = FrameRect(400f, 384f, 800f, 584f)

    /** Status line ("¡Empate! Elige de nuevo") between banner and your throw. */
    val statusText = FrameRect(200f, 320f, 600f, 358f)

    /** Centred `jya_select2?` label size in the kaiba bundle (351x50 PNG). */
    const val KAIBA_LABEL_W = 351f
    const val KAIBA_LABEL_H = 50f

    /** Label slot; joey's kabe walls push the strip down 50px. */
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
     * Joey's set has no `bg_*_l/r` wall family: two full-height columns
     * (`bg_l1` 107x600, `bg_r1` 90x600) close the sides and the 107..710
     * gap is filled with its own horizontal strips. `bg_kabe_l/r` (209x200
     * each) meet in the middle of the upper band, so every pixel of the
     * frame is covered with no hole.
     */
    private fun joeyTiles(): List<RpsTile> = listOf(
        RpsTile("janken/bg_l1", FrameRect(0f, 0f, 107f, 600f)),
        RpsTile("janken/bg_r1", FrameRect(710f, 0f, 800f, 600f)),
        RpsTile("janken/bg_top", FrameRect(107f, 0f, 710f, 50f)),
        RpsTile("janken/bg_kabe_l", FrameRect(107f, 50f, 408f, 250f)),
        RpsTile("janken/bg_kabe_r", FrameRect(409f, 50f, 710f, 250f)),
        RpsTile("janken/bg_mid_m1", FrameRect(107f, 250f, 710f, 350f)),
        RpsTile("janken/bg_mid_m1", FrameRect(107f, 350f, 710f, 450f)),
        RpsTile("janken/bg_bot", FrameRect(107f, 450f, 710f, 600f)),
    )
}

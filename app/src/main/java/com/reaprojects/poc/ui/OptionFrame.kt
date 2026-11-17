package com.reaprojects.poc.ui

import kotlin.math.roundToInt

/**
 * S11.1/T82: the OPTIONS screen geometry PER PACK, decoded from each pack's
 * shipped `title/option.txt` script (absolute coordinates, 3 digits per axis -
 * the same convention the bust-up scripts use). The three packs do NOT share
 * a layout:
 *
 * | pack | panel | WINDOW (-> MODO TACTIL) | FULLSCREEN (-> MODO PC) | BACK | slider |
 * | --- | --- | --- | --- | --- | --- |
 * | yugi  | `op_?_base` 149,281 (504x319) | 219,483 (165x25) | 415,483 (165x25) | 328,546 (147x34) | 222..557 @417 |
 * | kaiba | `op_?_base` 149,281 (504x319) | 230,480 (165x25) | 440,480 (165x25) | 328,538 (147x34) | 222..557 @417 |
 * | joey  | `joey_menu_op_?` 40,300 (720x280) | 100,480 (250x30) | 160,513 (143x23) | none in the script | 73..408 @405 |
 *
 * Joey ships its labels as SEPARATE plate art (`op_?_win_*`, `op_?_cardset*`,
 * `op_limited`) instead of baking them into the panel, so its panel needs no
 * wipe; it also has no BACK entry (the original leaves with Esc) and puts the
 * FULL/JOEY card-set plates - the port's Full Deck row - at 432,381 (162x72).
 *
 * The `?` is the language letter (`s` = Spanish), so the port loads the
 * Spanish plates when the bundle ships them.
 */
data class OptionGeometry(
    /** Panel art, relative to the pack's chrome `<y|k|j>/` tree. */
    val panel: String,
    /** OPTION plate, absolute frame coordinates. */
    val base: FrameRect,
    /** The original's WINDOW plate; the port carries MODO TACTIL on it. */
    val touchPlate: FrameRect,
    /** The original's FULLSCREEN plate; the port carries MODO PC on it. */
    val pcPlate: FrameRect,
    /** Panel band whose baked labels are wiped (empty: nothing to wipe). */
    val clearRegions: List<FrameRect>,
    /**
     * Regions whose baked TEXT is erased pixel-wise, in the PANEL's own
     * coordinates (the same space as [clearRegions]): for panels that bake
     * free-standing values on parchment instead of a single band.
     */
    val eraseRegions: List<FrameRect>,
    /** The keyboard hint line (a port element, in the bit row's place). */
    val hintRect: FrameRect,
    /** BACK plate; null when the pack's script ships no back art. */
    val back: FrameRect?,
    val sliderLeft: Float,
    val sliderRight: Float,
    val sliderY: Float,
    /** Thumb cell of the `op_sound` sheet: x, width, height (its 3rd cell). */
    val thumbX: Int,
    val knobW: Float,
    val knobH: Float,
    /** Joey's card-set plate that carries the port's Full Deck row (null: no row). */
    val fullDeck: FrameRect?,
    /**
     * "cartas prohibidas" toggle: the tap area over the baked stamp where
     * `option.txt` draws `op_limited` (null: the pack's script has no stamp).
     */
    val limitedRow: FrameRect?,
    /** Where `title/op_limited` draws when [limitedRow]'s toggle is marked. */
    val limitedMark: FrameRect?,
) {
    /** Knob rect for a volume in 0..1, centred on the track. */
    fun knob(volume: Float): FrameRect {
        val v = volume.coerceIn(0f, 1f)
        val cx = sliderLeft + (sliderRight - sliderLeft) * v
        return FrameRect(
            cx - knobW / 2f,
            sliderY - knobH / 2f,
            cx + knobW / 2f,
            sliderY + knobH / 2f,
        )
    }

    /** Volume for a tap at [x] inside the frame. */
    fun volumeAt(x: Float): Float =
        ((x - sliderLeft) / (sliderRight - sliderLeft)).coerceIn(0f, 1f)

    /**
     * Volume for a touch at [localX] on the track view laid out at [trackLeft].
     * Android delivers the touch in the view's local FRAME coordinates (the
     * frame container's scale is inverted during dispatch), so the layout left
     * and the local offset simply add - no view-scale division applies.
     */
    fun volumeForTouch(trackLeft: Float, localX: Float): Float = volumeAt(trackLeft + localX)
}

object OptionFrame {

    /** Columns of the panel kept untouched on each side when wiping. */
    const val CLEAR_EDGE = 48

    /**
     * True when [color] is the green chroma matte behind joey's slider thumb
     * and its `op_limited` checkmark: both ship it as (6,255,11), and
     * [ChromeArt]'s RGB_565 decode quantises it to ~(0,255,8), so the rule
     * matches green-ish pixels instead of one exact key colour.
     */
    fun isGreenMatte(color: Int): Boolean {
        val r = (color shr 16) and 0xFF
        val g = (color shr 8) and 0xFF
        val b = color and 0xFF
        return g > 200 && r < 80 && b < 80
    }

    /**
     * Volume index for a 0..1 [volume] on a stream whose largest index is
     * [maxIndex] (STREAM_MUSIC is 0..15 on the test device): rounds to the
     * nearest index and clamps to the stream's range.
     */
    fun streamIndexFor(volume: Float, maxIndex: Int): Int =
        (volume.coerceIn(0f, 1f) * maxIndex).roundToInt().coerceIn(0, maxIndex)

    /** Yugi's `chrome/y/title/option.txt`. */
    val yugi = OptionGeometry(
        panel = "title/op_s_base",
        base = FrameRect(149f, 281f, 653f, 600f),
        touchPlate = FrameRect(219f, 483f, 384f, 508f),
        pcPlate = FrameRect(415f, 483f, 580f, 508f),
        clearRegions = listOf(FrameRect(52f, 160f, 452f, 262f)),
        eraseRegions = emptyList(),
        hintRect = FrameRect(190f, 516f, 612f, 542f),
        back = FrameRect(328f, 546f, 475f, 580f),
        sliderLeft = 222f,
        sliderRight = 557f,
        sliderY = 417f,
        thumbX = 42,
        knobW = 15f,
        knobH = 21f,
        fullDeck = null,
        limitedRow = null,
        limitedMark = null,
    )

    /** Kaiba's `chrome/k/title/option.txt`: same panel, plates 11px right / 3px up. */
    val kaiba = OptionGeometry(
        panel = "title/op_s_base",
        base = FrameRect(149f, 281f, 653f, 600f),
        touchPlate = FrameRect(230f, 480f, 395f, 505f),
        pcPlate = FrameRect(440f, 480f, 605f, 505f),
        // Same panel art as Yugi, so the same baked-label band is wiped.
        clearRegions = listOf(FrameRect(52f, 160f, 452f, 262f)),
        eraseRegions = emptyList(),
        hintRect = FrameRect(190f, 516f, 612f, 542f),
        back = FrameRect(328f, 538f, 475f, 572f),
        sliderLeft = 222f,
        sliderRight = 557f,
        sliderY = 417f,
        thumbX = 42,
        knobW = 15f,
        knobH = 21f,
        fullDeck = null,
        limitedRow = null,
        limitedMark = null,
    )

    /** Joey's `chrome/j/title/option.txt`: its own panel, stacked plates, no BACK. */
    val joey = OptionGeometry(
        panel = "title/joey_menu_op_s",
        base = FrameRect(40f, 300f, 760f, 580f),
        touchPlate = FrameRect(100f, 480f, 350f, 510f),
        pcPlate = FrameRect(160f, 513f, 303f, 536f),
        // Joey's panel bakes its values as free-standing text on parchment
        // (VENTANA, PANTALLA COMPLETA, the 16/24/32 bit row and both JUEGO DE
        // CARTAS cards), so those rows are erased pixel-wise before the port
        // draws its own labels - in the PANEL's coordinates (frame minus the
        // panel origin 40,300): everything below the blue PANTALLA banner, and
        // the two card-set blocks above "cartas prohibidas".
        clearRegions = emptyList(),
        eraseRegions = listOf(
            FrameRect(15f, 177f, 350f, 278f),   // VENTANA + PANTALLA COMPLETA + bit row
            FrameRect(392f, 81f, 697f, 153f),   // both JUEGO DE CARTAS blocks
        ),
        hintRect = FrameRect(73f, 535f, 408f, 561f),
        back = null,         // the script ships no back art (the original leaves with Esc)
        sliderLeft = 73f,
        sliderRight = 408f,
        sliderY = 405f,
        thumbX = 42,
        knobW = 25f,
        knobH = 23f,
        fullDeck = FrameRect(432f, 381f, 594f, 453f),
        // Measured off joey_menu_op_s: the red border of the "cartas
        // prohibidas" stamp spans frame (488,468)-(674,554); option.txt draws
        // op_limited.bmp at 557514 (40x40) over the stamp's empty checkbox.
        limitedRow = FrameRect(488f, 468f, 674f, 554f),
        limitedMark = FrameRect(557f, 514f, 597f, 554f),
    )

    fun forGame(game: String): OptionGeometry = when (game) {
        "kaiba" -> kaiba
        "joey" -> joey
        else -> yugi
    }
}

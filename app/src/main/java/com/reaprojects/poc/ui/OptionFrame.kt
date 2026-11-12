package com.reaprojects.poc.ui

/**
 * S11.1/T82: the original's OPTIONS screen geometry, decoded from the
 * shipped `title/option.txt` script (absolute coordinates, 3 digits per
 * axis - the same convention the bust-up scripts use):
 *
 * | art | x,y | size |
 * | --- | --- | --- |
 * | `op_?_base`  | 149,281 | 504x319 |
 * | `op_?_window`| 219,483 | 165x25 |
 * | `op_?_full`  | 415,483 | 165x25 |
 * | `op_?_full_bit` | 394,514 | 213x24 |
 * | `op_?_back`  | 328,546 | 147x34 |
 * | `op_sound`   | 222,417 (left) .. 557,417 (right) | 57x42 |
 *
 * The `?` is the language letter (`s` = Spanish), so the port loads the
 * Spanish plates when the bundle ships them.
 */
object OptionFrame {

    /** OPTION plate. */
    val base = FrameRect(149f, 281f, 653f, 600f)

    /**
     * The two plates of the original's WINDOW / FULLSCREEN pair. The port has
     * no window to pick and always runs at the highest colour depth, so they
     * carry the input mode instead: touch (left) and PC (right).
     */
    val touchPlate = FrameRect(219f, 483f, 384f, 508f)
    val pcPlate = FrameRect(415f, 483f, 580f, 508f)

    /**
     * The part of the panel where the original printed PANTALLA, the two
     * plates' labels and the 16/24/32 bit row (the plate's own coordinates,
     * relative to [base]). The port wipes it with the parchment around it and
     * draws its own labels; [CLEAR_EDGE] columns on each side stay untouched.
     */
    val clearRegion = FrameRect(52f, 160f, 452f, 262f)
    const val CLEAR_EDGE = 48

    /** The keyboard hint line, where the bit row used to be. */
    val hintRect = FrameRect(190f, 516f, 612f, 542f)

    /** BACK button. */
    val back = FrameRect(328f, 546f, 475f, 580f)

    /** Sound slider track: the decoded left/right anchors at y=417. */
    val sliderLeft = 222f
    val sliderRight = 557f
    val sliderY = 417f
    /** The thumb is the third cell of the 57x42 sheet (x 42..57, top row). */
    const val THUMB_X = 42
    const val KNOB_W = 15f
    const val KNOB_H = 21f

    /** Knob rect for a volume in 0..1, centred on the track. */
    fun knob(volume: Float): FrameRect {
        val v = volume.coerceIn(0f, 1f)
        val cx = sliderLeft + (sliderRight - sliderLeft) * v
        return FrameRect(
            cx - KNOB_W / 2f,
            sliderY - KNOB_H / 2f,
            cx + KNOB_W / 2f,
            sliderY + KNOB_H / 2f,
        )
    }

    /** Volume for a tap at [x] inside the frame. */
    fun volumeAt(x: Float): Float =
        ((x - sliderLeft) / (sliderRight - sliderLeft)).coerceIn(0f, 1f)
}

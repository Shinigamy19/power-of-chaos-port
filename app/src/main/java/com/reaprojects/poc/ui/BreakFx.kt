package com.reaprojects.poc.ui

import kotlin.math.sqrt

/**
 * The break effect of a card destroyed by an effect (reference `_break_card`, command 0x79 ->
 * 43ea60 -> 438d00): the counter climbs 16 per native tick for 16 ticks. Five `shine` sprites
 * leave the card centre along a pentagon while its image shatters into 4x2 pixel pieces that
 * fly outward on the table of `srand(0)` noise (52d6f0).
 */
object BreakFx {
    const val TICKS = 16

    /** The low bytes `(rand() >> 16) & 255` of 256 draws of the CRT LCG seeded with 0. */
    val noise: IntArray by lazy {
        var state = 0L
        IntArray(256) {
            state = (state * 214013L + 2531011L) and 0xffffffffL
            ((state shr 16) and 255L).toInt()
        }
    }

    /** A shine offset from the card centre; [alpha] is 0..255. */
    data class Shine(val x: Int, val y: Int, val alpha: Int)

    fun shines(counter: Int): List<Shine> {
        val radius = counter / 8
        return (0 until 5).map { index ->
            val angle = index * 512 / 5
            Shine(
                (TributeFxPresenter.cosFx(angle) * radius) shr 16,
                (TributeFxPresenter.cosFx(angle - 128) * radius) shr 16,
                (255 - counter).coerceAtLeast(0),
            )
        }
    }

    /** One 4x2 piece: the source cell and where it lands relative to the card's top-left. */
    class Piece(val x: Int, val y: Int, val w: Int, val h: Int, val dx: Int, val dy: Int)

    /** The pieces of a [width]x[height] card image at [counter]. */
    fun pieces(width: Int, height: Int, counter: Int): List<Piece> {
        val progress = 256 - (TributeFxPresenter.cosFx(counter / 2 - 128) shr 8)
        val spread = (width + height) - (((width + height) * progress) shr 8)
        val out = ArrayList<Piece>((width / 4 + 1) * (height / 2 + 1))
        var y = 0
        while (y < height) {
            var x = 0
            while (x < width) {
                var dx = x - width / 2
                var dy = y - height / 2
                val distance = sqrt((dx * dx + dy * dy).toDouble()).toInt()
                if (distance != 0) {
                    dx = dx * 256 / distance
                    dy = dy * 256 / distance
                }
                val row = y / 2
                out.add(
                    Piece(
                        x, y, minOf(4, width - x), minOf(2, height - y),
                        (noise[(row * 26 + x) and 255] * dx * spread) shr 16,
                        (noise[(row * 38 + 1 + x) and 255] * dy * spread) shr 16,
                    ),
                )
                x += 4
            }
            y += 2
        }
        return out
    }
}

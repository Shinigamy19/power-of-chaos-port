package com.reaprojects.poc.ui

import java.util.Random

/**
 * Terrain change animation, ported from the reference's `duel_field_visual.gd` and the two game
 * transitions (FUN_00435cc0 / 435fb0 / 449ca0 / 4160a0). The counter moves 8 per 30 Hz tick
 * and the change ends at [END]; the field is a 570x600 bitmap.
 */
object FieldTransition {
    const val END = 384
    const val STEP = 8
    const val WIDTH = 570
    const val HEIGHT = 600

    /** Yugi: 0..256 opening of the centre band (cosine in, hold, cosine out). */
    fun wipeProgress(counter: Int): Int = when {
        counter < 64 -> 256 - (TributeFxPresenter.cosFx(counter * 2) shr 8)
        counter < 320 -> 256
        counter < END -> TributeFxPresenter.cosFx((counter - 320) * 2) shr 8
        else -> 0
    }

    /** Alpha (0..1) of a row of the old/new field for a band opened by [displacement] (4160a0). */
    fun rowAlpha(y: Int, displacement: Int): Float {
        val row = Math.abs(y - HEIGHT / 2) - displacement
        return (row / 32f).coerceIn(0f, 1f)
    }

    fun displacement(counter: Int): Int = (HEIGHT / 2) * wipeProgress(counter) / 256

    /** Kaiba: the 20 cells (5 x 4) of 78x100 that flip to the new terrain: [x, y, w, h]. */
    fun kaibaCell(index: Int): IntArray {
        val row = index / 5
        return intArrayOf(99 + index % 5 * 78, 89 + row * 100 + (if (row > 1) 20 else 0), 78, 100)
    }

    /** 435fb0/436180: cells picked on the odd steps; the old terrain shows on even ones. */
    class KaibaCells(private val rand: Random = Random()) {
        var counter = 0
            private set
        val cells = LinkedHashSet<Int>()

        fun advance(to: Int) {
            while (counter < minOf(to, END)) {
                counter += STEP
                if (counter >= END || (counter / STEP) and 1 == 0) continue
                repeat(counter * 20 / END) { cells.add(rand.nextInt(20)) }
            }
        }

        /** Even steps repaint the old terrain untouched. */
        fun showsNew(counter: Int): Boolean = (counter / STEP) and 1 == 1
    }

    /** Joey: horizontal 64 px brush along 36 segments (449ca0/424ca0), cumulative. */
    class JoeyBrush {
        val bytes = ByteArray(WIDTH * HEIGHT)
        private var built = -1

        fun maskIndex(counter: Int): Int = (counter * 36 / END).coerceIn(0, 35)

        /** Fills the mask up to segment [index] and returns the shared byte array. */
        fun upTo(index: Int): ByteArray {
            while (built < index) {
                built++
                line(endpoint(built - 1), endpoint(built))
            }
            return bytes
        }

        private fun row(x: Int, y: Int) {
            if (y < 0 || y >= HEIGHT) return
            for (column in maxOf(0, x - 32) until minOf(WIDTH, x + 32)) bytes[y * WIDTH + column] = -1
        }

        private fun line(a: IntArray, b: IntArray) {
            var fx = a[0]; var fy = a[1]; var tx = b[0]; var ty = b[1]
            val dx = Math.abs(tx - fx)
            val dy = Math.abs(ty - fy)
            var step = if (tx > fx && ty > fy) 1 else -1
            if (dy < dx) {
                if (tx < fx) {
                    if (ty < fy) step = 1
                    val sx = fx; val sy = fy; fx = tx; fy = ty; tx = sx; ty = sy
                }
                var error = dx / 2
                var y = fy
                for (x in fx..tx) {
                    row(x, y)
                    error -= dy
                    if (error < 0) { error += dx; y += step }
                }
            } else {
                if (ty < fy) {
                    if (tx < fx) step = 1
                    val sx = fx; val sy = fy; fx = tx; fy = ty; tx = sx; ty = sy
                }
                var error = dy / 2
                var x = fx
                for (y in fy..ty) {
                    row(x, y)
                    error -= dx
                    if (error < 0) { error += dy; x += step }
                }
            }
        }

        companion object {
            fun endpoint(n: Int): IntArray {
                if (n < 0) return intArrayOf(65, 72)
                val half = n / 2
                return if (n and 1 != 0) intArrayOf(maxOf(0, half - 9) * 50 + 65, minOf(9, half) * 50 + 72)
                else intArrayOf(minOf(9, half + 1) * 50 + 65, maxOf(0, half - 8) * 50 + 72)
            }
        }
    }
}

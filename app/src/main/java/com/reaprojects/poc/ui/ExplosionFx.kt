package com.reaprojects.poc.ui

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt

/**
 * The destruction explosion, decoded from `Yugi_Pc.exe` draw `0x439930`: a counter at +8
 * per tick that ends at 208, drawing three layers of `explosion.txt` (`expl1..7`).
 */
object ExplosionFx {

    const val TICKS = 26

    /** [frame] indexes `expl1..7` from 0; [alpha] is 0..255. */
    data class Layer(val frame: Int, val scale: Float, val degrees: Float, val alpha: Int)

    fun layers(tick: Int): List<Layer> {
        val c = tick * 8
        if (c < 0 || c >= 208) return emptyList()
        val out = mutableListOf<Layer>()
        if (c in 32 until 144) out.add(Layer(1, (c + 96) / 256f, 0f, minOf(255, c + 96)))
        if (c >= 128) {
            val frame = (c * 5 - 640) / 64 + 2
            if (frame < 7) out.add(Layer(frame, 1f, 0f, 255))
        } else {
            val alpha = ((cos(((c - 64) and 511) * PI / 256) * 65536).roundToInt() shr 8).coerceIn(0, 255)
            out.add(Layer(0, (c + 128) / 256f, c * 360f / 512f, alpha))
        }
        return out
    }
}

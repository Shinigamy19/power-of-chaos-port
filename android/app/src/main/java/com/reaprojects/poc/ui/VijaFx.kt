// Destiny Board / Spirit Message effect (`duel/effect/vija.txt`). Pure model, no Android deps.
//
// APPROXIMATION — NOT A DECODE OF THE ORIGINAL DRAW ROUTINE.
// Decoded: trigger ids 1528/1541-1544 (FUN_004068c0), the per-zone offset
// (zone%5)*-0x48-4 from ctor FUN_0043e040, and the five real strips' frame
// counts/widths (smoke 5x80, skel 5x42, moji_smo 8x32, moji_mask 5x32,
// moji_iro 5x32, animations.md:418). INFERRED and labelled as such: vertical
// anchor, layer order, frame speed and the 90-tick length.
// Mirrors power-of-chaos-web/src/vija-fx.ts exactly.

object VijaFx {
    const val TICK_MS: Double = 1000.0 / 30.0
    /** INFERRED length of the overlay. */
    const val TICKS: Int = 90
    /** INFERRED base position; the -72 px per zone step IS decoded from the ctor. */
    const val BASE_X = 690
    const val BASE_Y = 300

    data class Layer(
        val file: String,
        val frames: Int,
        val frameW: Int,
        val h: Int,
        val y: Int,
    )

    val LAYERS: List<Layer> = listOf(
        Layer("vija_moji_iro.png", 5, 32, 37, 0),
        Layer("vija_moji_smo.png", 8, 32, 37, 0),
        Layer("vija_moji_mask.png", 5, 32, 37, 0),
        Layer("vija_smoke.png", 5, 80, 80, -22),
        Layer("vija_skel.png", 5, 42, 41, -2),
    )

    data class Op(
        val asset: String,
        val x: Int,
        val y: Int,
        val w: Int,
        val h: Int,
        val frame: Int,
        val sheetW: Int,
        val alpha: Float,
    )

    /** One tick of the overlay for the given field zones (0..4). */
    fun frame(tick: Int, zones: List<Int>): List<Op> {
        if (tick !in 0 until TICKS || zones.isEmpty()) return emptyList()
        val ops = mutableListOf<Op>()
        for (zone in zones) {
            val z = zone.coerceIn(0, 4)
            val x = BASE_X + (z % 5) * -0x48 - 4
            for (layer in LAYERS) {
                val f = (tick * layer.frames / TICKS) % layer.frames
                ops += Op(
                    "effect/${layer.file}", x, BASE_Y + layer.y,
                    layer.frameW, layer.h, f, layer.frameW, 1f,
                )
            }
        }
        return ops
    }
}

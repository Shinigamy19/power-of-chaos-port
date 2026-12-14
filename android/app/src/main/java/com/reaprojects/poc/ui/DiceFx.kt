// Dice roll effect (action 0xe4, `duel/effect/dice.txt`). Pure model, no Android deps.
//
// DECODED, not approximated: tools/decode/dice_trace.py replays the original
// draw routine 0x43aab0 from Yugi_Pc.exe for all six faces; DiceFxTrace holds
// that trace (one flat [spriteCode, x, y, frame, alpha*256] per blit per tick).
// [this+0x14] in the ctor is the face (verified: 6 -> decide6). The earlier
// "unwritten stack local at 0x43adbd" was an emulator setup bug: the draw is
// a thiscall with the renderer as its single stack argument and the blit stubs
// take 6/7 args. Mirrors power-of-chaos-web/src/dice-fx.ts exactly.

object DiceFx {
    const val TICK_MS: Double = 1000.0 / 30.0
    const val TICKS: Int = 128
    const val FACES = 6
    const val FRAMES_RANDOM = 6
    const val FRAMES_SHADOW = 6
    const val FRAMES_SPIN = 16
    const val FRAMES_SHADOW2 = 4

    private val SPRITE_NAMES = listOf(
        "random", "shadow", "shadow2", "spin2453", "spin5621", "shadow2b", "sha", "decide",
    )

    data class Op(
        val sprite: String,
        val x: Int,
        val y: Int,
        val w: Int,
        val h: Int,
        val frame: Int,
        val alpha: Float,
    )

    data class Sheet(val asset: String, val frame: Int, val sheetW: Int)

    /** Counter of a tick, or null once the effect has ended. */
    fun counter(tick: Int): Int? = if (tick in 0 until TICKS) -0x100 + 8 * tick else null

    /** Real dice.txt sheet, frame index and frame width for one op. */
    fun sheet(op: Op): Sheet = when (op.sprite) {
        "random" -> Sheet("effect/dice_random.png", op.frame, 45)
        "shadow" -> Sheet("effect/dice_shadow.png", op.frame, 48)
        "shadow2", "shadow2b" -> Sheet("effect/dice_shadow2.png", op.frame, 38)
        "spin2453" -> Sheet("effect/dice_ani_2453.png", op.frame, 32)
        "spin5621" -> Sheet("effect/dice_ani_5621.png", op.frame, 32)
        "sha" -> Sheet("effect/dice_dci_sha.png", 0, 41)
        "decide" -> Sheet("effect/dice_decide${op.frame}.png", 0, 32)
        else -> Sheet("effect/dice_random.png", 0, 45)
    }

    /** Every blit of one tick, replayed from the exe trace for `result` (1..6). */
    fun frame(tick: Int, dice: Int, result: Int): List<Op> {
        if (dice <= 0 || counter(tick) == null) return emptyList()
        val face = result.coerceIn(1, FACES) - 1
        val trace = com.reaprojects.poc.ui.DiceFxTrace.ticks.getOrNull(face)?.getOrNull(tick) ?: return emptyList()
        val ops = mutableListOf<Op>()
        for (k in 0 until dice) {
            for (op in trace) {
                if (op.size < 5) continue
                val code = op[0]
                val sprite = SPRITE_NAMES[code.coerceIn(0, SPRITE_NAMES.lastIndex)]
                val allSheets = com.reaprojects.poc.ui.DiceFxTrace.sprites
                val sheetInfo = allSheets[code.coerceIn(0, allSheets.lastIndex)]
                ops += Op(
                    sprite, op[1] + k * 52, op[2], sheetInfo.w, sheetInfo.h,
                    if (code >= 7) code - 6 else op[3], op[4] / 256f,
                )
            }
        }
        return ops
    }
}

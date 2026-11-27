// Dice roll effect (action 0xe4, `duel/effect/dice.txt`). Pure model, no Android deps.
//
// APPROXIMATION — NOT A DECODE OF THE ORIGINAL DRAW ROUTINE (0x43aab0).
// Decoded from the exe: 128 ticks @30 Hz (counter -256 -> 0x300, animations.md:367)
// and the six real strips in assets/<game>/fx/effect (dice_random 270x46/6=45,
// dice_shadow 288x48/6=48, dice_ani_2453/5621 512x39/16=32,
// dice_shadow2 152x43/4=38, dice_decide1..6 32x35, dice_dci_sha 41x44).
// INFERRED and labelled as such: on-screen position and the strip split over the ticks.
// Mirrors power-of-chaos-web/src/dice-fx.ts exactly.

object DiceFx {
    const val TICK_MS: Double = 1000.0 / 30.0
    const val TICKS: Int = 128
    const val FRAMES_RANDOM = 6
    const val FRAMES_SHADOW = 6
    const val FRAMES_SPIN = 16
    const val FRAMES_SHADOW2 = 4
    const val FACES = 6
    const val CX = 525
    const val CY = 300
    const val DIE_W = 32
    const val DIE_H = 35
    const val SHADOW_H = 14

    enum class Sprite { SHADOW, SPIN_A, SPIN_B, SHA, DECIDE }

    data class Op(
        val sprite: Sprite,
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
        Sprite.SHADOW -> Sheet("effect/dice_shadow.png", op.frame, 48)
        Sprite.SPIN_A -> Sheet("effect/dice_ani_2453.png", op.frame, 32)
        Sprite.SPIN_B -> Sheet("effect/dice_ani_5621.png", op.frame, 32)
        Sprite.SHA -> Sheet("effect/dice_dci_sha.png", 0, 41)
        Sprite.DECIDE -> Sheet("effect/dice_decide${op.frame}.png", 0, 32)
    }

    /** Approximate blits of one tick for one die; `result` (1..6) is the face it lands on. */
    fun frame(tick: Int, dice: Int, result: Int): List<Op> {
        if (dice <= 0 || counter(tick) == null) return emptyList()
        val ops = mutableListOf<Op>()
        val settleAt = TICKS - FRAMES_SPIN
        val face = result.coerceIn(1, FACES)
        for (k in 0 until dice) {
            val x = CX - DIE_W / 2 + k * (DIE_W + 12)
            val y = CY - DIE_H / 2
            if (tick < settleAt) {
                ops += Op(
                    Sprite.SHADOW, x, y + DIE_H, DIE_W, SHADOW_H,
                    (tick * FRAMES_SHADOW / TICKS) % FRAMES_SHADOW, 1f,
                )
                ops += Op(
                    if (k % 2 == 0) Sprite.SPIN_A else Sprite.SPIN_B,
                    x, y, DIE_W, DIE_H, tick % FRAMES_SPIN, 1f,
                )
            } else {
                ops += Op(Sprite.SHA, x, y + DIE_H, DIE_W, SHADOW_H, 0, 1f)
                ops += Op(Sprite.DECIDE, x, y, DIE_W, DIE_H, face, 1f)
            }
        }
        return ops
    }
}

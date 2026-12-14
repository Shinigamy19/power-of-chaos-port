package com.reaprojects.poc.ui

import com.reaprojects.poc.data.GameClock
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt

/**
 * The coin toss effect (effect actions 0xe0 / 0xe1, `duel/effect/coin.txt`).
 *
 * DECODED from the shipped `Yugi_Pc.exe`, not from footage: the draw routine at 0x43afb0 was replayed in a
 * small x86 emulator (`power-of-chaos-web/tools/decode`) with a recording renderer, and this model
 * reproduces its blit list tick by tick (`CoinFxModelTest` replays the same fixture the web port uses).
 *
 * One tick is 1/30 s and advances the exe's counter by 8, from -128 up to (n + 4) * 128:
 *  - counter < 0: the coin rests on the card that tossed it, fading in over 8 ticks;
 *  - 0..255: it flies to the centre of the field, spinning (14-frame strip) and growing 1x -> 2x -> 1x;
 *  - 256..: it lies at the centre; a ripple (256..319), then, when the coin landed on the called face,
 *    a glint sweeps it and five sparkles play; the whole thing fades out over the last 16 ticks.
 *
 * Assumptions (not read from the exe): Heads is `result == 0` and lands on the rings face (frame 6),
 * Tails on the Millennium Puzzle face (frame 13); the glint is blended additively; Barrel Dragon has no
 * call, so its good outcome (Heads) gets the sparkles.
 */
object CoinFxModel {
    const val TICK_MS = 33L

    /** The exe's draw anchor for the end of the toss: the centre of the duel field. */
    const val CENTER_X = 525
    const val CENTER_Y = 300

    const val FRAME_W = 40 // coin_rotate.bmp: 14 frames of 40x40
    const val SHADOW = 42 // coin_sha: 4 frames of 42x42
    const val SPARK = 14 // coin_kirari: 4 frames of 14x14
    const val RIPPLE = 64 // coin_ripple: one 64x64 image
    const val REF_W = 69 // coin_ref.bmp: diagonal band, swept across the coin through coin_mask

    /** Tick at which the coin leaves the card and the exe plays the toss sound. */
    const val SOUND_TICK = 16

    enum class Sprite { ROT, SHA, RIP, KIR, GLINT }

    /** One blit: destination top-left and size in the 1050x600 field space; [frame] is the strip frame (the sweep offset for GLINT). */
    data class Op(val sprite: Sprite, val x: Int, val y: Int, val w: Int, val h: Int, val frame: Int, val alpha: Float)

    /** The effect lasts until the counter reaches (n + 4) * 128: 96 ticks for one coin, 128 for Barrel Dragon's three. */
    fun ticks(n: Int) = 16 * (n + 5)

    fun durationMs(n: Int) = ticks(n) * TICK_MS

    /** round(cos(i * 2pi / 512) * 65536), the table at 0xa0f2c0 shared by every duel effect. */
    private val COS = IntArray(512) { (cos(it * 2 * PI / 512) * 65536).roundToInt() }

    /** The exe adds `(sign & 0xff)` before shifting: truncation toward zero. */
    private fun sar8(v: Int) = (v + if (v < 0) 0xff else 0) shr 8

    private val SPARK_FRAMES = intArrayOf(3, 2, 1, 0, 0, 1, 2, 3)
    private val SHADOW_FRAMES = intArrayOf(1, 2, 3, 3, 2, 1, 0)

    /**
     * The blits of [tick], in draw order, for a toss of `faces.size` coins. (fromX, fromY) is where the
     * coins sit (the tossing card's centre); coin k launches 128 counter units after coin k - 1 and lands
     * 100 px to its right. `faces[k]` is the face coin k landed on (true = Heads); the coins that landed
     * on the called face ([calledHeads]) get the glint and the sparkles.
     */
    fun frame(
        tick: Int,
        fromX: Int,
        fromY: Int,
        toX: Int,
        toY: Int,
        faces: List<Boolean>,
        calledHeads: Boolean,
    ): List<Op> {
        val n = faces.size
        if (tick < 0 || tick >= ticks(n)) return emptyList()
        val ops = ArrayList<Op>()
        val counter = -128 + 8 * tick
        for (k in 0 until n) {
            val landX = toX + (100 - 100 * n) / 2 + 100 * k
            // The glint, the sparkles and the fade-out run on the time left to the end of the whole effect.
            coinOps(ops, counter - 128 * k, counter - (n + 4) * 128, k, fromX, fromY, landX, toY, faces[k], faces[k] == calledHeads)
        }
        return ops
    }

    private fun coinOps(
        ops: MutableList<Op>,
        d: Int,
        e: Int,
        k: Int,
        fromX: Int,
        fromY: Int,
        toX: Int,
        toY: Int,
        heads: Boolean,
        matched: Boolean,
    ) {
        if (d <= -128) return // the routine skips the very first counter value
        val half = FRAME_W / 2
        if (d < 256) {
            if (d <= 0) {
                val a = minOf(256, (d + 128) * 4) / 256f
                ops += Op(Sprite.SHA, fromX - half, fromY - half, SHADOW, SHADOW, 0, a)
                ops += Op(Sprite.ROT, fromX - half, fromY - half, FRAME_W, FRAME_W, 6, a)
                return
            }
            val cx = sar8(fromX * (256 - d) + toX * d)
            val cy = sar8(fromY * (256 - d) + toY * d)
            val h = COS[((d and 0xff) - 0x80) and 0x1ff] shr 7
            val size = sar8(FRAME_W * ((h shr 1) + 0x100))
            val turns = if (heads) 5 * 14 else 4 * 14 + 7
            val f = (sar8(turns * d) + 6) % 14
            val lift = (h * 25) shr 7
            val off = (h * 25) shr 8
            ops += Op(Sprite.SHA, cx - SHADOW / 2 + off, cy - SHADOW / 2 + off, SHADOW, SHADOW, SHADOW_FRAMES[f % 7], 1f)
            ops += Op(Sprite.ROT, cx - (size shr 1), cy - lift - (size shr 1), size, size, f, 1f)
            return
        }
        val x = toX - half
        val y = toY - half
        val fade = if (e > -64) minOf(256, -e * 4) / 256f else 1f
        ops += Op(Sprite.SHA, x, y, SHADOW, SHADOW, 0, fade)
        ops += Op(Sprite.ROT, x, y, FRAME_W, FRAME_W, if (heads) 6 else 13, fade)
        if (d < 320) {
            val w = RIPPLE + ((d - 256) shr 1)
            ops += Op(Sprite.RIP, toX - (w shr 1), toY - (w shr 1), w, w, 0, (320 - d) * 4 / 256f)
        }
        if (!matched) return
        if (e >= -320 && e < -192) {
            val ofs = (((REF_W + FRAME_W) * (e + 320) * 2) shr 8) - REF_W
            ops += Op(Sprite.GLINT, x, y, FRAME_W, FRAME_W, ofs, 1f)
        }
        for (j in 0 until 5) {
            val t = e + 256 - 16 * j
            if (t < 0 || t >= 64) continue
            ops += Op(Sprite.KIR, toX - 27 + 10 * j, toY - 27 + 5 * ((3 * j + 2 * k) and 7), SPARK, SPARK, SPARK_FRAMES[t shr 3], 1f)
        }
    }
}

/** Plays one coin toss on the 30 Hz clock of the original's effects; mirrors the other effect presenters. */
class CoinFxPresenter(
    private val clock: () -> Long = { GameClock.now() },
) {
    private var startAt = -1L
    private var fromX = 0
    private var fromY = 0
    private var faces: List<Boolean> = emptyList()
    private var calledHeads = true

    val active: Boolean get() = startAt >= 0

    /** Arms a toss that starts on the card centred at ([cardX], [cardY]). */
    fun onToss(cardX: Int, cardY: Int, faces: List<Boolean>, calledHeads: Boolean) {
        startAt = clock()
        fromX = cardX
        fromY = cardY
        this.faces = faces
        this.calledHeads = calledHeads
    }

    /** Blits of the current tick; null when idle or finished. */
    fun frame(): List<CoinFxModel.Op>? {
        if (startAt < 0) return null
        val tick = ((clock() - startAt) / CoinFxModel.TICK_MS).toInt()
        if (tick >= CoinFxModel.ticks(faces.size)) {
            startAt = -1L
            return null
        }
        return CoinFxModel.frame(tick, fromX, fromY, CoinFxModel.CENTER_X, CoinFxModel.CENTER_Y, faces, calledHeads)
    }

    /** Ms until the next tick (ticker); null when idle. */
    fun dueInMs(): Long? {
        if (startAt < 0) return null
        val elapsed = clock() - startAt
        if (elapsed >= CoinFxModel.durationMs(faces.size)) {
            startAt = -1L
            return null
        }
        return CoinFxModel.TICK_MS - elapsed % CoinFxModel.TICK_MS
    }

    fun cancel() {
        startAt = -1L
    }
}

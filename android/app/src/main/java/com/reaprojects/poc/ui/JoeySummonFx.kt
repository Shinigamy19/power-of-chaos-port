package com.reaprojects.poc.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.view.View
import com.reaprojects.poc.data.GameClock

/**
 * Joey's own summon scenes (Red-Eyes Black Dragon 0x51 and Panther Warrior 0x2e8 when the rival
 * summons them), ported from the reference's `_render_joey_summon` / `tick_joey_summon`. Ticks are
 * 30 Hz; the counter moves 4 per tick from 4.
 */
object JoeySummonFx {
    const val VOICE_AT = 96
    const val EXIT_TICKS = 9
    const val HOLD_AFTER_END = 16
    const val RED_EYES = 0x51
    const val PANTHER_WARRIOR = 0x2e8

    /** `bust_up/summon.txt` / `summon2.txt` coordinates (both scripts share them). */
    const val MASK_X = 195
    const val MASK_Y = 8
    const val PORTRAIT_X = 187
    const val MOUTH_X = 250
    const val MOUTH_Y = 139

    fun layout(card: Int): String = if (card == RED_EYES) "redeyes" else "kurohyo"

    fun voice(card: Int): String = if (card == RED_EYES) "internal/joey_09.wav" else "internal/joey_64.wav"

    /** Tick at which the voice starts (counter 96). */
    val voiceTick: Int get() = (VOICE_AT - 4) / 4

    /** Counter after [tick] updates; [voiceTicks] is how long the summon voice plays. */
    fun counter(tick: Int, voiceTicks: Int): Int {
        var c = 4
        for (i in 1..tick) {
            c += 4
            if (c in 353..65535 && i >= voiceTick + voiceTicks) c = 65536
        }
        return c
    }

    /** Ticks of the main phase (portrait and lettering) before the exit fade. */
    fun mainTicks(voiceTicks: Int): Int {
        var i = 0
        while (counter(i, voiceTicks) < 65536) i++
        return i + HOLD_AFTER_END
    }

    fun totalTicks(voiceTicks: Int): Int = mainTicks(voiceTicks) + EXIT_TICKS

    /** Background reveal 0..256: opens from the centre in the entry, closes in the exit. */
    fun progress(tick: Int, exiting: Boolean, exitFrame: Int = 0): Int =
        if (exiting) (if (exitFrame == 0) 256 else maxOf(0, 272 - exitFrame * 32))
        else minOf(256, 16 + (tick - 1) * 32)

    /** Alpha 0..1 of a background row (the snapshot blend of the shader, 16 levels). */
    fun rowLevel(y: Int, progress: Int): Float {
        val distance = if (y < 300) 300 - y else y - 299
        val extent = 300 * progress / 256
        return ((extent + 32 - distance) / 2).coerceIn(0, 15) / 15f
    }

    /** Mouth frame index (5 or 6) or null: the table 5da768, [0, 5, 6, 5]. */
    fun mouth(counter: Int): Int? = if (counter >= 65536) null else when ((counter / 8) and 3) {
        1, 3 -> 5
        2 -> 6
        else -> null
    }

    /** Alpha of the white mask that flashes over the portrait before counter 96. */
    fun maskAlpha(counter: Int): Float =
        if (counter >= VOICE_AT) 0f else ((TributeFxPresenter.cosFx(counter * 2 - 64) shr 8) / 255f).coerceIn(0f, 1f)

    /** Left-to-right column reveal progress of the lettering (Jo424e80). */
    fun labelProgress(counter: Int): Int = counter * 4 - 1024

    /** Alpha of a lettering column [x] of a label [width] wide. */
    fun columnAlpha(x: Int, width: Int, progress: Int): Float {
        val quarter = width / 4
        if (quarter == 0) return 1f
        val extent = (width + quarter) * progress / 256
        return ((extent - x) * 255 / quarter).coerceIn(0, 255) / 255f
    }

    class Art(
        val background: Bitmap?, val mask: Bitmap?, val portrait: Bitmap?,
        val mouth1: Bitmap?, val mouth2: Bitmap?, val label: Bitmap?,
    )
}

/** Draws [JoeySummonFx] over the whole frame (800x600) from the game clock. */
class JoeySummonView(context: Context) : View(context) {
    private var art: JoeySummonFx.Art? = null
    private var startMs = 0L
    private var voiceTicks = 40
    private var voicePlayed = false
    private var onVoice: (() -> Unit)? = null
    private var onEnd: (() -> Unit)? = null
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)

    /** [voiceTicks] is the summon voice length in ticks (a clip not yet measured counts 40). */
    fun start(art: JoeySummonFx.Art, voiceTicks: Int, onVoice: () -> Unit, onEnd: () -> Unit) {
        this.art = art
        this.voiceTicks = voiceTicks
        this.onVoice = onVoice
        this.onEnd = onEnd
        voicePlayed = false
        startMs = GameClock.now()
        visibility = VISIBLE
        invalidate()
    }

    fun stop() {
        art = null
        visibility = GONE
    }

    override fun onDraw(canvas: Canvas) {
        val a = art ?: return
        val tick = ((GameClock.now() - startMs) / TICK_MS).toInt()
        val total = JoeySummonFx.totalTicks(voiceTicks)
        if (tick >= total) {
            val end = onEnd
            stop()
            end?.invoke()
            return
        }
        val main = JoeySummonFx.mainTicks(voiceTicks)
        val exiting = tick >= main
        val counter = JoeySummonFx.counter(minOf(tick, main), voiceTicks)
        if (!voicePlayed && counter >= JoeySummonFx.VOICE_AT) {
            voicePlayed = true
            onVoice?.invoke()
        }
        canvas.save()
        canvas.scale(width / 800f, height / 600f)
        val progress = JoeySummonFx.progress(tick, exiting, tick - main)
        drawBackground(canvas, a.background, progress)
        if (!exiting && counter > 4) drawScene(canvas, a, counter)
        canvas.restore()
        postInvalidateOnAnimation()
    }

    private fun drawBackground(canvas: Canvas, bitmap: Bitmap?, progress: Int) {
        bitmap ?: return
        if (progress >= 256) {
            canvas.drawBitmap(bitmap, null, Rect(0, 0, 800, 600), null)
            return
        }
        for (y in 0 until 600) {
            val level = JoeySummonFx.rowLevel(y, progress)
            if (level <= 0f) continue
            paint.alpha = (level * 255f).toInt()
            val src = Rect(0, y, bitmap.width, y + 1)
            canvas.drawBitmap(bitmap, src, Rect(0, y, 800, y + 1), paint)
        }
        paint.alpha = 255
    }

    private fun drawScene(canvas: Canvas, a: JoeySummonFx.Art, counter: Int) {
        if (counter > 31) {
            a.portrait?.let { canvas.drawBitmap(it, JoeySummonFx.PORTRAIT_X.toFloat(), 0f, null) }
            JoeySummonFx.mouth(counter)?.let { index ->
                (if (index == 5) a.mouth1 else a.mouth2)?.let {
                    canvas.drawBitmap(it, (JoeySummonFx.PORTRAIT_X + JoeySummonFx.MOUTH_X).toFloat(), JoeySummonFx.MOUTH_Y.toFloat(), null)
                }
            }
            if (counter < JoeySummonFx.VOICE_AT) {
                a.mask?.let {
                    paint.alpha = (JoeySummonFx.maskAlpha(counter) * 255f).toInt()
                    canvas.drawBitmap(it, JoeySummonFx.MASK_X.toFloat(), JoeySummonFx.MASK_Y.toFloat(), paint)
                    paint.alpha = 255
                }
            }
        }
        if (counter > 255) a.label?.let { drawLabel(canvas, it, JoeySummonFx.labelProgress(counter)) }
    }

    /** Lettering at the bottom centre, revealed column by column with a soft edge. */
    private fun drawLabel(canvas: Canvas, label: Bitmap, progress: Int) {
        val x0 = 400 - label.width / 2
        val y0 = 592 - label.height
        val layer = canvas.saveLayer(x0.toFloat(), y0.toFloat(), (x0 + label.width).toFloat(), (y0 + label.height).toFloat(), null)
        canvas.drawBitmap(label, x0.toFloat(), y0.toFloat(), null)
        // A column's alpha ramps from 0 to 1 over the quarter-width behind the reveal edge.
        val edge = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
        for (x in 0 until label.width step 2) {
            edge.color = Color.argb((JoeySummonFx.columnAlpha(x, label.width, progress) * 255f).toInt(), 0, 0, 0)
            canvas.drawRect((x0 + x).toFloat(), y0.toFloat(), (x0 + x + 2).toFloat(), (y0 + label.height).toFloat(), edge)
        }
        canvas.restoreToCount(layer)
    }

    private companion object {
        const val TICK_MS = 33L
    }
}

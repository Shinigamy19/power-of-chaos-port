package com.reaprojects.poc.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.view.View
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * The reward ("YOU GET") timeline as the reference draws it (duel_result.gd, state 6): a counter T
 * that climbs 8 per 33 ms tick. For one card it runs 0..0x500: title scatters in (0..0x80),
 * settles with a white fade and a shine (..0x200), the back fades in, flips and shows the face
 * (0x40..0x200), a reflection sweeps it (..0x300), then the name and the NEW label with its
 * rainbow appear (..0x500). Sparks pop on a new card between 0x280 and 0x300.
 */
object PrizeFx {
    const val TICK_MS = 33L
    const val CARD_W = 200
    const val CARD_H = 290
    const val END = 5 * 0x100

    fun counter(ms: Long): Int = (8 * (ms / TICK_MS)).toInt().coerceAtMost(END)

    /** Alpha 0..1 of the white overlay while the title settles, 0 outside 0x80..0x100. */
    fun whiteAlpha(t: Int): Float = if (t in 0x81 until 0x100) (0x100 - t) * 2 / 256f else 0f

    /** Back alpha during the fade-in (0..1), or null when the back is not fading. */
    fun backFade(t: Int): Float? = if (t > 0x80 && t < 0x100) ((2 * t - 0x100) / 256f).coerceIn(0f, 1f) else null

    /** Flip width in px while turning (tb 0x180..0x200) and whether the face shows; null otherwise. */
    fun flip(tb: Int): Pair<Float, Boolean>? {
        if (tb <= 0x180 || tb > 0x200) return null
        val a = 2 * tb - 0x300
        val w = abs((TributeFxPresenter.cosFx(a and 0x1ff).toLong() * CARD_W) shr 16).toFloat()
        return w to (a >= 0x80)
    }

    fun newAlpha(tc: Int): Int =
        if (tc <= 0x380 || tc >= 0x480) (TributeFxPresenter.cosFx(((tc and 0xff) - 0x80) and 0x1ff) shr 8).coerceIn(0, 255) else 255

    /** Scale of the NEW label: 1 until 0x480, then growing to almost 3x. */
    fun newScale(tc: Int): Float = if (tc > 0x480) ((tc and 0xff) - 0x40) / 64f else 1f

    /** Size 0..255 of a spark at age [f] (0..0xff). */
    fun sparkSize(f: Int): Int = minOf(0xff, 2 * (0x80 - abs(f - 0x80)))

    /** Reference `srand(0)` MSVC bytes used to scatter the title. */
    val scatter: IntArray by lazy {
        var hold = 0L
        IntArray(256) {
            hold = (hold * 214013 + 2531011) and 0xffffffffL
            ((hold shr 16) and 0x7fff and 0xff).toInt()
        }
    }
}

/** Draws [PrizeFx] for one reward card over the frame (800x600 frame units). */
class PrizeView(context: Context) : View(context) {
    class Art(
        val title: Bitmap?, val titleWhite: Bitmap?, val titleMask: Bitmap?,
        val ref1: Bitmap?, val ref2: Bitmap?, val back: Bitmap?,
        val newLabel: Bitmap?, val newMask: Bitmap?, val rain: Bitmap?, val spark: Bitmap?,
    )

    private class Spark(val x: Float, val y: Float, var f: Int = 0)

    private var art: Art? = null
    private var face: Bitmap? = null
    private var titleY = 175
    private var cardY = 400
    private var t = 0
    private var lastTick = -1L
    private val sparks = ArrayList<Spark>()
    private val random = java.util.Random()
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val addPaint = Paint(Paint.FILTER_BITMAP_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD) }
    private val maskPaint = Paint().apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        // The mask files are opaque: their blue channel is the cut-out.
        colorFilter = ColorMatrixColorFilter(ColorMatrix(floatArrayOf(
            0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 1f, 0f, 0f,
        )))
    }

    fun setArt(art: Art, face: Bitmap?, joey: Boolean) {
        this.art = art
        this.face = face
        titleY = if (joey) 125 else 175
        cardY = if (joey) 380 else 400
        reset()
    }

    fun reset() {
        t = 0; lastTick = -1; sparks.clear(); invalidate()
    }

    /** Advances to the tick of [ms] (idempotent within a tick). */
    fun update(ms: Long) {
        val tick = ms / PrizeFx.TICK_MS
        while (lastTick < tick) {
            lastTick++
            step(lastTick.toInt())
        }
        t = PrizeFx.counter(ms)
        invalidate()
    }

    private fun step(tick: Int) {
        val now = minOf(8 * tick, PrizeFx.END)
        if (now > 8) {
            sparks.forEach { it.f += 0x10 }
            sparks.removeAll { it.f >= 0x100 }
        }
        if (now in 0x280 until 0x300 && (now - 0x280) % 16 == 0) {
            sparks.add(Spark(400f + random.nextInt(PrizeFx.CARD_W) - PrizeFx.CARD_W / 2, cardY + random.nextInt(PrizeFx.CARD_H) - PrizeFx.CARD_H / 2f))
        }
    }

    private fun sx() = width / 800f
    private fun sy() = height / 600f

    private fun dst(l: Float, tp: Float, w: Float, h: Float) = RectF(l * sx(), tp * sy(), (l + w) * sx(), (tp + h) * sy())

    override fun onDraw(canvas: Canvas) {
        val a = art ?: return
        if (t <= 0) return
        drawTitle(canvas, a)
        drawCard(canvas, a)
        for (s in sparks) {
            val bmp = a.spark ?: break
            val sz = PrizeFx.sparkSize(s.f)
            val size = bmp.width * sz / 256f
            val h = bmp.height * sz / 256f
            paint.alpha = sz.coerceAtMost(255)
            canvas.drawBitmap(bmp, null, dst(s.x - size / 2, s.y - h / 2, size, h), paint)
            paint.alpha = 255
        }
    }

    private fun drawTitle(canvas: Canvas, a: Art) {
        val normal = a.title ?: return
        val white = a.titleWhite ?: return
        val left = 400f - normal.width / 2
        val top = titleY - normal.height / 2f
        if (t <= 0x80) {
            drawScattered(canvas, white, left, top, t * 2)
            return
        }
        canvas.drawBitmap(normal, null, dst(left, top, normal.width.toFloat(), normal.height.toFloat()), paint)
        val wa = PrizeFx.whiteAlpha(t)
        if (wa > 0f) {
            paint.alpha = (wa * 255).toInt()
            canvas.drawBitmap(white, null, dst(left, top, white.width.toFloat(), white.height.toFloat()), paint)
            paint.alpha = 255
        }
        val ref = a.ref1
        val mask = a.titleMask
        if (ref != null && mask != null && t in 0x100 until 0x200) {
            val shift = ((ref.width + normal.width) * (t - 0x100) / 256) - ref.width
            shine(canvas, ref, mask, left, top, normal.width, normal.height, shift, false)
        }
    }

    /** [src] slid by [shift] px, cut by [mask]'s blue channel and added over the frame. */
    private fun shine(canvas: Canvas, src: Bitmap, mask: Bitmap, left: Float, top: Float, w: Int, h: Int, shift: Int, repeat: Boolean) {
        val layer = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(layer)
        if (repeat) {
            var x = shift
            while (x < w) {
                if (x + src.width > 0) c.drawBitmap(src, x.toFloat(), 0f, null)
                x += src.width
            }
        } else {
            c.drawBitmap(src, shift.toFloat(), 0f, null)
        }
        c.drawBitmap(mask, null, Rect(0, 0, w, h), maskPaint)
        canvas.drawBitmap(layer, null, dst(left, top, w.toFloat(), h.toFloat()), if (repeat) paint else addPaint)
        layer.recycle()
    }

    /** 0x52deb0: the title in 4x2 blocks pushed away from the centre, collapsing as p grows. */
    private fun drawScattered(canvas: Canvas, bmp: Bitmap, left: Float, top: Float, p: Int) {
        if (p <= 0) return
        val w = bmp.width
        val h = bmp.height
        val table = PrizeFx.scatter
        val k = (w + h) - ((w + h) * p / 256)
        var seedX = 0
        var seedY = 1
        var y = 0
        while (y < h) {
            var x = 0
            while (x < w) {
                var dx = x - w / 2
                var dy = y - h / 2
                val len = sqrt((dx * dx + dy * dy).toDouble()).toInt()
                if (len != 0) { dx = dx * 0x100 / len; dy = dy * 0x100 / len }
                val bw = minOf(4, w - x)
                val bh = minOf(2, h - y)
                val ox = Math.floorDiv(table[(seedX + x) and 0xff] * dx * k, 65536)
                val oy = Math.floorDiv(table[(seedY + x) and 0xff] * dy * k, 65536)
                canvas.drawBitmap(bmp, Rect(x, y, x + bw, y + bh), dst(left + x + ox, top + y + oy, bw.toFloat(), bh.toFloat()), paint)
                x += 4
            }
            y += 2
            seedY += 0x26
            seedX += 0x1a
        }
    }

    private fun drawCard(canvas: Canvas, a: Art) {
        val cx = 400f
        val left = cx - PrizeFx.CARD_W / 2
        val top = cardY - PrizeFx.CARD_H / 2f
        val full = dst(left, top, PrizeFx.CARD_W.toFloat(), PrizeFx.CARD_H.toFloat())
        val back = a.back
        if (t <= 0x80) return
        if (t < 0x100) {
            back ?: return
            paint.alpha = ((PrizeFx.backFade(t) ?: 0f) * 255).toInt()
            canvas.drawBitmap(back, null, full, paint)
            paint.alpha = 255
            return
        }
        if (t <= 0x180) { back?.let { canvas.drawBitmap(it, null, full, paint) }; return }
        PrizeFx.flip(t)?.let { (w, showFace) ->
            val bmp = if (showFace) face else back
            bmp?.let { canvas.drawBitmap(it, null, dst(cx - w / 2, top, w, PrizeFx.CARD_H.toFloat()), paint) }
            return
        }
        face?.let { canvas.drawBitmap(it, null, full, paint) }
        val ref2 = a.ref2
        if (ref2 != null && t > 0x200 && t <= 0x300) {
            val x = ((ref2.width + PrizeFx.CARD_W) * (t - 0x200) / 256) - ref2.width
            val l = maxOf(0, x)
            val srcX = maxOf(0, -x)
            val w = minOf(ref2.width - srcX, PrizeFx.CARD_W - l)
            if (w > 0) {
                val h = minOf(PrizeFx.CARD_H, ref2.height)
                canvas.drawBitmap(ref2, Rect(srcX, 0, srcX + w, h), dst(left + l, top, w.toFloat(), h.toFloat()), addPaint)
            }
        }
        if (t > 0x300) drawNew(canvas, a)
    }

    private fun drawNew(canvas: Canvas, a: Art) {
        val label = a.newLabel ?: return
        val scale = PrizeFx.newScale(t)
        val w = label.width * scale
        val h = label.height * scale
        val rect = dst(400f - w / 2, cardY - h / 2, w, h)
        paint.alpha = PrizeFx.newAlpha(t)
        canvas.drawBitmap(label, null, rect, paint)
        paint.alpha = 255
        val rain = a.rain
        val mask = a.newMask
        if (rain != null && mask != null) {
            val u = t and 0xff
            val shift = -(((0x100 - u) * rain.width) shr 8) + (t shr 8) * rain.width
            val layer = Bitmap.createBitmap(label.width, label.height, Bitmap.Config.ARGB_8888)
            val c = Canvas(layer)
            var x = shift
            while (x < label.width) {
                if (x + rain.width > 0) c.drawBitmap(rain, x.toFloat(), 0f, null)
                x += rain.width
            }
            c.drawBitmap(mask, null, Rect(0, 0, label.width, label.height), maskPaint)
            paint.alpha = PrizeFx.newAlpha(t)
            canvas.drawBitmap(layer, null, rect, paint)
            paint.alpha = 255
            layer.recycle()
        }
    }
}

package com.reaprojects.poc.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.widget.ImageView
import com.reaprojects.poc.data.GameClock

/**
 * The terrain background. Shows the stable field like an ImageView and, when the active terrain
 * changes, plays the game's transition from the reference (`duel_field_visual.gd`): Yugi's centre
 * band over `fie_eff`, Kaiba's cell flicker, Joey's horizontal brush.
 */
class FieldTransitionView(context: Context) : ImageView(context) {
    private var game = "yugi"
    private var from: Bitmap? = null
    private var to: Bitmap? = null
    private var base: Bitmap? = null
    private var startMs = 0L
    private var playing = false
    private var cells: FieldTransition.KaibaCells? = null
    private var brush: FieldTransition.JoeyBrush? = null
    private var maskIndex = -1
    private var mask: Bitmap? = null
    private val paint = Paint()
    private val maskPaint = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
    private val full = Rect(0, 0, FieldTransition.WIDTH, FieldTransition.HEIGHT)

    /** Switch from [old] to [new]; [intermediate] is Yugi's `fie_eff`. */
    fun transition(game: String, old: Bitmap, new: Bitmap, intermediate: Bitmap?) {
        this.game = game
        from = old
        to = new
        base = intermediate
        cells = if (game == "kaiba") FieldTransition.KaibaCells() else null
        brush = if (game == "joey") FieldTransition.JoeyBrush() else null
        maskIndex = -1
        startMs = GameClock.now()
        playing = true
        setImageBitmap(new)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val old = from
        val new = to
        if (!playing || old == null || new == null) {
            super.onDraw(canvas)
            return
        }
        val counter = ((GameClock.now() - startMs) / TICK_MS).toInt() * FieldTransition.STEP
        if (counter >= FieldTransition.END) {
            playing = false
            from = null
            to = null
            mask = null
            super.onDraw(canvas)
            return
        }
        canvas.save()
        canvas.scale(width / FieldTransition.WIDTH.toFloat(), height / FieldTransition.HEIGHT.toFloat())
        when (game) {
            "kaiba" -> drawKaiba(canvas, old, new, counter)
            "joey" -> drawJoey(canvas, old, new, counter)
            else -> drawYugi(canvas, old, new, counter)
        }
        canvas.restore()
        postInvalidateOnAnimation()
    }

    private fun drawYugi(canvas: Canvas, old: Bitmap, new: Bitmap, counter: Int) {
        base?.let { canvas.drawBitmap(it, null, full, null) }
        if (counter >= 64 && counter < 320) return
        val field = if (counter < 64) old else new
        if (counter == 0) {
            canvas.drawBitmap(field, null, full, null)
            return
        }
        val displacement = FieldTransition.displacement(counter)
        val half = FieldTransition.HEIGHT / 2
        val solidTop = half - displacement - 32  // rows above this are fully opaque
        val solidBottom = half + displacement + 32
        fun strip(y: Int, alpha: Float) {
            if (alpha <= 0f) return
            paint.alpha = (alpha * 255f).toInt()
            val rect = Rect(0, y, FieldTransition.WIDTH, y + 1)
            canvas.drawBitmap(field, rect, rect, paint)
        }
        paint.alpha = 255
        if (solidTop > 0) {
            val rect = Rect(0, 0, FieldTransition.WIDTH, solidTop)
            canvas.drawBitmap(field, rect, rect, paint)
        }
        if (solidBottom < FieldTransition.HEIGHT) {
            val rect = Rect(0, solidBottom, FieldTransition.WIDTH, FieldTransition.HEIGHT)
            canvas.drawBitmap(field, rect, rect, paint)
        }
        for (y in maxOf(0, solidTop) until half) strip(y, FieldTransition.rowAlpha(y, displacement))
        for (y in half until minOf(FieldTransition.HEIGHT, solidBottom + 1)) strip(y, FieldTransition.rowAlpha(y, displacement))
        paint.alpha = 255
    }

    private fun drawKaiba(canvas: Canvas, old: Bitmap, new: Bitmap, counter: Int) {
        val state = cells ?: return
        state.advance(counter)
        canvas.drawBitmap(old, null, full, null)
        if (!state.showsNew(counter)) return
        for (index in state.cells) {
            val (x, y, w, h) = FieldTransition.kaibaCell(index).toList()
            val rect = Rect(x, y, x + w, y + h)
            canvas.drawBitmap(new, rect, rect, null)
        }
    }

    private fun drawJoey(canvas: Canvas, old: Bitmap, new: Bitmap, counter: Int) {
        canvas.drawBitmap(old, null, full, null)
        val shape = brush ?: return
        if (counter == 0) return
        val index = shape.maskIndex(counter)
        if (index != maskIndex) {
            maskIndex = index
            val bytes = shape.upTo(index)
            val pixels = IntArray(bytes.size) { (bytes[it].toInt() and 0xFF) shl 24 }
            mask = Bitmap.createBitmap(pixels, FieldTransition.WIDTH, FieldTransition.HEIGHT, Bitmap.Config.ARGB_8888)
        }
        val layer = canvas.saveLayer(0f, 0f, FieldTransition.WIDTH.toFloat(), FieldTransition.HEIGHT.toFloat(), null)
        canvas.drawBitmap(new, null, full, null)
        mask?.let { canvas.drawBitmap(it, 0f, 0f, maskPaint) }
        canvas.restoreToCount(layer)
    }

    private companion object {
        const val TICK_MS = 33L
    }
}

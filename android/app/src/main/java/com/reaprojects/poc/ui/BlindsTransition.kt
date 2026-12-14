package com.reaprojects.poc.ui

import com.reaprojects.poc.data.PortSettings
import com.reaprojects.poc.data.GameClock
import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import android.view.animation.LinearInterpolator

/**
 * The original's generic scene wipe (0x525bf0), used between janken and
 * board: over 16 native ticks the new screen sweeps in row by row, rows of
 * each group of four alternating left and right, the odd ones half a wipe
 * late. The old screen is handed over as a snapshot and painted on top.
 */
object BlindsTransition {

    const val TICKS = 16
    const val STEP = 16
    const val DURATION_MS = TICKS * 33L

    /** The last screen of the previous activity, consumed once by the duel. */
    @Volatile
    private var snapshot: Bitmap? = null

    fun hold(bitmap: Bitmap?) {
        snapshot?.recycle()
        snapshot = bitmap
    }

    private fun take(): Bitmap? = snapshot.also { snapshot = null }

    /** Columns (of 800) of row [y] still showing the OLD screen at [progress] 0..256. */
    fun keptSpan(y: Int, progress: Int): IntRange {
        val row = y and 3
        val phase = if (progress >= 256) 256 else if (row == 0 || row == 2) progress else progress - 128
        val extent = minOf(800, (800 * maxOf(0, phase)) shr 7)
        if (extent <= 0) return 0 until 800
        return if (row < 2) extent until 800 else 0 until 800 - extent - 1
    }

    /** Snapshot of [root] at its current size (null when it has no size yet). */
    fun capture(root: View): Bitmap? {
        if (PortSettings.quickPlay || root.width <= 0 || root.height <= 0) return null
        return runCatching {
            Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888).also {
                root.draw(Canvas(it))
            }
        }.getOrNull()
    }

    /** Paints the held snapshot over [activity] and dissolves it away; false when there was none. */
    fun play(activity: Activity): Boolean {
        val bitmap = take() ?: return false
        val decor = activity.window.decorView as? ViewGroup ?: return false
        val view = BlindsView(activity, bitmap)
        decor.addView(view, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
            duration = GameClock.delay(DURATION_MS)
            interpolator = LinearInterpolator()
            addUpdateListener { view.progress = it.animatedValue as Float }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    decor.removeView(view)
                    bitmap.recycle()
                }
            })
            start()
        }
        return true
    }

    private class BlindsView(context: Context, private val old: Bitmap) : View(context) {
        var progress = 0f
            set(value) {
                field = value
                invalidate()
            }

        init {
            isClickable = false
            isFocusable = false
        }

        private val src = android.graphics.Rect()
        private val dst = android.graphics.Rect()

        override fun onDraw(canvas: Canvas) {
            val tick = (progress * TICKS).toInt()
            for (y in 0 until 600) {
                val span = keptSpan(y, tick * STEP)
                if (span.isEmpty()) continue
                dst.set(span.first * width / 800, y * height / 600, (span.last + 1) * width / 800, (y + 1) * height / 600)
                src.set(
                    dst.left * old.width / width, dst.top * old.height / height,
                    dst.right * old.width / width, dst.bottom * old.height / height,
                )
                canvas.drawBitmap(old, src, dst, null)
            }
        }
    }
}

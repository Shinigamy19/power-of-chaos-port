package com.reaprojects.poc.ui

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import android.view.animation.LinearInterpolator

/**
 * The original's janken -> board change is a BLINDS dissolve: the old
 * screen is cut into thin horizontal stripes that shrink while the new
 * screen shows through (footage `2026-11-12_01-06-20.mp4`, ~10 frames at
 * 20 fps = ~0.5 s). The old screen is handed over as a snapshot and
 * painted over the duel until the stripes are gone.
 */
object BlindsTransition {

    /** Stripe period in 600-high frame pixels. */
    const val PERIOD = 6f

    /** Whole transition, measured ~0.5 s. */
    const val DURATION_MS = 520L

    /** The last screen of the previous activity, consumed once by the duel. */
    @Volatile
    private var snapshot: Bitmap? = null

    fun hold(bitmap: Bitmap?) {
        snapshot?.recycle()
        snapshot = bitmap
    }

    private fun take(): Bitmap? = snapshot.also { snapshot = null }

    /** Fraction of each stripe still showing the OLD screen at [progress] 0..1. */
    fun oldShare(progress: Float): Float = 1f - progress.coerceIn(0f, 1f)

    /** Snapshot of [root] at its current size (null when it has no size yet). */
    fun capture(root: View): Bitmap? {
        if (root.width <= 0 || root.height <= 0) return null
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
        view.animate().setInterpolator(LinearInterpolator())
        android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
            duration = DURATION_MS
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

        override fun onDraw(canvas: Canvas) {
            val period = PERIOD * height / 600f
            val keep = period * oldShare(progress)
            if (keep < 0.5f) return
            var top = 0f
            while (top < height) {
                canvas.save()
                canvas.clipRect(0f, top, width.toFloat(), minOf(top + keep, height.toFloat()))
                canvas.drawBitmap(old, null, android.graphics.Rect(0, 0, width, height), null)
                canvas.restore()
                top += period
            }
        }
    }
}

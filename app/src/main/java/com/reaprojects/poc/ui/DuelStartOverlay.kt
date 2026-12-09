package com.reaprojects.poc.ui

import com.reaprojects.poc.data.GameClock
import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import android.view.animation.LinearInterpolator

/**
 * The "COMENZAR DUELO" beat the original shows right after the blinds
 * (footage `2026-11-12_01-06-20.mp4`, the blinds start at ~21.85 s):
 * the board darkens, the lettering (`duel/effect/duel_start_?`, 486x115)
 * zooms in from 1.4x, holds ~1.2 s, fades out, and the board brightens.
 * Times are measured in ms from the START of the blinds.
 */
object DuelStartTimeline {
    const val DIM_IN_FROM = 750L
    const val DIM_IN_TO = 950L
    const val TEXT_IN_AT = 950L
    const val TEXT_ZOOM_MS = 200L
    const val TEXT_OUT_FROM = 2150L
    const val TEXT_OUT_TO = 2350L
    const val DIM_OUT_TO = 2650L
    const val TOTAL_MS = DIM_OUT_TO
    const val MAX_DIM = 0.4f
    const val START_SCALE = 1.4f

    private fun ramp(ms: Long, from: Long, to: Long): Float =
        ((ms - from).toFloat() / (to - from)).coerceIn(0f, 1f)

    /** Board darkening 0..[MAX_DIM]: in at 0.75-0.95 s, out at 2.15-2.65 s. */
    fun dim(ms: Long): Float {
        val up = ramp(ms, DIM_IN_FROM, DIM_IN_TO)
        val down = ramp(ms, TEXT_OUT_FROM, DIM_OUT_TO)
        return MAX_DIM * up * (1f - down)
    }

    /** Lettering opacity: pops in at 0.95 s, gone by 2.35 s. */
    fun textAlpha(ms: Long): Float {
        val up = ramp(ms, TEXT_IN_AT, TEXT_IN_AT + TEXT_ZOOM_MS)
        val down = ramp(ms, TEXT_OUT_FROM, TEXT_OUT_TO)
        return up * (1f - down)
    }

    /** Lettering scale: 1.4 -> 1.0 over the first 200 ms. */
    fun textScale(ms: Long): Float =
        START_SCALE + (1f - START_SCALE) * ramp(ms, TEXT_IN_AT, TEXT_IN_AT + TEXT_ZOOM_MS)
}

/** Dim + lettering over the board; swallows touches while it plays. */
object DuelStartOverlay {

    fun play(activity: Activity, chrome: ChromeArt) {
        val decor = activity.window.decorView as? ViewGroup ?: return
        val art = chrome.loadKeyed("duel/effect/duel_start_s", ChromeArt.GREEN_KEY)
        val view = OverlayView(activity, art)
        decor.addView(view, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        android.animation.ValueAnimator.ofInt(0, DuelStartTimeline.TOTAL_MS.toInt()).apply {
            duration = GameClock.delay(DuelStartTimeline.TOTAL_MS)
            interpolator = LinearInterpolator()
            addUpdateListener { view.ms = (it.animatedValue as Int).toLong() }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    decor.removeView(view)
                }
            })
            start()
        }
    }

    private class OverlayView(context: Context, private val art: Bitmap?) : View(context) {
        var ms = 0L
            set(value) {
                field = value
                invalidate()
            }

        private val paint = Paint(Paint.FILTER_BITMAP_FLAG)

        init {
            isClickable = true
            isFocusable = false
        }

        override fun onDraw(canvas: Canvas) {
            val dim = DuelStartTimeline.dim(ms)
            if (dim > 0f) canvas.drawColor(Color.argb((dim * 255).toInt(), 0, 0, 0))
            val bitmap = art ?: return
            val alpha = DuelStartTimeline.textAlpha(ms)
            if (alpha <= 0f) return
            val scale = DuelStartTimeline.textScale(ms)
            val w = width * (bitmap.width / 800f) * scale
            val h = height * (bitmap.height / 600f) * scale
            val cx = width / 2f
            val cy = height / 2f
            paint.alpha = (alpha * 255).toInt()
            canvas.drawBitmap(
                bitmap, null,
                Rect((cx - w / 2).toInt(), (cy - h / 2).toInt(), (cx + w / 2).toInt(), (cy + h / 2).toInt()),
                paint,
            )
        }
    }
}

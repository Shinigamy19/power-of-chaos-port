package com.reaprojects.poc.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import android.view.View

/**
 * Animated BACKGROUND effect layer of the title screen (S11.1, user
 * report: "pone las animaciones en el background como el original").
 *
 * Draws the pack's `ti_ef_*` families ([TitlePresenter.titleEffects]) over
 * the fullscreen background and UNDER the logo/menu block: each family is
 * an opaque patch cycling its packed frames in order, placed through
 * [TitlePresenter.canvasRect] - the same per-axis transform the
 * background's `FIT_XY` stretch uses, so every effect stays glued to the
 * background feature it animates on any aspect (kaiba's red indicator
 * light, green panel lights, circuit arcs, ...). Yugi/Joey ship no
 * `ti_ef_*` files, so [TitleActivity] never attaches this view for them.
 *
 * The frame index is time-based (`TitleEffect.frameAt`, [TITLE_EFFECT_FPS]
 * declared assumption - see that KDoc for the missing-evidence list), and
 * the ticker only samples it every `FRAME_DELAY_MS`, so the cadence does
 * not drift with the display refresh rate. The ticker runs only while the
 * view is attached to a window.
 */
class TitleMenuView(
    context: Context,
    private val presenter: TitlePresenter,
    private val chrome: ChromeArt,
) : View(context) {

    private val effects: List<TitleEffect> = presenter.titleEffects()

    /** All packed frames per family, loaded once through the shared cache. */
    private val frames: List<List<Bitmap>> = effects.map { effect ->
        (0 until effect.frames).mapNotNull { frame -> chrome.load(effect.framePath(frame)) }
    }

    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val destination = RectF()
    private var startedAt = SystemClock.uptimeMillis()

    private val ticker = object : Runnable {
        override fun run() {
            invalidate()
            postDelayed(this, FRAME_DELAY_MS)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        startedAt = SystemClock.uptimeMillis()
        postDelayed(ticker, FRAME_DELAY_MS)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(ticker)
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val viewWidth = width
        val viewHeight = height
        if (viewWidth == 0 || viewHeight == 0 || effects.isEmpty()) return
        val elapsed = SystemClock.uptimeMillis() - startedAt
        effects.forEachIndexed { index, effect ->
            val family = frames[index]
            if (family.isEmpty()) return@forEachIndexed
            // frameAt already wraps into 0 until frames; the extra mod
            // keeps a partially shipped family (missing file) in range.
            val bitmap = family[effect.frameAt(elapsed) % family.size]
            val rect = presenter.canvasRect(
                effect.x, effect.y, effect.width, effect.height, viewWidth, viewHeight,
            )
            destination.set(rect.left, rect.top, rect.left + rect.width, rect.top + rect.height)
            canvas.drawBitmap(bitmap, null, destination, paint)
        }
    }

    private companion object {
        /** Ticker period of [TITLE_EFFECT_FPS] (whole milliseconds). */
        const val FRAME_DELAY_MS = 1000L / TITLE_EFFECT_FPS
    }
}

package com.reaprojects.poc.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View

/**
 * T35 (S13.4): the original-style action bubble popup, drawn from
 * [PopupBubblePresenter]'s measured layout (captures m4/hv201, L75):
 * white ellipse bubbles with a thin black outline and bold black text,
 * each trailing a shrinking thought-chain toward the card below.
 *
 * The view spans the whole 800x600 frame (frame px, stretched by the
 * container like the original's framebuffer), consumes a tap ONLY when
 * it lands on an enabled bubble (otherwise returns false so the host's
 * empty-tap dismissal keeps working - the same fall-through contract
 * the row popups had), and never intercepts anything else.
 */
class BubblePopupView(
    context: Context,
    private val items: List<PopupItem>,
    private val bubbles: List<PopupBubblePresenter.Bubble>,
    private val onPick: (PopupItem) -> Unit,
) : View(context) {

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = OUTLINE_PX
        color = Color.BLACK
    }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        textSize = TEXT_PX
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }

    init { isClickable = false; isFocusable = false }

    override fun onDraw(canvas: Canvas) {
        for (bubble in bubbles) {
            val a = if (bubble.enabled) 1f else DISABLED_ALPHA
            fill.alpha = (255 * a).toInt()
            outline.alpha = (255 * a).toInt()
            text.alpha = (255 * a).toInt()
            for (chain in bubble.chain) {
                val r = RectF(chain.left, chain.top, chain.right, chain.bottom)
                canvas.drawOval(r, fill)
                canvas.drawOval(r, outline)
            }
            val rect = RectF(bubble.x, bubble.y, bubble.x + bubble.w, bubble.y + bubble.h)
            canvas.drawOval(rect, fill)
            canvas.drawOval(rect, outline)
            // Fit-shrink: the ellipse width already follows the real
            // measurer, but a clamped MIN bubble can still be narrower
            // than its text - shrink the glyphs rather than clip them.
            val measured = text.measureText(bubble.label)
            val avail = bubble.w - TEXT_FIT_PAD
            text.textSize = if (measured > avail && measured > 0f) {
                TEXT_PX * (avail / measured)
            } else {
                TEXT_PX
            }
            canvas.drawText(
                bubble.label,
                bubble.cx,
                bubble.y + bubble.h / 2f + TEXT_BASELINE_FUDGE,
                text,
            )
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        // Claim the gesture only when the DOWN lands inside a bubble (a
        // blanket true would eat every tap in the full-frame view and
        // break the host's empty-tap dismissal); the UP picks the item.
        fun inside(): Int = bubbles.indexOfFirst { b ->
            b.enabled &&
                event.x >= b.x && event.x <= b.x + b.w &&
                event.y >= b.y && event.y <= b.y + b.h
        }
        when (event.action) {
            MotionEvent.ACTION_DOWN -> return inside() >= 0
            MotionEvent.ACTION_UP -> {
                val hit = inside()
                if (hit < 0) return false
                onPick(items[hit])
                return true
            }
            else -> return false
        }
    }

    companion object {
        /** Measured: the original's bubble outline is ~1.5 px. */
        private const val OUTLINE_PX = 1.5f

        /** Measured text: ~13 px bold caps inside a 19 px ellipse. */
        const val TEXT_PX = 13f

        /** Inner breathing room before the fit-shrink kicks in. */
        private const val TEXT_FIT_PAD = 6f

        /** Baseline nudge so the caps sit vertically centred (measured). */
        private const val TEXT_BASELINE_FUDGE = 4.5f

        private const val DISABLED_ALPHA = 0.45f
    }
}

package com.reaprojects.poc.ui

import com.reaprojects.poc.data.GameText.tr
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView

/**
 * The original's framed prompt (`duel/dialog`: `yoko_u`/`yoko_d` top and
 * bottom edges, `tate` side tile, `back` fill, `yes_?_n`/`no_?_n` buttons,
 * 111x33). Footage `2026-11-12_06-02-49.mp4` shows it at about (320,225),
 * 410x142 in frame space, with the buttons 60 px either side of the middle.
 * [layout] places a child by frame rect (the activity's own helper).
 */
class OriginalDialog(
    context: Context,
    private val chrome: ChromeArt,
    private val container: FrameLayout,
    private val layout: (Float, Float, Float, Float) -> FrameLayout.LayoutParams,
) {
    private val frame = ImageView(context).apply {
        scaleType = ImageView.ScaleType.FIT_XY
        visibility = View.GONE
        isClickable = true
    }
    private val text = TextView(context).apply {
        setTextColor(Color.WHITE)
        setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 14f)
        gravity = Gravity.CENTER
        visibility = View.GONE
    }
    private val yes = hit(context)
    private val no = hit(context)
    private val yesArt = ImageView(context).apply {
        scaleType = ImageView.ScaleType.FIT_XY
        visibility = View.GONE
    }
    private val noArt = ImageView(context).apply {
        scaleType = ImageView.ScaleType.FIT_XY
        visibility = View.GONE
    }
    private val ok = hit(context)
    private val okArt = ImageView(context).apply {
        scaleType = ImageView.ScaleType.FIT_XY
        visibility = View.GONE
    }
    private var onYes: () -> Unit = {}
    private var onNo: () -> Unit = {}

    init {
        container.addView(frame, layout(LEFT, TOP, WIDTH, HEIGHT))
        container.addView(text, layout(LEFT + 28f, TOP + 34f, WIDTH - 56f, 52f))
        container.addView(yesArt, layout(LEFT + WIDTH / 2f - 60f - 55f, TOP + HEIGHT - 58f, 111f, 33f))
        container.addView(noArt, layout(LEFT + WIDTH / 2f + 60f - 55f, TOP + HEIGHT - 58f, 111f, 33f))
        container.addView(yes, layout(LEFT + WIDTH / 2f - 60f - 55f, TOP + HEIGHT - 58f, 111f, 33f))
        container.addView(no, layout(LEFT + WIDTH / 2f + 60f - 55f, TOP + HEIGHT - 58f, 111f, 33f))
        container.addView(okArt, layout(LEFT + WIDTH / 2f - 55f, TOP + HEIGHT - 58f, 111f, 33f))
        container.addView(ok, layout(LEFT + WIDTH / 2f - 55f, TOP + HEIGHT - 58f, 111f, 33f))
        ok.setOnClickListener {
            hide()
            onYes()
        }
        yes.setOnClickListener {
            hide()
            onYes()
        }
        no.setOnClickListener {
            hide()
            onNo()
        }
    }

    private fun hit(context: Context): View = View(context).apply {
        setBackgroundColor(Color.TRANSPARENT)
        isClickable = true
        visibility = View.GONE
    }

    val isShowing: Boolean get() = frame.visibility == View.VISIBLE

    /** The dialog art is matted with magenta (the activity's other art uses green). */
    private fun key(path: String): Bitmap? = chrome.loadKeyed(path, MATTE)

    fun showConfirm(message: String, onYes: () -> Unit, onNo: () -> Unit) {
        this.onYes = onYes
        this.onNo = onNo
        frame.setImageBitmap(composeFrame())
        text.text = message
        yesArt.setImageBitmap(key("duel/dialog/yes_s_n") ?: key("duel/dialog/yes_e_n") ?: button(tr("Sí")))
        noArt.setImageBitmap(key("duel/dialog/no_s_n") ?: key("duel/dialog/no_e_n") ?: button("No"))
        for (v in arrayOf(frame, text, yesArt, noArt, yes, no)) {
            v.visibility = View.VISIBLE
            v.bringToFront()
        }
    }

    /** A message with a single OK button (the selection prompts of the original). */
    fun showMessage(message: String, onOk: () -> Unit) {
        this.onYes = onOk
        frame.setImageBitmap(composeFrame())
        text.text = message
        okArt.setImageBitmap(key("duel/dialog/ok_s_n") ?: key("duel/dialog/ok_e_n") ?: button("OK"))
        for (v in arrayOf(frame, text, okArt, ok)) {
            v.visibility = View.VISIBLE
            v.bringToFront()
        }
    }

    fun hide() {
        for (v in arrayOf(frame, text, yesArt, noArt, yes, no, okArt, ok)) v.visibility = View.GONE
    }

    /**
     * Kaiba and Joey ship their own dialog art (`win_*`, `dial_*`) under other names, so Yugi's `yoko_*`/`back`
     * pieces and `yes_s_n`-style buttons are absent there. Without a fallback the prompt had no frame and no
     * visible button (a soft lock). shortcut: plain panel and buttons, port the real art when it is decoded.
     */
    private fun panel(w: Int, h: Int, fill: Int, border: Int): Bitmap {
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        val box = android.graphics.RectF(1f, 1f, w - 1f, h - 1f)
        paint.color = fill
        canvas.drawRoundRect(box, 6f, 6f, paint)
        paint.style = android.graphics.Paint.Style.STROKE
        paint.strokeWidth = 2f
        paint.color = border
        canvas.drawRoundRect(box, 6f, 6f, paint)
        return out
    }

    private fun button(label: String): Bitmap {
        val out = panel(111, 33, 0xFF2A3A6A.toInt(), 0xFFD8B04A.toInt())
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 16f
            textAlign = android.graphics.Paint.Align.CENTER
        }
        Canvas(out).drawText(label, out.width / 2f, out.height / 2f + 6f, paint)
        return out
    }

    /** Edges + side tiles + fill, composed once per show at native size. */
    private fun composeFrame(): Bitmap {
        if (key("duel/dialog/back") == null) return panel(WIDTH.toInt(), HEIGHT.toInt(), 0xE6181C2C.toInt(), 0xFFD8B04A.toInt())
        val out = Bitmap.createBitmap(WIDTH.toInt(), HEIGHT.toInt(), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val top = key("duel/dialog/yoko_u")
        val bottom = key("duel/dialog/yoko_d")
        val side = key("duel/dialog/tate")
        val back = key("duel/dialog/back")
        val w = out.width
        val h = out.height
        val topH = top?.height ?: 0
        val bottomH = bottom?.height ?: 0
        back?.let { canvas.drawBitmap(it, null, Rect(0, topH, w, h - bottomH), null) }
        side?.let {
            var y = topH
            while (y < h - bottomH) {
                canvas.drawBitmap(it, 0f, y.toFloat(), null)
                canvas.drawBitmap(it, (w - it.width).toFloat(), y.toFloat(), null)
                y += it.height
            }
        }
        top?.let { canvas.drawBitmap(it, null, Rect(0, 0, w, topH), null) }
        bottom?.let { canvas.drawBitmap(it, null, Rect(0, h - bottomH, w, h), null) }
        return out
    }

    private companion object {
        const val MATTE = 0xB500FF
        const val LEFT = 320f
        const val TOP = 225f
        const val WIDTH = 410f
        const val HEIGHT = 142f
    }
}

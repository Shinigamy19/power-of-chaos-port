package com.reaprojects.poc.ui

import android.app.Dialog
import java.io.File
import android.widget.Button
import android.view.ViewGroup
import android.app.AlertDialog
import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.Window
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Colours and window art of one game, for the game select and its panels. */
class GameTheme private constructor(
    val game: String,
    val accent: Int,
    val edge: Int,
    private val plateTop: Int,
    private val plateBottom: Int,
) {
    /** A button plate; [lit] is the selected or pressed-in state. */
    fun plate(density: Float, lit: Boolean = false, enabled: Boolean = true): Drawable =
        GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            if (lit) intArrayOf(accent, edge) else intArrayOf(plateTop, plateBottom),
        ).apply {
            cornerRadius = 6f * density
            setStroke((2f * density).toInt(), if (lit) Color.WHITE else if (enabled) edge else DIM)
        }

    val textOnLit: Int = 0xFF1A1004.toInt()

    /** Space under the buttons, in frame pixels: Joey's riveted rail is taller. */
    val bottomPadding: Int = if (game == "joey") 42 else 26

    /** The game's own window frame, stretched around any size; a drawn one without its pack. */
    fun window(chrome: ChromeArt, density: Float, scale: Float): Drawable = when (game) {
        "kaiba" -> steelFrame(chrome)?.let { SlicedDrawable(it, 30, 30, 30, 30, scale) }
        "joey" -> fenceFrame(chrome)?.let { SlicedDrawable(it, 34, 40, 34, 52, scale) }
        else -> egyptianFrame(chrome)?.let { SlicedDrawable(it, 30, 35, 30, 22, scale) }
    } ?: plate(density)

    /** Kaiba's list frame is see-through, so it gets a dark back to read on. */
    private fun steelFrame(chrome: ChromeArt): Bitmap? {
        val frame = chrome.load("duel/list/waku_sentaku_b") ?: return null
        return backed(frame.width, frame.height, Rect(10, 10, frame.width - 10, frame.height - 10), 0xEE061626.toInt()) {
            drawBitmap(frame, 0f, 0f, null)
        }
    }

    /** Joey's prompt: the barred base and the riveted lower rail, dimmed behind the text. */
    private fun fenceFrame(chrome: ChromeArt): Bitmap? {
        val base = chrome.loadCornerKeyed("duel/dialog/dial_base") ?: return null
        val rail = chrome.loadCornerKeyed("duel/dialog/dial_bott") ?: return null
        val height = base.height + rail.height / 2
        return backed(base.width, height, null, 0) {
            drawBitmap(base, 0f, 0f, null)
            drawRect(Rect(18, 34, base.width - 18, height - 40), Paint().apply { color = 0xB0100804.toInt() })
            drawBitmap(rail, 0f, (height - rail.height).toFloat(), null)
        }
    }

    private fun backed(width: Int, height: Int, back: Rect?, color: Int, draw: Canvas.() -> Unit): Bitmap {
        val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        if (back != null) canvas.drawRect(back, Paint().apply { this.color = color })
        canvas.draw()
        return out
    }

    /** Yugi ships its prompt as pieces: top and bottom edges, a side tile and the fill. */
    private fun egyptianFrame(chrome: ChromeArt): Bitmap? {
        fun piece(name: String) = chrome.loadKeyed("duel/dialog/$name", DIALOG_MATTE)
        val back = piece("back") ?: return null
        val top = piece("yoko_u") ?: return null
        val bottom = piece("yoko_d") ?: return null
        val side = piece("tate") ?: return null
        val out = Bitmap.createBitmap(top.width, 220, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawBitmap(back, null, Rect(2, top.height / 2, out.width - 2, out.height - bottom.height / 2), null)
        var y = top.height
        while (y < out.height - bottom.height) {
            canvas.drawBitmap(side, 0f, y.toFloat(), null)
            canvas.drawBitmap(side, (out.width - side.width).toFloat(), y.toFloat(), null)
            y += side.height
        }
        canvas.drawBitmap(top, 0f, 0f, null)
        canvas.drawBitmap(bottom, 0f, (out.height - bottom.height).toFloat(), null)
        return out
    }

    companion object {
        private const val DIM = 0xFF77705E.toInt()
        private const val DIALOG_MATTE = 0xB500FF

        fun of(game: String): GameTheme = when (game) {
            "kaiba" -> GameTheme(game, 0xFF9AF2FF.toInt(), 0xFF3FB8D8.toInt(), 0xF0124060.toInt(), 0xF0061626.toInt())
            "joey" -> GameTheme(game, 0xFFFFC060.toInt(), 0xFFE0662A.toInt(), 0xF0672416.toInt(), 0xF0260C06.toInt())
            else -> GameTheme(game, 0xFFFFE27A.toInt(), 0xFFD4AF37.toInt(), 0xF0603812.toInt(), 0xF0241405.toInt())
        }
    }
}

/** Corners keep their shape; edges and centre stretch. */
private class SlicedDrawable(
    private val art: Bitmap,
    private val left: Int,
    private val top: Int,
    private val right: Int,
    private val bottom: Int,
    private val scale: Float,
) : Drawable() {
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)

    override fun draw(canvas: Canvas) {
        val sx = intArrayOf(0, left, art.width - right, art.width)
        val sy = intArrayOf(0, top, art.height - bottom, art.height)
        val dx = intArrayOf(bounds.left, bounds.left + (left * scale).toInt(), bounds.right - (right * scale).toInt(), bounds.right)
        val dy = intArrayOf(bounds.top, bounds.top + (top * scale).toInt(), bounds.bottom - (bottom * scale).toInt(), bounds.bottom)
        for (i in 0..2) for (j in 0..2) {
            canvas.drawBitmap(art, Rect(sx[i], sy[j], sx[i + 1], sy[j + 1]), Rect(dx[i], dy[j], dx[i + 1], dy[j + 1]), paint)
        }
    }

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in android.graphics")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

/** A window of the selected game: title, scrolling content and a row of buttons. */
class ThemedPanel(
    private val context: Context,
    private val theme: GameTheme,
    chrome: ChromeArt,
    title: String,
) {
    private val density = context.resources.displayMetrics.density
    private val screenW = context.resources.displayMetrics.widthPixels
    private val screenH = context.resources.displayMetrics.heightPixels
    private val dialog = Dialog(context)
    private val header = LinearLayout(context).apply {
        // Vertical centring plus a top margin would push the tabs out of the row.
        gravity = Gravity.CENTER_HORIZONTAL
        isBaselineAligned = false
    }
    private val body = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val scroll = ScrollView(context).apply { addView(body) }
    private val footer = LinearLayout(context).apply { gravity = Gravity.CENTER }

    init {
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            val scale = screenH / 600f
            background = theme.window(chrome, density, scale)
            setPadding((34 * scale).toInt(), (30 * scale).toInt(), (34 * scale).toInt(), (theme.bottomPadding * scale).toInt())
        }
        card.addView(
            label(title.uppercase(), theme.accent, 20f).apply {
                typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
                letterSpacing = 0.08f
                gravity = Gravity.CENTER
            },
        )
        card.addView(header)
        card.addView(scroll, LinearLayout.LayoutParams(MATCH, WRAP, 1f).apply { topMargin = dp(6) })
        card.addView(footer, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(8) })
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(card)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
    }

    fun text(value: String, color: Int = Color.WHITE, size: Float = 14f) {
        body.addView(label(value, color, size), LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = dp(6) })
    }

    fun heading(value: String) = text(value, theme.accent, 16f)

    /** A full-width plate; with a [value] it is a setting that shows its state. */
    fun row(name: String, value: String? = null, onClick: () -> Unit): TextView {
        val plate = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = theme.plate(density)
            setPadding(dp(16), 0, dp(16), 0)
            setOnClickListener { onClick() }
        }
        plate.addView(
            label(name, Color.WHITE, 15f).apply { if (value == null) gravity = Gravity.CENTER },
            LinearLayout.LayoutParams(0, WRAP, 1f),
        )
        val state = label(value.orEmpty(), theme.accent, 15f).apply { typeface = Typeface.DEFAULT_BOLD }
        if (value != null) plate.addView(state)
        body.addView(plate, LinearLayout.LayoutParams(MATCH, dp(42)).apply { bottomMargin = dp(7) })
        return state
    }

    /** Tabs above the content; [fill] rebuilds it for the chosen one. */
    fun tabs(names: List<String>, fill: (Int) -> Unit) {
        fun choose(index: Int) {
            for (i in names.indices) {
                (header.getChildAt(i) as TextView).apply {
                    background = theme.plate(density, lit = i == index)
                    setTextColor(if (i == index) theme.textOnLit else Color.WHITE)
                }
            }
            body.removeAllViews()
            scroll.scrollTo(0, 0)
            fill(index)
        }
        names.forEachIndexed { index, name ->
            header.addView(
                plateButton(name) { choose(index) },
                LinearLayout.LayoutParams(WRAP, dp(34)).apply { setMargins(dp(4), dp(6), dp(4), 0) },
            )
        }
        choose(0)
    }

    fun button(name: String, onClick: () -> Unit = {}): ThemedPanel {
        footer.addView(
            plateButton(name) {
                dialog.dismiss()
                onClick()
            },
            LinearLayout.LayoutParams(WRAP, dp(36)).apply { setMargins(dp(5), 0, dp(5), 0) },
        )
        return this
    }

    fun show(cancelable: Boolean = true): ThemedPanel {
        dialog.setCancelable(cancelable)
        dialog.show()
        dialog.window?.setLayout((screenW * 0.62f).toInt(), WRAP)
        return this
    }

    fun dismiss() = dialog.dismiss()

    private fun plateButton(name: String, onClick: () -> Unit) = label(name, Color.WHITE, 15f).apply {
        gravity = Gravity.CENTER
        minWidth = dp(110)
        setPadding(dp(16), 0, dp(16), 0)
        background = theme.plate(density)
        setOnClickListener { onClick() }
    }

    private fun label(value: String, color: Int, size: Float) = TextView(context).apply {
        text = value
        textSize = size
        setTextColor(color)
        setShadowLayer(3f, 1f, 1f, Color.BLACK)
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
    }

    private fun dp(value: Int): Int = (value * density).toInt()

    private companion object {
        const val MATCH = FrameLayout.LayoutParams.MATCH_PARENT
        const val WRAP = FrameLayout.LayoutParams.WRAP_CONTENT
    }
}

/** Dresses a system prompt of a game screen in that game's window, like [ThemedPanel]. */
fun AlertDialog.Builder.showThemed(activity: Activity, game: String): AlertDialog {
    val dialog = show()
    val window = dialog.window ?: return dialog
    val theme = GameTheme.of(game)
    val density = activity.resources.displayMetrics.density
    val scale = activity.resources.displayMetrics.heightPixels / 600f
    val roots = listOfNotNull(activity.getExternalFilesDir(null), activity.filesDir)
    val chrome = ChromeArt(roots.map { File(it, game) }, Games.chromeDir(game))
    window.setBackgroundDrawable(theme.window(chrome, density, scale))
    window.decorView.setPadding((30 * scale).toInt(), (30 * scale).toInt(), (30 * scale).toInt(), (theme.bottomPadding * scale).toInt())
    val titleId = activity.resources.getIdentifier("alertTitle", "id", "android")
    fun dress(view: View) {
        when {
            view is Button -> {
                view.setTextColor(Color.WHITE)
                view.background = theme.plate(density)
                (view.layoutParams as? ViewGroup.MarginLayoutParams)?.marginStart = (8 * density).toInt()
            }
            view is TextView && view.id == titleId -> {
                view.setTextColor(theme.accent)
                view.typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
            }
            view is TextView -> {
                view.setTextColor(Color.WHITE)
                view.setShadowLayer(3f, 1f, 1f, Color.BLACK)
            }
            view is ViewGroup -> for (i in 0 until view.childCount) dress(view.getChildAt(i))
        }
    }
    dress(window.decorView)
    return dialog
}

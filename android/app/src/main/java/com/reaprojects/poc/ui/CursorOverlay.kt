package com.reaprojects.poc.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import java.io.File

/**
 * The cursor of "Modo PC" (and of the keyboard, in either mode): the
 * original's hand (`cursor00`, `cursor01` while pressed), clicking with the
 * tip of its index finger. [PortActivity] owns one per screen.
 */
object CursorOverlay {

    private const val PREFS = "poc_audio"
    private const val KEY_PC_VIEW = "pc_view"

    /** Cursor size in px (the original art is 64x64). */
    const val SIZE = 160

    /** Click point inside the 64x64 art: the tip of the index finger (cursor00.yga: 007014). */
    const val HOT_X = 7f
    const val HOT_Y = 14f
    const val ART = 64f

    fun isPcViewEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_PC_VIEW, false)

    fun setPcView(context: Context, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_PC_VIEW, on).apply()
    }

    /** Where the view goes so that the finger tip lands on (x, y). */
    fun originFor(x: Float, y: Float): Pair<Float, Float> =
        Pair(x - HOT_X * SIZE / ART, y - HOT_Y * SIZE / ART)

    /** The original's hand: [open] is cursor00 (idle), [press] is cursor01 (click). */
    class Hand(val open: Bitmap, val press: Bitmap)

    /** Loads the shared hand art from any installed game's `chrome/cursor/`. */
    fun loadHand(context: Context): Hand? {
        val roots = listOfNotNull(context.getExternalFilesDir(null), context.filesDir)
        for (game in arrayOf("yugi", "kaiba", "joey")) {
            for (root in roots) {
                val dir = File(root, "$game/chrome/cursor")
                val open = BitmapFactory.decodeFile(File(dir, "cursor00.png").path) ?: continue
                val press = BitmapFactory.decodeFile(File(dir, "cursor01.png").path) ?: open
                return Hand(open, press)
            }
        }
        return null
    }

    /** The action icon art (hand + bubble, 80x80), keyed by `summon`, `act`, `set`, `atk`... */
    private val actions = HashMap<String, Bitmap?>()

    /** Size of the action art relative to the plain hand. */
    const val ACTION_ART = 80f

    /** `chrome/cursor/cursor_s_<key>.png` (Spanish, then English) from any installed pack. */
    fun loadAction(context: Context, key: String): Bitmap? = actions.getOrPut(key) {
        val roots = listOfNotNull(context.getExternalFilesDir(null), context.filesDir)
        var found: Bitmap? = null
        loop@ for (lang in arrayOf(com.reaprojects.poc.data.GameLanguage.current.art, "s", "e")) {
            for (game in arrayOf("yugi", "kaiba", "joey")) {
                for (root in roots) {
                    val file = File(root, "$game/chrome/cursor/cursor_${lang}_$key.png")
                    if (file.isFile) {
                        found = BitmapFactory.decodeFile(file.path)
                        if (found != null) break@loop
                    }
                }
            }
        }
        found
    }

    /** A white arrow with a dark outline: only when no pack ships the hand. */
    fun arrow(): Bitmap {
        val bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val path = Path().apply {
            moveTo(7f, 14f)
            lineTo(7f, 50f)
            lineTo(17f, 41f)
            lineTo(25f, 58f)
            lineTo(33f, 54f)
            lineTo(25f, 38f)
            lineTo(39f, 38f)
            close()
        }
        canvas.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt() })
        canvas.drawPath(
            path,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 3f
                strokeJoin = Paint.Join.ROUND
                color = 0xFF000000.toInt()
            },
        )
        return bitmap
    }

    fun create(context: Context, hand: Hand?): ImageView = ImageView(context).apply {
        setImageBitmap(hand?.open ?: arrow())
        scaleType = ImageView.ScaleType.FIT_XY
        visibility = View.GONE
        isClickable = false
        isFocusable = false
        layoutParams = FrameLayout.LayoutParams(SIZE, SIZE)
    }
}

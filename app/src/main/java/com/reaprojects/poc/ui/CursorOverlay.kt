package com.reaprojects.poc.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView

/**
 * The cursor of "Modo PC" (and of the keyboard, in either mode): a drawn
 * arrow whose tip is the click point. [PortActivity] owns one per screen.
 */
object CursorOverlay {

    private const val PREFS = "poc_audio"
    private const val KEY_PC_VIEW = "pc_view"

    /** Arrow size in px (tip at the top-left corner). */
    const val SIZE = 40

    fun isPcViewEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_PC_VIEW, false)

    fun setPcView(context: Context, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_PC_VIEW, on).apply()
    }

    /** A white arrow with a dark outline. */
    fun arrow(): Bitmap {
        val bitmap = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val path = Path().apply {
            moveTo(2f, 2f)
            lineTo(2f, 30f)
            lineTo(10f, 23f)
            lineTo(16f, 36f)
            lineTo(22f, 33f)
            lineTo(16f, 21f)
            lineTo(27f, 21f)
            close()
        }
        canvas.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt() })
        canvas.drawPath(
            path,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 2.5f
                strokeJoin = Paint.Join.ROUND
                color = 0xFF000000.toInt()
            },
        )
        return bitmap
    }

    fun create(context: Context): ImageView = ImageView(context).apply {
        setImageBitmap(arrow())
        scaleType = ImageView.ScaleType.FIT_XY
        visibility = View.GONE
        isClickable = false
        isFocusable = false
        layoutParams = FrameLayout.LayoutParams(SIZE, SIZE)
    }
}

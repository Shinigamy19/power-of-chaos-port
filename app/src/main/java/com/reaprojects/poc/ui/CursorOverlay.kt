package com.reaprojects.poc.ui

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView

/**
 * S11.1/T82-followup: a lightweight cursor overlay used when the user picks
 * "Vista PC" in the options screen. The original PC game drives every screen
 * with a mouse cursor; Android has none, so this overlay paints a cursor
 * sprite that follows the finger and lets the rest of the UI keep its
 * click-based handlers (the finger becomes the mouse).
 *
 * Usage: call [attach] on an activity's root FrameLayout; the overlay is only
 * shown when [isPcViewEnabled] is true. Call [move] from the activity's
 * touch handler to reposition the cursor.
 */
object CursorOverlay {

    private const val PREFS = "poc_audio"
    private const val KEY_PC_VIEW = "pc_view"

    fun isPcViewEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_PC_VIEW, false)

    fun attach(root: FrameLayout, cursorBitmap: Bitmap?): ImageView {
        val cursor = ImageView(root.context).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            if (cursorBitmap != null) setImageBitmap(cursorBitmap)
            else setBackgroundColor(0xFFFFFFFF.toInt())
            visibility = if (isPcViewEnabled(root.context)) View.VISIBLE else View.GONE
        }
        root.addView(cursor, FrameLayout.LayoutParams(48, 48))
        return cursor
    }

    fun move(cursor: ImageView, x: Float, y: Float) {
        cursor.x = x
        cursor.y = y
    }

    fun setVisible(cursor: ImageView, visible: Boolean) {
        cursor.visibility = if (visible) View.VISIBLE else View.GONE
    }
}
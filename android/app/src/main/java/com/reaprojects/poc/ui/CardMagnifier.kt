package com.reaprojects.poc.ui

import com.reaprojects.poc.data.GameText.tr
import android.app.AlertDialog
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.util.TypedValue
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * The magnifier shared by the card list and the deck editor (L172/L173): a
 * drawn lens icon for the corner of the card art, and the large view it
 * opens - the full card on the left, its name, type, description and
 * ATK/DEF beside it, plus one screen-specific footer line.
 */
object CardMagnifier {

    /** Side of the icon bitmap in px (drawn once, shown at ~26 frame px). */
    private const val ICON_SIZE = 64

    /** A drawn magnifier icon (lens + handle) on a parchment disc. */
    fun icon(): Bitmap {
        val size = ICON_SIZE
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val disc = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xE6F4E4BE.toInt() }
        canvas.drawCircle(size / 2f, size / 2f, size / 2f - 1f, disc)
        val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
            color = 0xFF6B3A1A.toInt()
        }
        canvas.drawCircle(size / 2f, size / 2f, size / 2f - 2.5f, ring)
        val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 6f
            strokeCap = Paint.Cap.ROUND
            color = 0xFF2A1408.toInt()
        }
        canvas.drawCircle(27f, 27f, 12f, ink)
        canvas.drawLine(36f, 36f, 47f, 47f, ink.apply { strokeWidth = 8f })
        return bitmap
    }

    /**
     * Opens the large card view. [monster] adds the ATK/DEF line and
     * [footer] is the caller's own line (copies, games, deck count...).
     */
    fun show(context: Context, art: Bitmap?, info: DeckEditorPresenter.DetailInfo, monster: Boolean, footer: String) {
        val density = context.resources.displayMetrics.density
        fun px(dp: Int) = (dp * density).toInt()
        // Landscape: the card on the left, its text beside it (readable
        // without scrolling past the picture).
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(px(20), px(16), px(20), px(8))
        }
        val artH = (context.resources.displayMetrics.heightPixels * 0.70f).toInt()
        root.addView(
            ImageView(context).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                adjustViewBounds = true
                setImageBitmap(art)
            },
            LinearLayout.LayoutParams((artH * 200 / 290), artH),
        )
        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(20), 0, 0, 0)
        }
        root.addView(
            ScrollView(context).apply { addView(content) },
            LinearLayout.LayoutParams(0, artH, 1f),
        )
        fun line(text: String, sp: Float, bold: Boolean = false) {
            if (text.isBlank()) return
            content.addView(
                TextView(context).apply {
                    this.text = text
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
                    typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                    setPadding(0, px(6), 0, 0)
                },
            )
        }
        line(info.name, 22f, bold = true)
        line(info.typeLabel, 17f)
        line(info.description, 17f)
        if (monster) line(CollectionPresenter.statsLine(info.atk, info.def), 17f, bold = true)
        line(footer, 14f)
        AlertDialog.Builder(context)
            .setView(root)
            .setPositiveButton(tr("Cerrar"), null)
            .show()
    }
}

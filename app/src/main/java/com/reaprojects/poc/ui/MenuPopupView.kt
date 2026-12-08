package com.reaprojects.poc.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View

/**
 * Menú de acciones del duelo dibujado con el arte ORIGINAL del diálogo,
 * como el menú mobile del reference de referencia (veredicto en
 * odd/analysis/reference-comparison.md):
 *  - Marco por juego: Yugi `yoko_u` (arriba) + `back` (medio) + `yoko_d`
 *    (abajo) + `tate` (pilares); Kaiba `win_top` + `win_mid` + `win_bot_non`.
 *  - Filas de opción con el arte del original: Yugi `sentaku_1` (normal) /
 *    `sentaku_3` (resaltada); Kaiba `3taku_off` / `3taku_on`.
 *  - El resaltado sigue al dedo: DOWN resalta la fila, UP dentro de la misma
 *    fila dispara la acción.
 *
 * Si el pack no trae el arte, la vista cae a un marco plano con las filas
 * como texto (nunca queda vacía).
 */
class MenuPopupView(
    context: Context,
    private val pieces: Pieces,
    private val items: List<PopupItem>,
    private val onPick: (PopupItem) -> Unit,
) : View(context) {

    /** Arte del marco y de las filas (bitmaps ya decodificados del pack). */
    data class Pieces(
        val top: Bitmap? = null,
        val middle: Bitmap? = null,
        val bottom: Bitmap? = null,
        val side: Bitmap? = null,
        val optionOff: Bitmap? = null,
        val optionOn: Bitmap? = null,
    )

    companion object {
        /** Ancho del popup en píxeles del marco 800x600 (como el panel previo). */
        const val WIDTH = 180f
        const val TOP_H = 24f
        const val BOTTOM_H = 19f
        const val ROW_H = 18f
        const val PAD = 6f
        /** Línea base del texto dentro de la fila. */
        const val TEXT_BASE = 13f

        /** Fila calculada (puro Kotlin: RectF es un stub en tests JVM). */
        data class Row(val left: Float, val top: Float, val right: Float, val bottom: Float)

        /** Alto total del popup para `rows` filas. */
        fun popupHeight(rows: Int): Float = TOP_H + BOTTOM_H + rows * ROW_H + PAD

        /** Fila `index` (en coordenadas del view). */
        fun rowRect(index: Int, width: Float = WIDTH): Row {
            val top = TOP_H + index * ROW_H
            return Row(PAD, top, width - PAD, top + ROW_H)
        }

        /** Fila bajo `y`, o -1. */
        fun rowAt(y: Float, rows: Int): Int {
            val i = ((y - TOP_H) / ROW_H).toInt()
            return if (y >= TOP_H && i in 0 until rows) i else -1
        }
    }

    private val framePaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 10f
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }
    private val rect = RectF()
    private var highlighted = -1

    init {
        isClickable = true
        isFocusable = false
    }

    private val rows: Int get() = items.size
    override fun getSuggestedMinimumHeight(): Int = popupHeight(rows).toInt()

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val bottomTop = h - BOTTOM_H
        // Marco: piezas estiradas al ancho, como el 9-slice del original.
        pieces.top?.let {
            rect.set(0f, 0f, w, TOP_H)
            canvas.drawBitmap(it, null, rect, framePaint)
        }
        pieces.side?.let { side ->
            // Pilares verticales a 14 px del borde (yoko_u deja ese margen).
            val scaleX = w / (pieces.top?.width ?: 800).toFloat()
            val pillarW = side.width * scaleX
            val pillar = RectF(14f * scaleX, TOP_H - 1f, 14f * scaleX + pillarW, bottomTop + 1f)
            canvas.drawBitmap(side, null, pillar, framePaint)
            pillar.offset(w - 2f * pillar.left - pillarW, 0f)
            canvas.drawBitmap(side, null, pillar, framePaint)
        }
        pieces.middle?.let {
            rect.set(if (pieces.side != null) 20f else 0f, TOP_H, w - if (pieces.side != null) 20f else 0f, bottomTop)
            canvas.drawBitmap(it, null, rect, framePaint)
        } ?: run {
            framePaint.color = Color.argb(238, 32, 40, 56)
            rect.set(0f, TOP_H, w, bottomTop)
            canvas.drawRect(rect, framePaint)
        }
        pieces.bottom?.let {
            rect.set(0f, bottomTop, w, h)
            canvas.drawBitmap(it, null, rect, framePaint)
        }

        // Filas de opción.
        items.forEachIndexed { i, item ->
            val row = rowRect(i, w)
            rect.set(row.left, row.top, row.right, row.bottom)
            val on = i == highlighted
            val art = if (on) pieces.optionOn else pieces.optionOff
            if (art != null) {
                canvas.drawBitmap(art, null, rect, framePaint)
            } else {
                framePaint.color = if (on) Color.rgb(90, 78, 40) else Color.rgb(40, 44, 52)
                canvas.drawRoundRect(rect, 2f, 2f, framePaint)
            }
            textPaint.color = if (item.enabled) (if (on) Color.rgb(255, 224, 130) else Color.WHITE)
                else Color.argb(0x66, 255, 255, 255)
            canvas.drawText(item.label, rect.centerX(), rect.top + TEXT_BASE, textPaint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                val i = rowAt(event.y, rows)
                if (i != highlighted) {
                    highlighted = i
                    invalidate()
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                val i = rowAt(event.y, rows)
                val was = highlighted
                highlighted = -1
                invalidate()
                if (i >= 0 && i == was && i < items.size) {
                    if (items[i].enabled) onPick(items[i])
                }
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                highlighted = -1
                invalidate()
                return true
            }
        }
        return super.onTouchEvent(event)
    }
}

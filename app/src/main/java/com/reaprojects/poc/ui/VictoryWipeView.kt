package com.reaprojects.poc.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View

/**
 * T37 (S13.6): the duel-end slat wipe measured from the original's
 * demo-win capture `k317` (L80): horizontal black bars on a 16 px
 * pitch growing top-to-bottom (the top rows were further along
 * mid-sweep) until the frame is fully black (`k318`).
 */
class VictoryWipeView(context: Context) : View(context) {

    /** 0..1 sweep; 1.0 = fully black (held during the wall reveal). */
    var wipeProgress = 0f

    private val paint = Paint().apply { color = Color.BLACK }

    override fun onDraw(canvas: Canvas) {
        val count = VictoryFxPresenter.slatCount()
        val width = width.toFloat()
        for (i in 0 until count) {
            val start = (i.toFloat() / count) * VictoryFxPresenter.SLAT_STAGGER
            val local =
                ((wipeProgress - start) / (1f - VictoryFxPresenter.SLAT_STAGGER))
                    .coerceIn(0f, 1f)
            if (local <= 0f) continue
            val top = i * VictoryFxPresenter.SLAT_PITCH
            canvas.drawRect(
                0f,
                top.toFloat(),
                width,
                top + VictoryFxPresenter.SLAT_PITCH * local,
                paint,
            )
        }
    }
}

package com.reaprojects.poc.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.os.SystemClock
import android.view.View
import com.reaprojects.poc.data.Match

/**
 * The three match boxes beside a player's life points (`duel/life/match.txt`,
 * reference `_draw_match_marks`). Each box is a horizontal band of one sprite; the
 * duel being played blinks. [side] 0 = player, 1 = rival.
 */
class MatchMarksView private constructor(
    context: Context,
    private val side: Int,
    private val art: List<Bitmap?>,
    private val bands: IntArray,
) : View(context) {

    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)

    override fun onDraw(canvas: Canvas) {
        val sx = width / (art[0]?.width ?: return).toFloat()
        val sy = height / bands[3].toFloat()
        for (i in 0 until 3) {
            val result = Match.results[i]
            val index = when {
                i >= Match.duel -> 0
                i == Match.duel - 1 && result == 0 -> ((SystemClock.uptimeMillis() / BLINK_MS) % 2).toInt() + 1
                else -> side + 1 + 2 * result
            }
            val bitmap = art.getOrNull(index) ?: continue
            canvas.drawBitmap(
                bitmap,
                Rect(0, bands[i], bitmap.width, bands[i + 1]),
                RectF(0f, bands[i] * sy, bitmap.width * sx, bands[i + 1] * sy),
                paint,
            )
        }
        postInvalidateDelayed(BLINK_MS)
    }

    companion object {
        private const val BLINK_MS = 528L  // 16 ticks of 33 ms

        /** The two views with their 800x600 frame rects, rival first; empty when the pack lacks the art. */
        fun create(context: Context, chrome: ChromeArt): List<Pair<MatchMarksView, FrameRect>> {
            val lines = chrome.readText("duel/life/match.txt").orEmpty().lines()
                .map { it.substringBefore("//").trim() }
                .filter { it.isNotEmpty() }
                .map { it.split(Regex("\\s+")) }
            if (lines.size < 9) return emptyList()
            val art = lines.map { chrome.loadAutoKeyed("duel/life/" + it[0].substringBeforeLast('.')) }
            val width = art[0]?.width ?: return emptyList()
            // "XXXYYYZZZ" = x, rival y, player y; "AABBCC" = the end of each of the three bands.
            val xy = lines[0].getOrNull(1)?.toIntOrNull() ?: return emptyList()
            val steps = lines[1].getOrNull(1)?.toIntOrNull() ?: return emptyList()
            val bands = intArrayOf(0, steps / 10000, steps / 100 % 100, steps % 100)
            val x = (xy / 1_000_000).toFloat()
            return listOf(1 to xy / 1000 % 1000, 0 to xy % 1000).map { (side, y) ->
                MatchMarksView(context, side, art, bands) to
                    FrameRect(x, y.toFloat(), x + width, (y + bands[3]).toFloat())
            }
        }
    }
}

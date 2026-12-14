package com.reaprojects.poc.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import android.view.View
import com.reaprojects.poc.data.Match
import kotlin.math.PI
import kotlin.math.sin

/**
 * The match scoreboard (`duel/match/match.txt`, reference `match_board.gd`, original 0x433090):
 * one mark per played duel and, once decided, the WIN / LOSE / DRAW label.
 *
 * Timeline in 33 ms ticks, as the original: the board grows in (0..32), the last duel's marks
 * blink (32..64), then the label drops in (64..96). Taps count once it has all played.
 * shortcut: no screen shake nor closing fold.
 */
class MatchBoardView(context: Context, private val chrome: ChromeArt, private val game: String) : View(context) {

    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val art = mutableListOf<Bitmap?>()
    private val values = mutableListOf<Int>()
    private val joeyExtra: Int

    init {
        val lines = chrome.readText("duel/match/match.txt").orEmpty().lines()
            .map { it.substringBefore("//").trim() }
            .filter { it.isNotEmpty() }
        for (line in lines) {
            val parts = line.split(Regex("\\s+"))
            val path = "duel/match/" + parts[0].replace("?", "s").substringBeforeLast('.').lowercase()
            art += chrome.loadAutoKeyed(path)
            values += parts.getOrNull(1)?.toIntOrNull() ?: 0
        }
        joeyExtra = if (lines.any { it.startsWith("close_m_") }) 1 else 0
        isClickable = true
    }

    private val startedAt = SystemClock.uptimeMillis()
    private val ticks: Int get() = ((SystemClock.uptimeMillis() - startedAt) / TICK_MS).toInt()

    override fun performClick(): Boolean {
        if (ticks < if (Match.outcome != 0) 96 else 64) return true
        return super.performClick()
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(0xC0000000.toInt())
        val board = art.getOrNull(0) ?: return
        val scale = minOf(width / 800f, height / 600f)
        canvas.translate((width - 800 * scale) / 2, (height - 600 * scale) / 2)
        canvas.scale(scale, scale)
        val t = ticks
        val grow = sin(minOf(t, 32) / 32f * (PI.toFloat() / 2))
        val left = 400f - board.width / 2
        val top = 300f - board.height / 2
        canvas.save()
        // Kaiba fades the board in; the others scale it up from the centre.
        if (game == "kaiba") paint.alpha = (255 * grow).toInt() else canvas.scale(grow, grow, 400f, 300f)
        canvas.drawBitmap(board, left, top, paint)

        // Kaiba anchors marks at their top-left and packs a second offset in the thousands.
        val kaiba = game == "kaiba"
        val lastHidden = t in 32 until 64 && (t / 4) % 2 == 0
        for (i in 0 until if (lastHidden) Match.duel - 1 else Match.duel) {
            val x = left + values[1] + (values[3] % 1000) * i
            val y = top + values[2] + if (kaiba) (values[3] / 1000) * i else 0
            val dx = if (kaiba) (values[4] / 1000).toFloat() else 0f
            val dy = (values[4] % 1000).toFloat()
            // Top row is the rival, bottom row the player.
            when (Match.results[i]) {
                1 -> {
                    mark(canvas, 3 + joeyExtra, x, y, kaiba)
                    mark(canvas, 1, x + dx, y + dy, kaiba)
                }
                2 -> {
                    mark(canvas, 2, x, y, kaiba)
                    mark(canvas, 3, x + dx, y + dy, kaiba)
                }
                3 -> if (kaiba) {
                    mark(canvas, 4, x, y, true)
                    mark(canvas, 4, x + dx, y + dy, true)
                } else {
                    mark(canvas, 4 + joeyExtra, x, y + dy / 2, false)
                }
            }
        }
        canvas.restore()
        paint.alpha = 255
        val label = art.getOrNull(Match.outcome + 4 + joeyExtra)
        if (Match.outcome != 0 && label != null && t >= 64) {
            val shrink = 1.5f - 0.5f * sin(minOf(t - 64, 32) / 32f * (PI.toFloat() / 2))
            canvas.save()
            canvas.scale(shrink, shrink, 400f, 300f)
            canvas.drawBitmap(label, 400f - label.width / 2, 300f - label.height / 2, paint)
            canvas.restore()
        }
        if (t < 96) postInvalidateOnAnimation()
    }

    private fun mark(canvas: Canvas, index: Int, x: Float, y: Float, topLeft: Boolean) {
        val bitmap = art.getOrNull(index) ?: return
        val l = if (topLeft) x else x - bitmap.width / 2
        val t = if (topLeft) y else y - bitmap.height / 2
        canvas.drawBitmap(bitmap, null, RectF(l, t, l + bitmap.width, t + bitmap.height), paint)
    }

    private companion object {
        const val TICK_MS = 33L
    }
}

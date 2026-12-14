package com.reaprojects.poc.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.Typeface
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.view.MotionEvent
import android.view.View
import com.reaprojects.poc.data.GameLanguage

/** The art and layouts one game's tutorial needs, loaded by the activity from the pack. */
class TutorialArt(
    val chrome: ChromeArt,
    val menu: TutorialLayout,
    val popup: TutorialLayout,
    val portraitLeft: TutorialLayout?,
    val portraitRight: TutorialLayout?,
    val text: (Int) -> String,
) {
    private val letter get() = GameLanguage.current.art

    /** Backgrounds keep their pixels; sprites lose a canonical matte colour. */
    fun background(layout: TutorialLayout, index: Int): Bitmap? =
        chrome.load("tutorial/" + layout.resource(index, letter))

    fun sprite(layout: TutorialLayout, index: Int): Bitmap? =
        chrome.loadAutoKeyed("tutorial/" + layout.resource(index, letter))

    /** Bubble tails and the arrow sit on a matte that differs per game (near green, purple). */
    fun greenKeyed(layout: TutorialLayout, index: Int): Bitmap? =
        chrome.loadCornerKeyed("tutorial/" + layout.resource(index, letter))
}

/**
 * The tutorial screen on the original's 800x600 canvas: the menu of each game (Yugi's four
 * lesson buttons, Kaiba's six with his animated entrance), and the lesson presentation
 * (portrait, speech bubble, spotlight). Geometry and timings follow the reference's
 * `tutorial_menu*.gd` and `tutorial_overlay*.gd`.
 */
class TutorialView(
    context: Context,
    private val art: TutorialArt,
    private val game: String,
    /** Lesson mode shows only the overlay: portrait, bubble and spotlight. */
    val lessonMode: Boolean = false,
) : View(context) {

    interface Listener {
        /** A menu entry was chosen: 0-based lesson, or [endIndex] for the END button. */
        fun onChoose(index: Int)
    }

    var listener: Listener? = null

    private val kaiba = game == "kaiba"
    val endIndex: Int = if (kaiba) 6 else 4

    val stage = TutorialStage(::measureText, art.popup.value(0), art.popup.value(1))

    var lessonBackground: Bitmap? = null

    private var selected = -1
    private var menuTicks = 0
    private var intro = 0
    private var frame = 0
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val shade = Paint().apply { color = 0x80000000.toInt() }
    private val line = Paint().apply { color = Color.WHITE }
    private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 21f
        color = 0xFF080808.toInt()
        typeface = Typeface.SANS_SERIF
    }
    private val hole = Path()
    private val src = Rect()
    private val dst = Rect()

    init {
        if (!lessonMode) {
            stage.showPortrait(0)
            if (!kaiba) stage.talking = false
            if (kaiba) help(0x10ae)
        }
    }

    // ------------------------------------------------------------------ menu

    private fun help(id: Int) =
        stage.showBubble(art.text(id), 0, manual = false, at = 200 to 484, tail = 0)

    private fun select(index: Int) {
        if (selected == index) return
        selected = index
        if (kaiba) {
            if (index in 0..5) help(0x10b0 + index)
        } else if (index in 0..3) {
            stage.showBubble(art.text(0x105e + index), if (index < 2) 0 else 1, manual = false, tail = if (index < 2) -1 else 1)
        } else {
            stage.closeBubble()
        }
    }

    private fun buttonRect(index: Int): Rect? {
        val entry = index + if (kaiba) 4 else 5
        val bmp = art.sprite(art.menu, entry) ?: return null
        val x = art.menu.x(entry)
        val y = art.menu.y(entry)
        return Rect(x, y, x + bmp.width, y + bmp.height)
    }

    private fun hit(x: Int, y: Int): Int {
        for (i in 0..endIndex) if (buttonRect(i)?.contains(x, y) == true) return i
        return -1
    }

    private fun ready(): Boolean = if (kaiba) intro == 256 else menuTicks > 15

    /** One native tick of the menu (30 Hz); lessons tick the stage through their runner. */
    fun tickMenu() {
        frame++
        menuTicks++
        if (kaiba) {
            if (intro < 128) intro += 8 else if (intro == 128) intro = 256
        }
        stage.tick()
        invalidate()
    }

    fun tickLesson() {
        frame++
        invalidate()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked != MotionEvent.ACTION_DOWN) return true
        val x = (event.x * WIDTH / width).toInt()
        val y = (event.y * HEIGHT / height).toInt()
        if (lessonMode) {
            stage.accept()
            return true
        }
        if (!ready()) return true
        val index = hit(x, y)
        when {
            index < 0 -> stage.accept()
            index != selected -> select(index)
            index == endIndex -> listener?.onChoose(index)
            kaiba -> if (!stage.busy()) listener?.onChoose(index)
            else -> if (stage.counter == 256) listener?.onChoose(index)
        }
        return true
    }

    // ------------------------------------------------------------------ text

    private fun spans(text: TutorialText, typed: Int): SpannableStringBuilder {
        val out = SpannableStringBuilder(text.plain)
        text.bold.forEach { out.setSpan(StyleSpan(Typeface.BOLD), it.first, it.last + 1, Spanned.SPAN_INCLUSIVE_INCLUSIVE) }
        text.colors.forEach { (r, c) -> out.setSpan(ForegroundColorSpan(c), r.first, r.last + 1, Spanned.SPAN_INCLUSIVE_INCLUSIVE) }
        if (typed < out.length) {
            out.setSpan(ForegroundColorSpan(Color.TRANSPARENT), typed, out.length, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
        }
        return out
    }

    private fun layoutFor(text: CharSequence, width: Int): StaticLayout =
        StaticLayout.Builder.obtain(text, 0, text.length, textPaint, width)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(2f, 1f)
            .build()

    private fun bubbleWidth(): Int = (art.sprite(art.popup, 0)?.width ?: 515) - 64

    private fun measureText(text: TutorialText): Int = layoutFor(text.plain, bubbleWidth()).height

    // ------------------------------------------------------------------ draw

    private fun bmp(b: Bitmap?, canvas: Canvas, x: Int, y: Int) {
        if (b != null) canvas.drawBitmap(b, x.toFloat(), y.toFloat(), paint)
    }

    /** Draws the [index] sub-frame (`frame` of two stacked halves) of a feature sprite. */
    private fun feature(canvas: Canvas, layout: TutorialLayout, index: Int, frameNo: Int, baseX: Int, baseY: Int) {
        if (frameNo == 0) return
        val b = art.sprite(layout, index) ?: return
        val h = b.height / 2
        src.set(0, (frameNo - 1) * h, b.width, frameNo * h)
        val x = baseX + layout.x(index)
        val y = baseY + layout.y(index)
        dst.set(x, y, x + b.width, y + h)
        canvas.drawBitmap(b, src, dst, paint)
    }

    private fun drawPortrait(canvas: Canvas) {
        if (stage.counter <= 16) return
        val layout = (if (stage.side == 0) art.portraitLeft else art.portraitRight) ?: return
        if (kaiba) {
            val b = art.sprite(layout, (frame shr 4).inv() and 1) ?: return
            val x = layout.x(0)
            val left = x + b.width / 2 < 400
            val distance = if (left) x + b.width else 800 - x
            val shift = ((65536 - TutorialMath.cosFx(stage.counter / 2 - 128)).toLong() * distance / 65536).toInt()
            val bob = TutorialMath.cosFx((frame * 8 - 128) and 511) shr 14
            bmp(b, canvas, x + if (left) -shift else shift, layout.y(0) + bob)
            return
        }
        val b = art.sprite(layout, 0) ?: return
        val x = TutorialMath.portraitX(layout.x(0), b.width, stage.counter, stage.side)
        val y = layout.y(0)
        bmp(b, canvas, x, y)
        if (stage.blink < 4) {
            val f = TutorialMath.BLINK[stage.blink]
            feature(canvas, layout, 1, f, x, y)
            feature(canvas, layout, 2, f, x, y)
        }
        if (stage.talking && stage.bubbleVisible && !stage.textDone) {
            feature(canvas, layout, 3, TutorialMath.MOUTH[stage.ticks and 7], x, y)
        }
    }

    private fun drawBubble(canvas: Canvas) {
        if (!stage.bubbleVisible) return
        val popup = art.popup
        val tex = art.sprite(popup, stage.bubbleIndex) ?: return
        val atX = stage.bubbleX
        val top = stage.bubbleY - tex.height / 2
        bmp(tex, canvas, atX, top)
        val tail = stage.bubbleTail
        if (tail >= 0) {
            art.greenKeyed(popup, (tail and 3) + 3)?.let { t ->
                val x = if (tail and 2 != 0) tex.width - 2 else 2 - t.width
                val y = top + tex.height / 2 - t.height / 2 + if (tail and 1 != 0) 32 else -32
                bmp(t, canvas, atX + x, y)
            }
        }
        val layout = layoutFor(spans(stage.current, stage.typed), bubbleWidth())
        canvas.save()
        canvas.translate((atX + 32).toFloat(), (stage.bubbleY - layout.height / 2).toFloat())
        layout.draw(canvas)
        canvas.restore()
        if (stage.textDone && (stage.manual || stage.page + 1 < stage.pages.size)) {
            art.greenKeyed(popup, 7)?.let { arrow ->
                val h = arrow.height / 6
                val f = TutorialMath.ARROW[stage.arrowTick / 3]
                src.set(0, f * h, arrow.width, (f + 1) * h)
                val x = atX + tex.width - 40
                val y = top + tex.height - 32
                dst.set(x, y, x + arrow.width, y + h)
                canvas.drawBitmap(arrow, src, dst, paint)
            }
        }
    }

    private fun drawSpotlight(canvas: Canvas) {
        if (stage.spotlightCounter == 0) return
        val (cx, cy) = stage.spotCenter()
        val (hx, hy) = stage.spotHalf()
        hole.reset()
        hole.fillType = Path.FillType.EVEN_ODD
        hole.addRect(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), Path.Direction.CW)
        if (stage.spotlightRectangle) {
            hole.addRect((cx - hx).toFloat(), (cy - hy).toFloat(), (cx + hx).toFloat(), (cy + hy).toFloat(), Path.Direction.CW)
        } else {
            hole.addCircle(cx.toFloat(), cy.toFloat(), stage.spotDiameter() / 2f, Path.Direction.CW)
        }
        canvas.drawPath(hole, shade)
    }

    private fun outline(canvas: Canvas, from: Rect, to: Rect, t: Int) {
        fun lerp(a: Int, b: Int) = (a * (256 - t) + b * t) / 256
        val l = lerp(from.left, to.left)
        val tp = lerp(from.top, to.top)
        val r = lerp(from.right, to.right)
        val b = lerp(from.bottom, to.bottom)
        canvas.drawRect(l.toFloat(), tp.toFloat(), r.toFloat(), (tp + 1).toFloat(), line)
        canvas.drawRect(l.toFloat(), (b - 1).toFloat(), r.toFloat(), b.toFloat(), line)
        canvas.drawRect(l.toFloat(), tp.toFloat(), (l + 1).toFloat(), b.toFloat(), line)
        canvas.drawRect((r - 1).toFloat(), tp.toFloat(), r.toFloat(), b.toFloat(), line)
    }

    private fun entryRect(index: Int): Rect {
        val b = art.sprite(art.menu, index)
        val x = art.menu.x(index)
        val y = art.menu.y(index)
        return Rect(x, y, x + (b?.width ?: 0), y + (b?.height ?: 0))
    }

    private fun entry(canvas: Canvas, index: Int) =
        bmp(art.sprite(art.menu, index), canvas, art.menu.x(index), art.menu.y(index))

    private fun drawYugiMenu(canvas: Canvas) {
        bmp(art.background(art.menu, 0), canvas, 0, 0)
        for (i in 1..4) entry(canvas, i)
        if (selected >= 0) entry(canvas, selected + 5)
    }

    private fun drawKaibaMenu(canvas: Canvas) {
        bmp(art.background(art.menu, 0), canvas, 0, 0)
        if (intro < 256) {
            entry(canvas, 10)
            if (intro and 16 != 0) entry(canvas, 2)
            if (intro > 64) {
                val from = entryRect(2)
                val to = entryRect(1)
                val t = intro * 4 - 256
                outline(canvas, from, to, t)
                if (t > 32) outline(canvas, from, to, t - 32)
                if (t > 64) outline(canvas, from, to, t - 64)
            }
            if (intro == 128) entry(canvas, 1)
            return
        }
        entry(canvas, 1)
        if (selected in 0..5) {
            val b = art.sprite(art.menu, 3)
            bmp(b, canvas, art.menu.x(selected + 4) - art.menu.x(3), art.menu.y(selected + 4) - art.menu.y(3))
        }
        for (i in 4..9) entry(canvas, i)
        entry(canvas, if (selected == 6) 11 else 10)
    }

    override fun onDraw(canvas: Canvas) {
        canvas.save()
        canvas.scale(width / WIDTH.toFloat(), height / HEIGHT.toFloat())
        if (lessonMode) {
            canvas.drawColor(0xFF0B0B14.toInt())
            lessonBackground?.let { bmp(it, canvas, 0, 0) }
            drawSpotlight(canvas)
        } else if (kaiba) {
            drawKaibaMenu(canvas)
        } else {
            drawYugiMenu(canvas)
        }
        drawPortrait(canvas)
        drawBubble(canvas)
        canvas.restore()
    }

    companion object {
        const val WIDTH = 800
        const val HEIGHT = 600
    }
}

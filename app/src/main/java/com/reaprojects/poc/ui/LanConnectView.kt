package com.reaprojects.poc.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View
import com.reaprojects.poc.data.GameLanguage
import com.reaprojects.poc.net.LanHostInfo

/**
 * The state of the original's LAN screen (`lan_connect.gd`, 0x4207d0), at 30 Hz:
 * 1 name entry, 2 the shutter comes down over the switch, 3 host or guest, 4 the shutter moves
 * on (or back, `dir < 0`), 5 start the chosen role, 6 guest session list, 7 waiting.
 * The shutter is a sheet whose y is negative and rises to 0 as it covers the screen.
 */
class LanConnectModel(private val layout: TutorialLayout) {
    var state = 1
        private set
    var t = 0
        private set
    var choice = -1
        private set
    var shutter = -layout.y(1)
        private set
    private var dir = 0

    /** Name accepted: the switch plays its frames and the shutter drops. */
    fun confirmName() {
        if (state != 1) return
        state = 2
        t = 0
    }

    /** [host] true for Host, false for Guest; only from the choice screen. */
    fun pick(host: Boolean) {
        if (state != 3) return
        choice = if (host) 1 else 0
        state = 4
        dir = 0
        t = 0
    }

    fun started(host: Boolean) {
        if (state != 5) return
        state = if (host) 7 else 6
        t = 0
    }

    /** `_reverse`: from the list or the wait, the shutter goes back to Host / Guest. */
    fun reverse() {
        state = 4
        dir = -1
        t = 0
        choice = -1
    }

    /** The guest chose a session and now waits on the connection (the list stays visible). */
    fun waiting() {
        if (state == 6) state = 7
    }

    fun resume() {
        if (state == 7 && choice == 0) state = 6
    }

    fun tick() {
        when (state) {
            2 -> {
                val top = layout.y(1)
                val mid = layout.y(7)
                shutter = ((((0x10000 - TutorialMath.cosFx((t and 0x3f) * 8)).toLong() * (top - mid)) shr 17).toInt()) - top
                t++
                if (t > 0x1f) {
                    state = 3
                    t = 0
                }
            }
            4 -> {
                val mid = layout.y(7)
                val bottom = layout.y(11)
                val from = if (dir >= 0) mid else bottom
                val to = if (dir >= 0) bottom else mid
                shutter = ((((0x10000 - TutorialMath.cosFx((t * 8) and 0x1ff)).toLong() * (from - to)) shr 17).toInt()) - from
                t++
                if (t > 0x1f) {
                    state = if (dir >= 0) 5 else 3
                    t = 0
                    dir = 0
                }
            }
        }
    }

    /** Switch frame: 4 at rest, 3..0 while the name is confirmed. */
    fun switchFrame(): Int = when {
        state == 2 -> 3 - minOf(t / 2, 3)
        state > 2 -> 0
        else -> 4
    }

    companion object {
        /** Top of each switch frame inside `switch.bmp`. */
        val SWITCH_FRAMES = intArrayOf(0, 36, 64, 88, 108)
    }
}

/** The LAN screen art: `lan_duel/connect.txt` plus its bitmaps, by entry index. */
class LanConnectArt(val layout: TutorialLayout, val images: List<Bitmap?>) {
    fun size(index: Int): Pair<Int, Int> = images[index]?.let { it.width to it.height } ?: (0 to 0)

    companion object {
        /** Entries without art (`null.bmp`) only carry coordinates. */
        fun load(chrome: ChromeArt, layoutBytes: ByteArray): LanConnectArt? {
            val layout = TutorialLayout.parse(layoutBytes)
            if (layout.size < 15) return null
            val letter = GameLanguage.current.art
            val images = (0 until layout.size).map { i ->
                val name = layout.resource(i, letter)
                if (name.equals("null", ignoreCase = true)) null else loadSprite(chrome, i, "lan_duel/$name")
            }
            // Without the background and the shutter the screen cannot be drawn.
            if (images[0] == null || images[1] == null) return null
            return LanConnectArt(layout, images)
        }

        /** The background and shutter keep their pixels; the rest lose their matte. */
        private fun loadSprite(chrome: ChromeArt, index: Int, path: String): Bitmap? =
            when {
                index <= 1 -> chrome.load(path)
                // The wait and "no users" captions have a red matte around green letters.
                index == 12 || index == 13 -> chrome.loadCornerKeyed(path)
                else -> chrome.loadAutoKeyed(path)
            }
    }
}

/** The LAN screen on the original's 800x600 canvas. */
class LanConnectView(context: Context, private val art: LanConnectArt) : View(context) {

    interface Listener {
        fun onEditName()
        fun onNameConfirmed(name: String)
        fun onRole(host: Boolean)
        fun onSession(info: LanHostInfo)
        fun onManualAddress()
    }

    var listener: Listener? = null
    val model = LanConnectModel(art.layout)
    var name = ""
    var sessions: List<LanHostInfo> = emptyList()
    private var selected = -1
    private var tick = 0
    private val redText = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = NAME_COLOR; textAlign = Paint.Align.LEFT }
    private val sessionText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = NAME_COLOR
        textSize = SESSION_FONT
        typeface = Typeface.create("sans-serif", Typeface.BOLD)
    }
    private val longPress = Runnable { if (model.state == 6 && sessions.isEmpty()) listener?.onManualAddress() }

    fun step() {
        model.tick()
        tick++
        invalidate()
    }

    private fun layout() = art.layout

    private fun rect(index: Int, dx: Int = 0, dy: Int = 0): Rect {
        val (w, h) = art.size(index)
        val x = layout().x(index) + dx
        val y = layout().y(index) + dy
        return Rect(x, y, x + w, y + h)
    }

    private fun draw(canvas: Canvas, index: Int, x: Int, y: Int, source: Rect? = null) {
        val bmp = art.images[index] ?: return
        if (source == null) {
            canvas.drawBitmap(bmp, x.toFloat(), y.toFloat(), null)
        } else {
            canvas.drawBitmap(bmp, source, Rect(x, y, x + source.width(), y + source.height()), null)
        }
    }

    private fun switchFrameRect(frame: Int): Rect {
        val (w, h) = art.size(6)
        val top = LanConnectModel.SWITCH_FRAMES[frame]
        val next = if (frame + 1 < LanConnectModel.SWITCH_FRAMES.size) LanConnectModel.SWITCH_FRAMES[frame + 1] else h
        return Rect(0, top, w, next)
    }

    override fun onDraw(canvas: Canvas) {
        canvas.save()
        canvas.scale(width / WIDTH.toFloat(), height / HEIGHT.toFloat())
        val shutterX = layout().x(1)
        draw(canvas, 0, 0, 0)
        draw(canvas, 1, shutterX, model.shutter)
        val frame = model.switchFrame()
        val source = switchFrameRect(frame)
        draw(canvas, 6, layout().x(6), layout().y(6) + source.top, source)
        if (model.choice >= 0) {
            val index = if (model.choice == 1) 9 else 10
            draw(canvas, index, shutterX + layout().x(index), layout().y(index) + model.shutter)
        }
        if (model.state > 4) {
            if (model.choice == 0) drawSessions(canvas, shutterX) else if (model.state == 7) draw(canvas, 12, layout().x(12), layout().y(12))
        }
        if (model.state == 1) {
            draw(canvas, 3, layout().x(3), layout().y(3))
        } else if (model.state == 3) {
            draw(canvas, 8, layout().x(8), layout().y(8))
        }
        // The name stays on the box once confirmed (the reference's LineEdit is never removed).
        drawName(canvas)
        canvas.restore()
    }

    /** 44e420 writes the name in red Courier New over the white box of `2p_duel`. */
    private fun drawName(canvas: Canvas) {
        redText.typeface = Typeface.MONOSPACE
        redText.textSize = 12f
        val box = rect(4).also { it.right = it.left + layout().x(5); it.bottom = it.top + layout().y(5) }
        val shown = if (name.isEmpty()) "" else name
        canvas.drawText(shown, box.left.toFloat(), box.centerY() + 4f, redText)
    }

    private fun drawSessions(canvas: Canvas, shutterX: Int) {
        val rowSize = art.size(14)
        val x = shutterX + layout().x(14)
        val y = layout().y(14) + model.shutter
        if (sessions.isEmpty()) {
            draw(canvas, 13, layout().x(13), layout().y(13))
            return
        }
        // The selection is fixed while browsing and blinks while the join is pending.
        val showSelection = model.state == 6 || (tick / 2) and 1 != 0
        sessions.forEachIndexed { i, info ->
            val top = y + rowSize.second * i
            if (i == selected && showSelection) draw(canvas, 14, x, top)
            val width = sessionText.measureText(info.name)
            val base = top + rowSize.second / 2f + (-sessionText.ascent() - sessionText.descent()) / 2f
            canvas.drawText(info.name, x + (rowSize.first - width) / 2f, base, sessionText)
        }
    }

    /** Rows of the list, in canvas pixels. */
    private fun rowAt(x: Int, y: Int): Int {
        val rowSize = art.size(14)
        val left = layout().x(1) + layout().x(14)
        val top = layout().y(14) + model.shutter
        for (i in sessions.indices) {
            val r = Rect(left, top + rowSize.second * i, left + rowSize.first, top + rowSize.second * (i + 1))
            if (r.contains(x, y)) return i
        }
        return -1
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val x = (event.x * WIDTH / width).toInt()
        val y = (event.y * HEIGHT / height).toInt()
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                handleDown(x, y)
                if (model.state == 6 && sessions.isEmpty()) postDelayed(longPress, LONG_PRESS_MS)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> removeCallbacks(longPress)
        }
        return true
    }

    private fun handleDown(x: Int, y: Int) {
        when (model.state) {
            1 -> {
                val field = Rect(layout().x(4), layout().y(4), layout().x(4) + layout().x(5), layout().y(4) + maxOf(layout().y(5), 16))
                field.inset(-4, -4)
                if (field.contains(x, y)) {
                    listener?.onEditName()
                } else if (rect(6).contains(x, y) && name.isNotBlank()) {
                    listener?.onNameConfirmed(name.trim())
                }
            }
            3 -> {
                val shutterX = layout().x(1)
                val host = rect(9, shutterX, model.shutter)
                val guest = rect(10, shutterX, model.shutter)
                if (host.contains(x, y)) listener?.onRole(true) else if (guest.contains(x, y)) listener?.onRole(false)
            }
            6 -> {
                val row = rowAt(x, y)
                if (row >= 0) {
                    selected = row
                    listener?.onSession(sessions[row])
                }
            }
        }
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(longPress)
        super.onDetachedFromWindow()
    }

    companion object {
        const val WIDTH = 800
        const val HEIGHT = 600
        const val NAME_COLOR = Color.RED
        const val SESSION_FONT = 15f
        const val LONG_PRESS_MS = 700L
        const val MAX_NAME = 20
    }
}

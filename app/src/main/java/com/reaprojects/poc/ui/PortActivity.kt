package com.reaprojects.poc.ui

import com.reaprojects.poc.data.PortSettings
import android.os.Bundle
import com.reaprojects.poc.data.GameLanguage
import android.app.Activity
import android.hardware.input.InputManager
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.PointerIcon
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView

/**
 * Base of every screen: mouse, keyboard and pad support on top of touch.
 *
 *  - Touch (the default "Modo táctil") works as it always did.
 *  - "Modo PC" shows a cursor that follows the finger and the mouse, like the
 *    original; a real mouse already clicks through Android's own events.
 *  - The keyboard moves the cursor and clicks at it in either mode
 *    ([PcInputPresenter] has the key map); Esc is back.
 */
open class PortActivity : Activity() {

    private var cursor: ImageView? = null
    private var hand: CursorOverlay.Hand? = null
    private var cursorX = 0f
    private var cursorY = 0f
    private var synthesizing = false
    private var pressDownTime = 0L
    private var actionKey: String? = null

    /**
     * The original's cursor shows an action bubble beside the hand over
     * something clickable (`cursor_?_summon`, `act`, `set`...). A screen
     * returns the key for the point (x, y), or null for the plain hand.
     */
    protected open fun cursorAction(x: Float, y: Float): String? = null

    private fun refreshAction() {
        val key = cursorAction(cursorX, cursorY)
        if (key == actionKey) return
        actionKey = key
        val art = key?.let { CursorOverlay.loadAction(this, it) }
        cursor?.let { image ->
            image.setImageBitmap(art ?: hand?.open ?: CursorOverlay.arrow())
            val size = if (art != null) {
                (CursorOverlay.SIZE * CursorOverlay.ACTION_ART / CursorOverlay.ART).toInt()
            } else {
                CursorOverlay.SIZE
            }
            image.layoutParams = android.widget.FrameLayout.LayoutParams(size, size)
        }
    }

    /** Plugging or unplugging a mouse re-applies the Modo PC pointer state. */
    private val deviceListener = object : InputManager.InputDeviceListener {
        override fun onInputDeviceAdded(deviceId: Int) = applyPointerMode()
        override fun onInputDeviceRemoved(deviceId: Int) = applyPointerMode()
        override fun onInputDeviceChanged(deviceId: Int) = applyPointerMode()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Every screen reads its art and text in the language chosen on the game select.
        GameLanguage.current = GameLanguage.of(
            getSharedPreferences(GameOptions.PREFS_NAME, MODE_PRIVATE).getString("language", null),
        )
        loadPortSettings(this)
        super.onCreate(savedInstanceState)
        window.attributes = window.attributes.apply { preferredRefreshRate = PortSettings.frameRate.toFloat() }
    }

    /** The game select fills the screen; game screens follow the aspect setting. */
    protected open val followsAspect: Boolean = true

    override fun setContentView(view: View) {
        if (!followsAspect || !PortSettings.originalAspect) return super.setContentView(view)
        val bars = object : android.widget.FrameLayout(this) {
            override fun onMeasure(widthSpec: Int, heightSpec: Int) {
                val width = MeasureSpec.getSize(widthSpec)
                val height = MeasureSpec.getSize(heightSpec)
                setMeasuredDimension(width, height)
                getChildAt(0)?.measure(
                    MeasureSpec.makeMeasureSpec(minOf(width, height * 4 / 3), MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(minOf(height, width * 3 / 4), MeasureSpec.EXACTLY),
                )
            }
        }
        bars.setBackgroundColor(android.graphics.Color.BLACK)
        bars.addView(view, android.widget.FrameLayout.LayoutParams(-1, -1, android.view.Gravity.CENTER))
        super.setContentView(bars)
    }

    override fun onResume() {
        super.onResume()
        val decor = window.decorView as? ViewGroup ?: return
        if (cursor == null || cursor?.parent !== decor) {
            hand = CursorOverlay.loadHand(this)
            cursor = CursorOverlay.create(this, hand).also { decor.addView(it) }
            decor.post {
                cursorX = decor.width / 2f
                cursorY = decor.height / 2f
                if (CursorOverlay.isPcViewEnabled(this)) showCursorAt(cursorX, cursorY)
            }
        }
        (getSystemService(INPUT_SERVICE) as? InputManager)?.registerInputDeviceListener(deviceListener, null)
        applyPointerMode()
    }

    override fun onPause() {
        (getSystemService(INPUT_SERVICE) as? InputManager)?.unregisterInputDeviceListener(deviceListener)
        super.onPause()
    }

    /** True when a real mouse (or trackpad) is attached. */
    private fun hasMouse(): Boolean = InputDevice.getDeviceIds().any { id ->
        InputDevice.getDevice(id)?.supportsSource(InputDevice.SOURCE_MOUSE) == true
    }

    /**
     * Modo PC: the system pointer is hidden (our hand replaces it) and, when a
     * mouse is attached, the hand is shown right away so it can be followed.
     */
    private fun applyPointerMode() {
        val decor = window.decorView
        val pc = CursorOverlay.isPcViewEnabled(this)
        if (!pc) cursor?.visibility = View.GONE
        decor.pointerIcon = if (pc) PointerIcon.getSystemIcon(this, PointerIcon.TYPE_NULL) else null
        if (pc && hasMouse()) showCursorAt(cursorX, cursorY)
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (!synthesizing) {
            if (CursorOverlay.isPcViewEnabled(this)) {
                showCursorAt(ev.x, ev.y)
                showPressed(ev.actionMasked == MotionEvent.ACTION_DOWN || ev.actionMasked == MotionEvent.ACTION_MOVE)
            } else {
                hideCursor()
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    override fun dispatchGenericMotionEvent(ev: MotionEvent): Boolean {
        val mouse = ev.isFromSource(InputDevice.SOURCE_MOUSE)
        val hover = ev.actionMasked == MotionEvent.ACTION_HOVER_MOVE ||
            ev.actionMasked == MotionEvent.ACTION_HOVER_ENTER
        if (mouse && hover && CursorOverlay.isPcViewEnabled(this)) {
            showCursorAt(ev.x, ev.y)
            showPressed(false)
        }
        return super.dispatchGenericMotionEvent(ev)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (currentFocus is EditText) return super.dispatchKeyEvent(event)
        val action = PcInputPresenter.actionFor(event.keyCode) ?: return super.dispatchKeyEvent(event)
        when (action) {
            is PcInputPresenter.KeyAction.Move -> {
                if (event.action == KeyEvent.ACTION_DOWN) {
                    val step = PcInputPresenter.step(event.repeatCount)
                    val decor = window.decorView
                    showCursorAt(
                        PcInputPresenter.moved(cursorX, action.dx * step, decor.width.toFloat()),
                        PcInputPresenter.moved(cursorY, action.dy * step, decor.height.toFloat()),
                    )
                }
                return true
            }
            PcInputPresenter.KeyAction.Click -> {
                if (event.repeatCount == 0) click(event.action)
                return true
            }
            PcInputPresenter.KeyAction.Back -> {
                // Esc and friends are the system back key for the screen.
                return super.dispatchKeyEvent(KeyEvent(event.action, KeyEvent.KEYCODE_BACK))
            }
        }
    }

    private fun showCursorAt(x: Float, y: Float) {
        cursorX = x
        cursorY = y
        cursor?.let {
            val (left, top) = CursorOverlay.originFor(x, y)
            it.translationX = left
            it.translationY = top
            it.visibility = View.VISIBLE
        }
        refreshAction()
    }

    /** The hand closes while a button or finger is down. */
    private fun showPressed(down: Boolean) {
        val h = hand ?: return
        // The closed hand replaces the action icon while pressed; the icon
        // comes back (if still over something) when the button is released.
        actionKey = null
        cursor?.setImageBitmap(if (down) h.press else h.open)
        cursor?.layoutParams = android.widget.FrameLayout.LayoutParams(CursorOverlay.SIZE, CursorOverlay.SIZE)
        if (!down) refreshAction()
    }

    private fun hideCursor() {
        cursor?.visibility = View.GONE
    }

    /** A touch down/up at the cursor, delivered like a finger. */
    private fun click(keyAction: Int) {
        val phase = when (keyAction) {
            KeyEvent.ACTION_DOWN -> MotionEvent.ACTION_DOWN
            KeyEvent.ACTION_UP -> MotionEvent.ACTION_UP
            else -> return
        }
        val now = SystemClock.uptimeMillis()
        if (phase == MotionEvent.ACTION_DOWN) pressDownTime = now
        val ev = MotionEvent.obtain(pressDownTime, now, phase, cursorX, cursorY, 0)
        ev.source = InputDevice.SOURCE_TOUCHSCREEN
        showPressed(phase == MotionEvent.ACTION_DOWN)
        synthesizing = true
        try {
            window.decorView.dispatchTouchEvent(ev)
        } finally {
            synthesizing = false
            ev.recycle()
        }
    }
}

/** Reads the stored play settings into [PortSettings]. */
fun loadPortSettings(context: android.content.Context) {
    val prefs = context.getSharedPreferences(GameOptions.PREFS_NAME, android.content.Context.MODE_PRIVATE)
    PortSettings.originalAspect = prefs.getBoolean("original_aspect", false)
    PortSettings.frameRate = prefs.getInt("frame_rate", 0)
    PortSettings.speed = prefs.getInt("speed", 1).coerceIn(1, 2)
    PortSettings.quickPlay = prefs.getBoolean("quick_play", false)
}

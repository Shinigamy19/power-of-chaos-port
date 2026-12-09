package com.reaprojects.poc.ui

import com.reaprojects.poc.data.GameText.tr
import android.view.KeyEvent

/**
 * Keyboard / pad mapping for the port (the original is a mouse game, so a
 * tablet with a keyboard, a mouse or a pad must be able to drive the same
 * screens). Pure: the activity feeds it key codes and applies the result.
 *
 *  - arrows / WASD / pad D-pad: move the cursor (speeds up while held)
 *  - Enter / Space / keypad Enter / pad A / D-pad centre: click at the cursor
 *  - Esc / Backspace / pad B: back (the same as the system back key)
 */
object PcInputPresenter {

    sealed interface KeyAction {
        data class Move(val dx: Int, val dy: Int) : KeyAction
        data object Click : KeyAction
        data object Back : KeyAction
    }

    /** What a key does, or null when the port does not use it. */
    fun actionFor(keyCode: Int): KeyAction? = when (keyCode) {
        KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_W -> KeyAction.Move(0, -1)
        KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_S -> KeyAction.Move(0, 1)
        KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_A -> KeyAction.Move(-1, 0)
        KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_D -> KeyAction.Move(1, 0)
        KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_SPACE,
        KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_BUTTON_A -> KeyAction.Click
        KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_DEL, KeyEvent.KEYCODE_BUTTON_B -> KeyAction.Back
        else -> null
    }

    /** Cursor step in px: a tap nudges, holding the key accelerates. */
    fun step(repeat: Int): Float = (STEP_MIN + repeat * STEP_GROWTH).coerceAtMost(STEP_MAX)

    /** Moves [value] by [delta] keeping the cursor on the screen. */
    fun moved(value: Float, delta: Float, max: Float): Float =
        (value + delta).coerceIn(0f, max.coerceAtLeast(0f))

    const val STEP_MIN = 10f
    const val STEP_GROWTH = 2f
    const val STEP_MAX = 48f

    /** The one-line hint the options screen prints. */
    val HINT: String get() = tr("Flechas o WASD: mover · Enter: clic · Esc: volver")
}

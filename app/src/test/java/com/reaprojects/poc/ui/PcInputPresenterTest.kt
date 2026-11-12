package com.reaprojects.poc.ui

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Keyboard / pad map of the port: move, click, back. */
class PcInputPresenterTest {

    @Test
    fun `arrows and WASD move the cursor one way each`() {
        assertEquals(PcInputPresenter.KeyAction.Move(0, -1), PcInputPresenter.actionFor(KeyEvent.KEYCODE_DPAD_UP))
        assertEquals(PcInputPresenter.KeyAction.Move(0, -1), PcInputPresenter.actionFor(KeyEvent.KEYCODE_W))
        assertEquals(PcInputPresenter.KeyAction.Move(0, 1), PcInputPresenter.actionFor(KeyEvent.KEYCODE_DPAD_DOWN))
        assertEquals(PcInputPresenter.KeyAction.Move(0, 1), PcInputPresenter.actionFor(KeyEvent.KEYCODE_S))
        assertEquals(PcInputPresenter.KeyAction.Move(-1, 0), PcInputPresenter.actionFor(KeyEvent.KEYCODE_DPAD_LEFT))
        assertEquals(PcInputPresenter.KeyAction.Move(-1, 0), PcInputPresenter.actionFor(KeyEvent.KEYCODE_A))
        assertEquals(PcInputPresenter.KeyAction.Move(1, 0), PcInputPresenter.actionFor(KeyEvent.KEYCODE_DPAD_RIGHT))
        assertEquals(PcInputPresenter.KeyAction.Move(1, 0), PcInputPresenter.actionFor(KeyEvent.KEYCODE_D))
    }

    @Test
    fun `enter space and the pad confirm button click`() {
        for (key in listOf(
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_SPACE,
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_BUTTON_A,
        )) {
            assertEquals("key $key", PcInputPresenter.KeyAction.Click, PcInputPresenter.actionFor(key))
        }
    }

    @Test
    fun `escape backspace and the pad cancel button go back`() {
        for (key in listOf(KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_DEL, KeyEvent.KEYCODE_BUTTON_B)) {
            assertEquals("key $key", PcInputPresenter.KeyAction.Back, PcInputPresenter.actionFor(key))
        }
    }

    @Test
    fun `other keys are left to the system`() {
        assertNull(PcInputPresenter.actionFor(KeyEvent.KEYCODE_VOLUME_UP))
        assertNull(PcInputPresenter.actionFor(KeyEvent.KEYCODE_BACK))
        assertNull(PcInputPresenter.actionFor(KeyEvent.KEYCODE_Q))
    }

    @Test
    fun `holding a key speeds the cursor up to a cap`() {
        assertEquals(PcInputPresenter.STEP_MIN, PcInputPresenter.step(0), 0.001f)
        assert(PcInputPresenter.step(5) > PcInputPresenter.step(0))
        assertEquals(PcInputPresenter.STEP_MAX, PcInputPresenter.step(500), 0.001f)
    }

    @Test
    fun `the cursor never leaves the screen`() {
        assertEquals(0f, PcInputPresenter.moved(3f, -40f, 800f), 0.001f)
        assertEquals(800f, PcInputPresenter.moved(790f, 40f, 800f), 0.001f)
        assertEquals(110f, PcInputPresenter.moved(100f, 10f, 800f), 0.001f)
    }

    @Test
    fun `the hand clicks with the tip of its index finger`() {
        val (left, top) = CursorOverlay.originFor(100f, 200f)
        assertEquals(100f - 7f * CursorOverlay.SIZE / 64f, left, 0.001f)
        assertEquals(200f - 14f * CursorOverlay.SIZE / 64f, top, 0.001f)
    }
}

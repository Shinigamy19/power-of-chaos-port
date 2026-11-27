package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ApproxFxPresenterTest {
    @Test
    fun `dice presenter ticks and expires with the model`() {
        var now = 0L
        val p = DiceFxPresenter { now }
        assertNull(p.frame())
        p.onRoll(1, 4)
        now = 16L
        val frame = p.frame()
        assertNotNull(frame)
        assertTrue(frame!!.ops.any { it.sprite == DiceFx.Sprite.SPIN_A })
        assertEquals(17L, p.dueInMs())
        now = (DiceFx.TICKS * DiceFx.TICK_MS).toLong() + 1L
        assertNull(p.frame())
        assertNull(p.dueInMs())
    }

    @Test
    fun `dice presenter settles on the rolled face`() {
        var now = 0L
        val p = DiceFxPresenter { now }
        p.onRoll(1, 6)
        now = ((DiceFx.TICKS - 4) * DiceFx.TICK_MS).toLong()
        val ops = p.frame()!!.ops
        assertTrue(ops.any { it.sprite == DiceFx.Sprite.DECIDE && it.frame == 6 })
    }

    @Test
    fun `vija presenter emits five layers per zone and expires`() {
        var now = 0L
        val p = VijaFxPresenter { now }
        assertNull(p.frame())
        p.onWin(listOf(0, 1, 2, 3, 4, 9)) // zone 9 filtered out
        now = 100L
        assertEquals(25, p.frame()!!.ops.size)
        assertNotNull(p.dueInMs())
        now = (VijaFx.TICKS * VijaFx.TICK_MS).toLong() + 1L
        assertNull(p.frame())
        assertNull(p.dueInMs())
    }

    @Test
    fun `cancel stops both presenters`() {
        val dice = DiceFxPresenter { 0L }
        val vija = VijaFxPresenter { 0L }
        dice.onRoll(1, 3)
        vija.onWin(listOf(0))
        dice.cancel()
        vija.cancel()
        assertNull(dice.frame())
        assertNull(vija.frame())
    }
}

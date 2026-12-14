package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Structural parity with the web approximation models (decoded vs inferred). */
class ApproxFxTest {
    @Test
    fun `dice counter runs 128 ticks from -256 to 0x300`() {
        assertEquals(-256, DiceFx.counter(0))
        assertEquals(-248, DiceFx.counter(1))
        assertEquals(760, DiceFx.counter(127))
        assertEquals(null, DiceFx.counter(128))
        assertEquals(128, DiceFx.TICKS)
    }

    @Test
    fun `dice spins then settles on the rolled face`() {
        assertTrue(DiceFx.frame(10, 1, 4).any { it.sprite == "random" })
        assertTrue(DiceFx.frame(10, 1, 4).none { it.sprite == "decide" })
        assertTrue(DiceFx.frame(72, 1, 4).any { it.sprite == "spin2453" })
        val end = DiceFx.frame(DiceFx.TICKS - 4, 1, 4)
        assertTrue(end.any { it.sprite == "decide" && it.frame == 4 })
        assertTrue(end.none { it.sprite == "spin2453" })
    }

    @Test
    fun `every face settles on its own decoded sprite`() {
        for (face in 1..6) {
            val ops = DiceFx.frame(DiceFx.TICKS - 1, 1, face)
            assertEquals("effect/dice_decide$face.png", DiceFx.sheet(ops.first { it.sprite == "decide" }).asset)
        }
    }

    @Test
    fun `dice ops map to the real dice sheets`() {
        val spin = DiceFx.frame(72, 1, 4).first { it.sprite == "spin2453" }
        assertEquals("effect/dice_ani_2453.png", DiceFx.sheet(spin).asset)
        assertEquals(32, DiceFx.sheet(spin).sheetW)
        val face = DiceFx.frame(DiceFx.TICKS - 1, 1, 3).first { it.sprite == "decide" }
        assertEquals("effect/dice_decide3.png", DiceFx.sheet(face).asset)
    }

    @Test
    fun `vija places zones 72 pixels apart with five real layers`() {
        val a = VijaFx.frame(10, listOf(0)).first().x
        val b = VijaFx.frame(10, listOf(1)).first().x
        assertEquals(-0x48, b - a)
        assertEquals(5, VijaFx.LAYERS.size)
        assertEquals(5 * 5, VijaFx.frame(10, listOf(0, 1, 2, 3, 4)).size)
    }

    @Test
    fun `both models return nothing outside their timelines`() {
        assertEquals(emptyList<DiceFx.Op>(), DiceFx.frame(-1, 1, 1))
        assertEquals(emptyList<DiceFx.Op>(), DiceFx.frame(DiceFx.TICKS, 1, 1))
        assertEquals(emptyList<VijaFx.Op>(), VijaFx.frame(-1, listOf(0)))
        assertEquals(emptyList<VijaFx.Op>(), VijaFx.frame(VijaFx.TICKS, listOf(0)))
        assertEquals(emptyList<VijaFx.Op>(), VijaFx.frame(0, emptyList()))
    }
}

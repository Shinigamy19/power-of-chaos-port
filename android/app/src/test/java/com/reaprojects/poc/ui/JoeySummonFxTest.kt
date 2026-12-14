package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class JoeySummonFxTest {
    @Test
    fun `the counter climbs 4 per tick and jumps once the voice is over`() {
        assertEquals(4, JoeySummonFx.counter(0, 40))
        assertEquals(96, JoeySummonFx.counter(23, 40))
        // It leaves once past 352 (tick 88) and the voice (tick 23 + length) are both over.
        assertEquals(352, JoeySummonFx.counter(87, 40))
        assertEquals(65536, JoeySummonFx.counter(88, 40))
        assertTrue(JoeySummonFx.mainTicks(40) > 88)
    }

    @Test
    fun `a long voice keeps the scene up until it ends`() {
        assertEquals(4 + 4 * 122, JoeySummonFx.counter(122, 100))
        assertEquals(65536, JoeySummonFx.counter(123, 100))
    }

    @Test
    fun `entry opens the background from the centre and exit closes it in nine steps`() {
        assertEquals(16, JoeySummonFx.progress(1, false))
        assertEquals(256, JoeySummonFx.progress(20, false))
        assertEquals(256, JoeySummonFx.progress(0, true, 0))
        assertEquals(240, JoeySummonFx.progress(0, true, 1))
        assertEquals(16, JoeySummonFx.progress(0, true, 8))
        assertEquals(1f, JoeySummonFx.rowLevel(300, 256), 0f)
        assertEquals(0f, JoeySummonFx.rowLevel(0, 16), 0f)
    }

    @Test
    fun `the mouth cycles 5 6 5 and stops after the voice`() {
        assertNull(JoeySummonFx.mouth(0))
        assertEquals(5, JoeySummonFx.mouth(8))
        assertEquals(6, JoeySummonFx.mouth(16))
        assertEquals(5, JoeySummonFx.mouth(24))
        assertNull(JoeySummonFx.mouth(65536))
    }

    @Test
    fun `the lettering reveals left to right`() {
        assertEquals(1f, JoeySummonFx.columnAlpha(0, 400, 256), 0f)
        assertEquals(0f, JoeySummonFx.columnAlpha(399, 400, 0), 0f)
        assertEquals(1f, JoeySummonFx.maskAlpha(32) + 0f, 0.01f)
        assertEquals(0f, JoeySummonFx.maskAlpha(96), 0f)
    }
}

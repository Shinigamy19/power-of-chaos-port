package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PrizeFxTest {
    @Test
    fun `the counter climbs 8 per tick and stops at 0x500`() {
        assertEquals(8, PrizeFx.counter(33))
        assertEquals(PrizeFx.END, PrizeFx.counter(10_000))
    }

    @Test
    fun `the back flips between 0x180 and 0x200 and shows the face past half`() {
        assertNull(PrizeFx.flip(0x180))
        val (w0, face0) = PrizeFx.flip(0x181)!!
        assertEquals(false, face0)
        assertTrue(w0 > 190f)
        assertEquals(true, PrizeFx.flip(0x200)!!.second)
        assertNull(PrizeFx.flip(0x201))
    }

    @Test
    fun `the new label fades at its ends and grows after 0x480`() {
        assertEquals(255, PrizeFx.newAlpha(0x400))
        assertEquals(0, PrizeFx.newAlpha(0x300))  // low byte 0: cos(270 deg)
        assertEquals(255, PrizeFx.newAlpha(0x380))  // low byte 0x80: cos(0)
        assertEquals(1f, PrizeFx.newScale(0x480), 0.001f)
        assertTrue(PrizeFx.newScale(0x4f0) > 2.5f)
    }

    @Test
    fun `sparks grow then fade and the scatter table is srand zero`() {
        assertEquals(0, PrizeFx.sparkSize(0))
        assertEquals(255, PrizeFx.sparkSize(0x80))
        assertNotNull(PrizeFx.scatter)
        assertEquals(256, PrizeFx.scatter.size)
        assertEquals(38, PrizeFx.scatter[0]) // MSVC rand() after srand(0): 38 (0x26)
    }
}

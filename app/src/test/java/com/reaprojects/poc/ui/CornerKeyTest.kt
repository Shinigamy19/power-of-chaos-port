package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CornerKeyTest {

    private val opaque = 0xFF000000.toInt()

    private fun art(corner: Int, fill: Int = 0x8F5251) =
        IntArray(100) { if (it == 0 || it < 10) opaque or corner else opaque or fill }

    @Test
    fun `a saturated corner on the border is the matte`() {
        assertEquals(0xB541FF, ChromeArt.cornerKey(art(0xB541FF), 10, 10))
        assertEquals(0x00FF00, ChromeArt.cornerKey(art(0x00FF00), 10, 10))
    }

    @Test
    fun `painted corners stay opaque`() {
        assertNull(ChromeArt.cornerKey(art(0x8F5251), 10, 10))
        assertNull(ChromeArt.cornerKey(art(0xD7E4EC), 10, 10))
    }
}

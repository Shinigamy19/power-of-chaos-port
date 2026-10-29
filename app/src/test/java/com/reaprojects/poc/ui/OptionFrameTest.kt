package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * S11.1/T82: the OPTIONS screen geometry, decoded from the shipped
 * `title/option.txt` script (absolute coordinates, 3 digits per axis).
 */
class OptionFrameTest {

    @Test
    fun `the plates sit at the decoded coordinates`() {
        assertEquals(FrameRect(149f, 281f, 653f, 600f), OptionFrame.base)
        assertEquals(FrameRect(219f, 483f, 384f, 508f), OptionFrame.window)
        assertEquals(FrameRect(415f, 483f, 580f, 508f), OptionFrame.full)
        assertEquals(FrameRect(394f, 514f, 607f, 538f), OptionFrame.bit)
        assertEquals(FrameRect(328f, 546f, 475f, 580f), OptionFrame.back)
    }

    @Test
    fun `every plate fits inside the decoded base panel`() {
        val base = OptionFrame.base
        for (plate in listOf(OptionFrame.window, OptionFrame.full, OptionFrame.bit, OptionFrame.back)) {
            assertTrue("plate inside base: $plate", plate.left >= base.left && plate.right <= base.right)
            assertTrue("plate inside base: $plate", plate.top >= base.top && plate.bottom <= base.bottom)
        }
    }

    @Test
    fun `the plates use their native art sizes`() {
        assertEquals(165f, OptionFrame.window.width, 0.001f)
        assertEquals(25f, OptionFrame.window.height, 0.001f)
        assertEquals(165f, OptionFrame.full.width, 0.001f)
        assertEquals(213f, OptionFrame.bit.width, 0.001f)
        assertEquals(147f, OptionFrame.back.width, 0.001f)
        assertEquals(34f, OptionFrame.back.height, 0.001f)
    }

    @Test
    fun `the knob follows the volume across the decoded track`() {
        val left = OptionFrame.knob(0f)
        val right = OptionFrame.knob(1f)
        val mid = OptionFrame.knob(0.5f)
        assertEquals(OptionFrame.sliderLeft, (left.left + left.right) / 2f, 0.01f)
        assertEquals(OptionFrame.sliderRight, (right.left + right.right) / 2f, 0.01f)
        assertEquals(
            (OptionFrame.sliderLeft + OptionFrame.sliderRight) / 2f,
            (mid.left + mid.right) / 2f,
            0.01f,
        )
        assertEquals(57f, mid.width, 0.001f)
        assertEquals(42f, mid.height, 0.001f)
    }

    @Test
    fun `a tap maps to a clamped volume`() {
        assertEquals(0f, OptionFrame.volumeAt(0f), 0.001f)
        assertEquals(1f, OptionFrame.volumeAt(800f), 0.001f)
        assertEquals(0.5f, OptionFrame.volumeAt((222f + 557f) / 2f), 0.001f)
    }
}

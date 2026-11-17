package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * S11.1/T82: the OPTIONS screen geometry PER PACK, decoded from each pack's
 * shipped `title/option.txt` script (absolute coordinates, 3 digits per axis).
 * Yugi, Kaiba and Joey do not share a layout - Joey ships its own panel and
 * stacked plates, and Kaiba's plates sit 11px right of Yugi's.
 */
class OptionFrameTest {

    private val all = listOf(
        "yugi" to OptionFrame.yugi,
        "kaiba" to OptionFrame.kaiba,
        "joey" to OptionFrame.joey,
    )

    @Test
    fun `the plates sit at the decoded coordinates`() {
        // Yugi: chrome/y/title/option.txt
        assertEquals(FrameRect(149f, 281f, 653f, 600f), OptionFrame.yugi.base)
        assertEquals(FrameRect(219f, 483f, 384f, 508f), OptionFrame.yugi.touchPlate)
        assertEquals(FrameRect(415f, 483f, 580f, 508f), OptionFrame.yugi.pcPlate)
        assertEquals(FrameRect(328f, 546f, 475f, 580f), OptionFrame.yugi.back)
        // Kaiba: chrome/k/title/option.txt - same panel, plates 11px right / 3px up
        assertEquals(FrameRect(149f, 281f, 653f, 600f), OptionFrame.kaiba.base)
        assertEquals(FrameRect(230f, 480f, 395f, 505f), OptionFrame.kaiba.touchPlate)
        assertEquals(FrameRect(440f, 480f, 605f, 505f), OptionFrame.kaiba.pcPlate)
        assertEquals(FrameRect(328f, 538f, 475f, 572f), OptionFrame.kaiba.back)
        // Joey: chrome/j/title/option.txt - its own panel, stacked plates,
        // no BACK entry and the FULL card-set plate carries the Full Deck row.
        assertEquals(FrameRect(40f, 300f, 760f, 580f), OptionFrame.joey.base)
        assertEquals(FrameRect(100f, 480f, 350f, 510f), OptionFrame.joey.touchPlate)
        assertEquals(FrameRect(160f, 513f, 303f, 536f), OptionFrame.joey.pcPlate)
        assertNull(OptionFrame.joey.back)
        assertEquals(FrameRect(432f, 381f, 594f, 453f), OptionFrame.joey.fullDeck)
        assertNull(OptionFrame.yugi.fullDeck)
        assertNull(OptionFrame.kaiba.fullDeck)
    }

    @Test
    fun `every plate fits inside its decoded base panel`() {
        for ((pack, geo) in all) {
            val base = geo.base
            val plates = listOfNotNull(geo.touchPlate, geo.pcPlate, geo.hintRect, geo.back, geo.fullDeck)
            for (plate in plates) {
                assertTrue(
                    "$pack plate inside base: $plate",
                    plate.left >= base.left && plate.right <= base.right &&
                        plate.top >= base.top && plate.bottom <= base.bottom,
                )
            }
        }
    }

    @Test
    fun `the plates use their native art sizes`() {
        // Yugi/Kaiba: op_?_window / op_?_full are 165x25, op_?_back 147x34.
        assertEquals(165f, OptionFrame.yugi.touchPlate.width, 0.001f)
        assertEquals(25f, OptionFrame.yugi.touchPlate.height, 0.001f)
        assertEquals(165f, OptionFrame.kaiba.pcPlate.width, 0.001f)
        assertEquals(147f, OptionFrame.yugi.back!!.width, 0.001f)
        assertEquals(34f, OptionFrame.yugi.back!!.height, 0.001f)
        // Joey: op_?_win_win 250x30, op_?_win_full 143x23, joey_menu_op_?
        // 720x280, op_?_cardset0 162x72 (measured from the shipped BMPs).
        assertEquals(250f, OptionFrame.joey.touchPlate.width, 0.001f)
        assertEquals(30f, OptionFrame.joey.touchPlate.height, 0.001f)
        assertEquals(143f, OptionFrame.joey.pcPlate.width, 0.001f)
        assertEquals(23f, OptionFrame.joey.pcPlate.height, 0.001f)
        assertEquals(720f, OptionFrame.joey.base.width, 0.001f)
        assertEquals(280f, OptionFrame.joey.base.height, 0.001f)
        assertEquals(162f, OptionFrame.joey.fullDeck!!.width, 0.001f)
        assertEquals(72f, OptionFrame.joey.fullDeck!!.height, 0.001f)
    }

    @Test
    fun `the knob follows the volume across each pack's decoded track`() {
        for ((pack, geo) in all) {
            val left = geo.knob(0f)
            val right = geo.knob(1f)
            val mid = geo.knob(0.5f)
            assertEquals("$pack left", geo.sliderLeft, (left.left + left.right) / 2f, 0.01f)
            assertEquals("$pack right", geo.sliderRight, (right.left + right.right) / 2f, 0.01f)
            assertEquals(
                "$pack mid",
                (geo.sliderLeft + geo.sliderRight) / 2f,
                (mid.left + mid.right) / 2f,
                0.01f,
            )
            assertEquals("$pack thumb width", geo.knobW, mid.width, 0.001f)
            assertEquals("$pack thumb height", geo.knobH, mid.height, 0.001f)
        }
        // The thumb is the third cell of each pack's op_sound sheet: Yugi's is
        // 57 wide (42 + 15), Joey's 67 (42 + 25), both 42 in from the left.
        assertEquals(15f, OptionFrame.yugi.knobW, 0.001f)
        assertEquals(21f, OptionFrame.yugi.knobH, 0.001f)
        assertEquals(25f, OptionFrame.joey.knobW, 0.001f)
        assertEquals(23f, OptionFrame.joey.knobH, 0.001f)
    }

    @Test
    fun `a tap maps to a clamped volume`() {
        for ((pack, geo) in all) {
            assertEquals("$pack", 0f, geo.volumeAt(0f), 0.001f)
            assertEquals("$pack", 1f, geo.volumeAt(800f), 0.001f)
            assertEquals("$pack", 0.5f, geo.volumeAt((geo.sliderLeft + geo.sliderRight) / 2f), 0.001f)
        }
    }

    @Test
    fun `a touch on the track maps its local x without re-scaling by the container`() {
        // Android delivers the touch in the view's local FRAME coordinates (the
        // frame container's scale is inverted during dispatch), so track-left +
        // local-x is already the frame position: a touch at the track's right
        // end must be FULL volume. The old toFrameX divided by the container
        // scale a second time, so dragging the whole track only reached ~19%.
        for ((pack, geo) in all) {
            val trackWidth = geo.sliderRight - geo.sliderLeft
            assertEquals("$pack left end", 0f, geo.volumeForTouch(geo.sliderLeft, 0f), 0.001f)
            assertEquals("$pack right end", 1f, geo.volumeForTouch(geo.sliderLeft, trackWidth), 0.001f)
            assertEquals("$pack middle", 0.5f, geo.volumeForTouch(geo.sliderLeft, trackWidth / 2f), 0.001f)
        }
    }

    @Test
    fun `the green matte is recognised raw and RGB565-quantised, art colours are not`() {
        // joey's op_sound thumb and op_limited checkmark sit on a (6,255,11)
        // green matte; ChromeArt decodes with RGB_565, which quantises it to
        // ~(0,255,8). Both must be detected so the art is keyed instead of
        // drawn as a green box.
        assertTrue(OptionFrame.isGreenMatte(0x06FF0B))
        assertTrue(OptionFrame.isGreenMatte(0x00FF08))
        // yugi's thumb is an opaque yellow square with a dark border - never keyed.
        assertFalse(OptionFrame.isGreenMatte(0xFFD800))
        assertFalse(OptionFrame.isGreenMatte(0x4A180C))
        // joey's ring red is art, not matte.
        assertFalse(OptionFrame.isGreenMatte(0xC03E3E))
    }

    @Test
    fun `the stream volume index rounds the slider onto the stream range`() {
        assertEquals(0, OptionFrame.streamIndexFor(0f, 15))
        assertEquals(15, OptionFrame.streamIndexFor(1f, 15))
        assertEquals(8, OptionFrame.streamIndexFor(0.5f, 15))
        assertEquals(9, OptionFrame.streamIndexFor(0.577745f, 15))
        assertEquals(0, OptionFrame.streamIndexFor(-1f, 15))
        assertEquals(15, OptionFrame.streamIndexFor(2f, 15))
    }

    @Test
    fun `joey carries the limited row on its baked stamp`() {
        val row = OptionFrame.joey.limitedRow
        val mark = OptionFrame.joey.limitedMark
        // Measured off joey_menu_op_s: the red border of the "cartas
        // prohibidas" stamp spans frame (488,468)-(674,554); option.txt draws
        // op_limited.bmp at 557514 (40x40) over the stamp's empty checkbox.
        assertEquals(FrameRect(488f, 468f, 674f, 554f), row)
        assertEquals(FrameRect(557f, 514f, 597f, 554f), mark)
        assertNotNull(row)
        assertNotNull(mark)
        assertTrue(mark!!.left >= row!!.left && mark.right <= row.right)
        assertTrue(mark.top >= row.top && mark.bottom <= row.bottom)
        // Only Joey's script ships the stamp.
        assertNull(OptionFrame.yugi.limitedRow)
        assertNull(OptionFrame.yugi.limitedMark)
        assertNull(OptionFrame.kaiba.limitedRow)
        assertNull(OptionFrame.kaiba.limitedMark)
    }

    @Test
    fun `the wiped region covers the baked labels and nothing else`() {
        for (pack in listOf("yugi", "kaiba")) {
            val geo = if (pack == "yugi") OptionFrame.yugi else OptionFrame.kaiba
            val base = geo.base
            for (region in geo.clearRegions) {
                for (plate in listOf(geo.touchPlate, geo.pcPlate, geo.hintRect)) {
                    assertTrue(
                        "$pack $plate inside the wiped area",
                        plate.top - base.top >= region.top && plate.bottom - base.top <= region.bottom + 1f,
                    )
                }
                assertTrue("$pack knob stays out", geo.knob(1f).bottom - base.top < region.top)
                assertTrue(
                    "$pack band respects CLEAR_EDGE",
                    region.left > OptionFrame.CLEAR_EDGE && region.right < base.width - OptionFrame.CLEAR_EDGE,
                )
            }
        }
        // Yugi's BACK plate sits below the band (as measured). Kaiba's back is
        // 8px higher and its top edge reaches 5px into the band - harmless, the
        // back art is drawn over the wiped panel - so the exclusion is asserted
        // for the pack where it was measured.
        val y = OptionFrame.yugi
        assertTrue(y.back!!.top - y.base.top >= y.clearRegions.first().bottom)
        // Joey bakes its values as free-standing text (VENTANA, PANTALLA
        // COMPLETA, the bit row and both JUEGO DE CARTAS cards), so it erases
        // two rows in the PANEL's own coordinates instead of a band: below the
        // blue PANTALLA banner and above "cartas prohibidas".
        val j = OptionFrame.joey
        assertTrue(j.clearRegions.isEmpty())
        assertEquals(
            listOf(FrameRect(15f, 177f, 350f, 278f), FrameRect(392f, 81f, 697f, 153f)),
            j.eraseRegions,
        )
        for (region in j.eraseRegions) {
            assertTrue("erase inside the panel: $region",
                region.left >= 0f && region.top >= 0f &&
                    region.right <= 720f && region.bottom <= 280f)
        }
        assertTrue(OptionFrame.yugi.eraseRegions.isEmpty())
        assertTrue(OptionFrame.kaiba.eraseRegions.isEmpty())
    }
}

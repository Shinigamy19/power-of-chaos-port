package com.reaprojects.poc.ui

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * T13 auto-key decision behind [ChromeArt.loadAutoKeyed] - pure JVM, no
 * android.graphics touched (the unit-test tree has no Robolectric).
 *
 * Pinned contract:
 * - corner samples whose RGB is a known key (#00FF00 green / #FF00FF
 *   magenta, alpha ignored) must ALL agree on ONE color -> that color is
 *   keyed out over the whole bitmap;
 * - key-colored samples next to baked non-key background (the kaiba
 *   `pe_yaji` arrow art, whose button-edge corner is list background)
 *   STILL key that one color - this is what fixes the magenta halos;
 * - zero key-colored corner samples -> null, so [ChromeArt.loadAutoKeyed]
 *   passes the plain bitmap through unchanged;
 * - BOTH key colors present across corners -> null (corners disagree).
 */
class ChromeArtKeyDetectionTest {

    // ------------------------------------------------------- detection rule

    @Test
    fun `all green corners detect the green key`() {
        val corners = IntArray(16) { 0x00FF00 }
        assertEquals(0x00FF00, ChromeArt.detectKeyColor(corners))
    }

    @Test
    fun `all magenta corners detect the magenta key`() {
        val corners = IntArray(16) { 0xFF00FF }
        assertEquals(0xFF00FF, ChromeArt.detectKeyColor(corners))
    }

    @Test
    fun `key matching ignores the alpha channel`() {
        // Same RGB, garbage alpha: still the same key color.
        val corners = IntArray(16) { if (it % 2 == 0) 0x0000FF00 else 0x7F00FF00 }
        assertEquals(0x00FF00, ChromeArt.detectKeyColor(corners))
        val magentaAlpha = IntArray(16) { if (it % 2 == 0) 0x00FF00FF else 0x7FFF00FF }
        assertEquals(0xFF00FF, ChromeArt.detectKeyColor(magentaAlpha))
    }

    @Test
    fun `corners without any key color detect nothing`() {
        // kaiba list back_off corner palette: blues, no key.
        val corners = intArrayOf(
            0x3B5C85, 0x3E5F88, 0x264268, 0x264167,
            0x88BDEE, 0x88BCED, 0x63BADC, 0x63BBDC,
            0x0F0F0F, 0x276DA3, 0x402E10, 0x593F16,
            0x0F0F0F, 0x276DA3, 0xDC9F39, 0xAD7E2E,
        )
        assertNull(ChromeArt.detectKeyColor(corners))
    }

    @Test
    fun `mixed key and baked-background corners still detect the key`() {
        // kaiba pe_yaji_l1: three magenta corners, the button-edge corner
        // baked with list background (#276DA3) and border (#0F0F0F).
        val corners = intArrayOf(
            0xFF00FF, 0xFF00FF, 0xFF00FF, 0xFF00FF,   // TL
            0xFF00FF, 0xFF00FF, 0xFF00FF, 0xFF00FF,   // TR
            0x0F0F0F, 0x276DA3, 0x0F0F0F, 0x276DA3,   // BL (baked)
            0xFF00FF, 0xFF00FF, 0xFF00FF, 0xFF00FF,   // BR
        )
        assertEquals(0xFF00FF, ChromeArt.detectKeyColor(corners))
    }

    @Test
    fun `corners carrying both key colors disagree and detect nothing`() {
        val corners = IntArray(16) { if (it < 8) 0x00FF00 else 0xFF00FF }
        assertNull(ChromeArt.detectKeyColor(corners))
    }

    // ----------------------------------------------------------- sampling

    @Test
    fun `corner samples are exactly the 2x2 blocks of the four corners`() {
        // Row-major buffer: pixels[y * 4 + x] = y * 10 + x (4x3 image).
        val pixels = IntArray(4 * 3) { i -> (i / 4) * 10 + (i % 4) }
        val expected = intArrayOf(
            0, 1, 10, 11,        // top-left
            2, 3, 12, 13,        // top-right
            10, 11, 20, 21,      // bottom-left
            12, 13, 22, 23,      // bottom-right
        )
        assertArrayEquals(expected, ChromeArt.cornerSamples(pixels, 4, 3))
    }

    // -------------------------------------------------- transform + passthrough

    @Test
    fun `keyed copy turns key pixels transparent and leaves the rest untouched`() {
        val pixels = intArrayOf(
            0x00FF00,          // key -> transparent
            0xFF00FF,          // other key color survives a green key
            0x276DA3,          // baked background
            0x4000FF00,        // green with alpha 0x40 -> alpha ignored
            0xFFFFFFFF.toInt(),
        )
        val keyed = ChromeArt.keyPixels(pixels, 0x00FF00)
        assertArrayEquals(
            intArrayOf(0, 0xFF00FF, 0x276DA3, 0, 0xFFFFFFFF.toInt()),
            keyed,
        )
        assertNotSame(pixels, keyed)          // a copy, not the input
        assertEquals(0x00FF00, pixels[0])     // input never mutated
    }

    @Test
    fun `non-key corners keep the art plain even when the body carries key pixels`() {
        // 5x5 image: corners are background blue, one green pixel sits in
        // the middle (outside every corner block) -> detection must stay
        // null so loadAutoKeyed returns the SAME plain bitmap.
        val width = 5
        val height = 5
        val pixels = IntArray(width * height) { 0x276DA3 }
        pixels[2 * width + 2] = 0x00FF00
        assertNull(ChromeArt.detectKeyColor(ChromeArt.cornerSamples(pixels, width, height)))
    }

    // -------------------------------------------------- black-matte flood key

    @Test
    fun `flood key clears only the dark region connected to the border`() {
        // 5x5: dark frame (value 10) around a bright hand in the middle,
        // plus one dark pixel ENCLOSED by the hand's outline. The enclosed
        // pixel is not reachable from the border, so it must stay opaque -
        // that is what keeps the hand's own dark outline in the art.
        val width = 5
        val height = 5
        val pixels = IntArray(width * height) { 10 }           // dark matte
        val hand = listOf(1 * width + 1, 1 * width + 2, 1 * width + 3,
                          2 * width + 1, 2 * width + 3,
                          3 * width + 1, 3 * width + 2, 3 * width + 3)
        for (i in hand) pixels[i] = 0xC8B48C                   // bright skin
        pixels[2 * width + 2] = 10                             // enclosed dark hole
        val mask = ChromeArt.floodMask(pixels, width, height, ChromeArt.FLOOD_THRESHOLD)
        // Every border pixel is matte.
        for (x in 0 until width) {
            assertEquals("top $x", true, mask[x])
            assertEquals("bottom $x", true, mask[(height - 1) * width + x])
        }
        for (y in 0 until height) {
            assertEquals("left $y", true, mask[y * width])
            assertEquals("right $y", true, mask[y * width + width - 1])
        }
        // The hand stays opaque, including its enclosed dark pixel.
        for (i in hand) assertEquals("hand pixel $i", false, mask[i])
        assertEquals("enclosed dark pixel", false, mask[2 * width + 2])
    }

    @Test
    fun `flood key ignores bright pixels even at the border`() {
        // A hand touching the frame edge must not be erased: the border
        // scan only seeds pixels that are already dark.
        val width = 3
        val height = 3
        val pixels = IntArray(width * height) { 10 }
        pixels[0] = 0xFFEEDD
        val mask = ChromeArt.floodMask(pixels, width, height, ChromeArt.FLOOD_THRESHOLD)
        assertEquals("bright border pixel survives", false, mask[0])
        assertEquals("its dark neighbour is still keyed", true, mask[1])
    }

    @Test
    fun `flood mask treats near-black exactly at the threshold as matte`() {
        val width = 2
        val height = 1
        val atThreshold = ChromeArt.FLOOD_THRESHOLD
        val pixels = intArrayOf(0xFF000000.toInt() or (atThreshold shl 16), 0xFF000000.toInt() or ((atThreshold + 1) shl 16))
        val mask = ChromeArt.floodMask(pixels, width, height, atThreshold)
        assertEquals(true, mask[0])
        assertEquals(false, mask[1])
    }
}

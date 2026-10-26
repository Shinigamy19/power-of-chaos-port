package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * T25 (S12.3): pins the pre-duel speech scene to each game's own
 * `bust_up/start.txt` script coordinates (the CP932 scene scripts are
 * the authoritative source - see [StartFrame] for the verbatim table).
 */
class StartFrameTest {

    private val eps = 0.001f

    private fun assertRect(name: String, left: Float, top: Float, right: Float, bottom: Float, r: FrameRect) {
        assertEquals("$name.left", left, r.left, eps)
        assertEquals("$name.top", top, r.top, eps)
        assertEquals("$name.right", right, r.right, eps)
        assertEquals("$name.bottom", bottom, r.bottom, eps)
    }

    @Test
    fun `yugi scene follows start txt - bust right, bubble canvas at 0_0`() {
        assertEquals("bust_up/yugi_bu/start_0#", StartFrame.bg("yugi").path)
        assertRect("bg2", 0f, 0f, 800f, 600f, StartFrame.bg2("yugi")!!.rect)
        val bust = StartFrame.bust("yugi")
        assertEquals("bust_up/yugi_bu/start_2#", bust.path)
        assertRect("bust", 209f, 40f, 800f, 600f, bust.rect)
        assertEquals("exact green matte", 0x00FF00, StartFrame.bustKey("yugi"))

        // L67: eye/mouth script coords are offsets from the BUST origin
        // (measured in art space; absolute placement floats them onto the
        // bubble). yugi bust origin (209,40): open-eye strip covers art
        // local (277..421, 254..302) = the closed-eye lash zone, mouth at
        // local (325..365, 302..342) = the face mouth line.
        val eyes = StartFrame.eyes("yugi")
        assertEquals(2, eyes.size)
        assertRect("eyes1", 486f, 294f, 622f, 326f, eyes[0].rect)
        assertRect("eyes2", 486f, 278f, 630f, 326f, eyes[1].rect)
        val mouth = StartFrame.mouth("yugi")
        assertEquals(2, mouth.size)
        assertEquals(534f, mouth[0].rect.left, eps)
        assertEquals(342f, mouth[0].rect.top, eps)
        assertEquals(574f, mouth[1].rect.right, eps)
        assertEquals(382f, mouth[1].rect.bottom, eps)

        // Serifu rows carry NO coords: the 521x264 canvas is the
        // position (0,0); paths use the file's lowercase a + `#s`
        // (Spanish wildcard, same rule as the RPS header).
        for (i in 0 until StartFrame.LINE_COUNT) {
            val slot = ('a' + i).toChar()
            val b = StartFrame.bubble("yugi", i)
            assertEquals("bust_up/yugi_bu/start_3$slot#s", b.path)
            assertRect("bubble$i", 0f, 0f, 521f, 264f, b.rect)
        }
        assertNull(StartFrame.ready("yugi"))
    }

    @Test
    fun `kaiba scene follows start txt - bust bottom-right anchored, ready font bottom`() {
        assertEquals("bust_up/kaiba_bu/start_0#", StartFrame.bg("kaiba").path)
        // The script maps bg2 to dummy#.bmp - the game's placeholder.
        assertNull(StartFrame.bg2("kaiba"))
        val bust = StartFrame.bust("kaiba")
        assertRect("bust", 61f, 41f, 800f, 600f, bust.rect)
        assertEquals(0x00FF00, StartFrame.bustKey("kaiba"))

        // Both eye frames share (455,170) - only the bitmap changes.
        // L67: bust-relative: kaiba bust origin (61,41) lands the 114x32
        // strip at art local (455..569, 170..202), exactly on the blue
        // eyes measured in `start_2#.bmp` (450..565, 178..195).
        val eyes = StartFrame.eyes("kaiba")
        assertEquals(2, eyes.size)
        assertEquals(eyes[0].rect, eyes[1].rect)
        assertRect("eyes", 516f, 211f, 630f, 243f, eyes[0].rect)
        val mouth = StartFrame.mouth("kaiba")
        assertRect("mouth", 553f, 263f, 595f, 290f, mouth[0].rect)

        assertEquals("bust_up/kaiba_bu/start_3a#s", StartFrame.bubble("kaiba", 0).path)
        assertEquals("bust_up/kaiba_bu/start_3c#s", StartFrame.bubble("kaiba", 2).path)
        val ready = StartFrame.ready("kaiba")!!
        assertEquals("bust_up/kaiba_bu/start_font", ready.path)
        assertRect("ready", 0f, 474f, 360f, 600f, ready.rect)
    }

    @Test
    fun `joey scene follows start txt - bust left, bubble right, no eyes`() {
        assertEquals("bust_up/start/statobg_s", StartFrame.bg("joey").path)
        assertRect("kage", 4f, 7f, 688f, 560f, StartFrame.bg2("joey")!!.rect)
        val bust = StartFrame.bust("joey")
        assertRect("bust", 0f, 0f, 672f, 600f, bust.rect)
        // Measured palette green: 54% of the bust's pixels are
        // (0,255,6), NOT exact #00FF00 - the explicit-key path exists
        // for exactly this.
        assertEquals(0x00FF06, StartFrame.bustKey("joey"))

        // The script maps joey's eye slots to null.bmp.
        assertTrue(StartFrame.eyes("joey").isEmpty())
        val mouth = StartFrame.mouth("joey")
        assertRect("mouth", 206f, 208f, 300f, 300f, mouth[0].rect)

        // Serifu @320022: bubble on the RIGHT because the bust is left.
        for (i in 0 until StartFrame.LINE_COUNT) {
            val b = StartFrame.bubble("joey", i)
            assertEquals("bust_up/start/stato_s_0${i + 1}", b.path)
            assertRect("bubble$i", 320f, 22f, 800f, 305f, b.rect)
        }
        assertNull(StartFrame.ready("joey"))
    }

    @Test
    fun `three lines then the RPS handoff`() {
        assertEquals(3, StartFrame.LINE_COUNT)
        assertEquals(1, StartFrame.nextLine(0))
        assertEquals(2, StartFrame.nextLine(1))
        // After the last line there is no next - the activity starts Rps.
        assertNull(StartFrame.nextLine(2))
        // Out-of-range requests coerce to the last line (defensive; the
        // activity only calls nextLine first).
        assertEquals(StartFrame.bubble("yugi", 2).path, StartFrame.bubble("yugi", 99).path)
    }
}

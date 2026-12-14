package com.reaprojects.poc.ui

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tutorial mode: .ydr parser, DLG table, layout and text parsing, and the stage/runner,
 * with synthetic fixtures (the real scripts and art come from the user's content pack).
 */
class TutorialScriptTest {

    private fun ydr(vararg records: IntArray): ByteArray {
        val out = ByteArray(0xcc + records.size * 8)
        out[0] = 0x59; out[1] = 0x47; out[2] = 0x52; out[3] = 0x00
        out[4] = 1
        records.forEachIndexed { i, r ->
            val at = 0xcc + i * 8
            for (f in 0..3) {
                out[at + f * 2] = (r[f] and 0xff).toByte()
                out[at + f * 2 + 1] = ((r[f] shr 8) and 0xff).toByte()
            }
        }
        return out
    }

    private fun dlg(vararg lines: String): DlgTable {
        val text = ArrayList<Byte>()
        val index = ByteArray(lines.size * 4)
        lines.forEachIndexed { i, s ->
            val off = text.size
            for (b in 0..3) index[i * 4 + b] = ((off shr (8 * b)) and 0xff).toByte()
            text.addAll(s.toByteArray(Charsets.ISO_8859_1).toList())
            text.add(0)
        }
        return DlgTable(text.toByteArray(), index)
    }

    private fun stage() = TutorialStage(random = Random(1))

    private fun rec(code: Int, a: Int = 0, b: Int = 0, c: Int = 0, side: Int = 0) =
        TutorialRecord(code, side, a, b, c)

    @Test
    fun `parser reads records and strips the side bit`() {
        val recs = parseTutorialYdr(
            ydr(
                intArrayOf(0x80ef, 0x0cf1, 0x0494, 0x0199),
                intArrayOf(0x00ed, 0x1068, 0x0001, 0x0000),
            ),
        )
        assertEquals(2, recs.size)
        assertEquals(TutorialRecord(0x00ef, 1, 0x0cf1, 0x0494, 0x0199), recs[0])
        assertEquals(TutorialRecord(0x00ed, 0, 0x1068, 0x0001, 0), recs[1])
    }

    @Test
    fun `parser rejects a bad magic`() {
        val bytes = ydr()
        bytes[0] = 0
        try {
            parseTutorialYdr(bytes)
            org.junit.Assert.fail("expected IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("magic"))
        }
    }

    @Test
    fun `verbs are named as the original handlers`() {
        assertEquals("ShowPortrait", tutorialVerbName(0xeb))
        assertEquals("Bubble", tutorialVerbName(0xed))
        assertEquals("OpenSpotlight", tutorialVerbName(0xef))
        assertEquals("EndScript", tutorialVerbName(0x0004))
        assertEquals("?1234", tutorialVerbName(0x1234))
    }

    @Test
    fun `DLG table decodes cp1252 lines`() {
        val t = dlg("Hola", "Cara")
        assertEquals(2, t.count)
        assertEquals("Hola", t.line(0))
        assertEquals("Cara", t.line(1))
        assertEquals("", t.line(99))
    }

    @Test
    fun `tutorial counts per game`() {
        assertEquals(0, tutorialCount("joey"))
        assertEquals(4, tutorialCount("yugi"))
        assertEquals(6, tutorialCount("kaiba"))
    }

    @Test
    fun `layout skips blanks and comments and reads x y`() {
        val l = TutorialLayout.parse(
            "menu_?/t_menu00.bmp\t\t// bg\n\nmenu_?/t_menu01_a.bmp\t\t300187\t// one\nfuki/win.yga\t116\n".toByteArray(),
        )
        assertEquals(3, l.size)
        assertEquals("menu_s/t_menu01_a", l.resource(1, "s"))
        assertEquals(300, l.x(1))
        assertEquals(187, l.y(1))
        assertEquals(116, l.value(2))
        assertEquals("fuki/win", l.resource(2, "s"))
    }

    @Test
    fun `layout reads a leading zero position`() {
        val l = TutorialLayout.parse("bustup/yugi_t_l01.bmp\t000075\n".toByteArray())
        assertEquals(0, l.x(0))
        assertEquals(75, l.y(0))
    }

    @Test
    fun `text pages split on HR and drop voice markers`() {
        assertEquals(listOf("one", "two"), TutorialMath.pages("one<HR>two"))
        assertEquals(listOf("hi"), TutorialMath.pages("@1hi"))
        assertEquals(listOf(""), TutorialMath.pages(""))
    }

    @Test
    fun `text parse handles breaks bold and colour`() {
        val t = TutorialMath.parse("a<BR><B>bold</B> <FONT color=#ff0000>red</FONT>")
        assertEquals("a\nbold red", t.plain)
        assertEquals(listOf(2..5), t.bold)
        assertEquals(listOf((7..9) to (0xFFFF0000.toInt())), t.colors)
    }

    @Test
    fun `portrait slides in from its edge and rests at its layout x`() {
        assertEquals(16, TutorialMath.portraitX(16, 300, 256, 0))
        assertTrue(TutorialMath.portraitX(16, 300, 32, 0) < 16)
        assertEquals(500, TutorialMath.portraitX(500, 300, 256, 1))
        assertTrue(TutorialMath.portraitX(500, 300, 32, 1) > 500)
    }

    @Test
    fun `bubble grows past the thresholds`() {
        assertEquals(0, TutorialMath.bubbleIndex(116, 116, 142))
        assertEquals(1, TutorialMath.bubbleIndex(117, 116, 142))
        assertEquals(2, TutorialMath.bubbleIndex(143, 116, 142))
    }

    @Test
    fun `a manual bubble waits for a click after the text is typed`() {
        val s = stage()
        s.showBubble("0123456789", 0, manual = true)
        assertTrue(s.busy())
        s.accept() // still typing: ignored
        assertTrue(s.bubbleVisible)
        repeat(3) { s.tick() } // 4 characters per tick
        assertTrue(s.textDone)
        assertTrue(s.busy())
        s.accept()
        assertFalse(s.bubbleVisible)
        assertFalse(s.busy())
    }

    @Test
    fun `a bubble with several pages turns the page on each click`() {
        val s = stage()
        s.showBubble("aaaa<HR>bbbb", 0, manual = false)
        s.tick()
        assertTrue(s.busy())
        s.accept()
        assertEquals("bbbb", s.current.plain)
        s.tick()
        assertFalse(s.busy())
        assertTrue(s.bubbleVisible)
    }

    @Test
    fun `portrait entrance blocks until it is fully in`() {
        val s = stage()
        s.showPortrait(0)
        repeat(15) { s.tick() }
        assertTrue(s.busy())
        s.tick()
        assertEquals(256, s.counter)
        assertFalse(s.busy())
    }

    @Test
    fun `spotlight rectangle decodes the packed rectangle`() {
        val s = stage()
        // left 123, top 405, right 556; the half size truncates, so the right edge reads 555
        s.openSpotlight(rectangle = true, a = 1234, b = 510, c = 456789)
        assertEquals(1234 / 10, s.spotCenterX - s.spotHalfX)
        assertEquals(4 * 100 + 5, s.spotCenterY - s.spotHalfY)
        assertEquals(555, s.spotCenterX + s.spotHalfX)
        assertEquals(789, s.spotCenterY + s.spotHalfY)
    }

    @Test
    fun `spotlight opens in 16 then 32 steps and closes back`() {
        val s = stage()
        s.openSpotlight(rectangle = false, a = 200, b = 150, c = 60)
        s.tick()
        assertEquals(16, s.spotlightCounter)
        repeat(8) { s.tick() }
        assertEquals(256, s.spotlightCounter)
        assertEquals(120, s.spotDiameter())
        s.closeSpotlight()
        repeat(9) { s.tick() }
        assertEquals(0, s.spotlightCounter)
    }

    @Test
    fun `runner presents the portrait, waits for the text and finishes`() {
        val s = stage()
        val r = TutorialRunner(
            listOf(rec(0xeb), rec(0xed, 0, 1, 0), rec(0xec), rec(0x0004, 9)),
            dlg("hello"),
            s,
        )
        repeat(40) { r.tick() }
        assertFalse(r.finished) // manual bubble owes a click
        assertTrue(s.bubbleVisible)
        s.accept()
        repeat(40) { r.tick() }
        assertTrue(r.finished)
        assertFalse(s.portraitVisible)
    }

    @Test
    fun `wait ticks hold the next record`() {
        val s = stage()
        val r = TutorialRunner(listOf(rec(0xf1, 5), rec(0x0004)), dlg(), s)
        r.tick() // runs the wait
        repeat(5) { r.tick(); assertFalse(r.finished) }
        r.tick() // runs the end record
        assertTrue(r.finished)
    }

    @Test
    fun `board verbs are skipped without stopping the script`() {
        val r = TutorialRunner(listOf(rec(0x61, 0, 5), rec(0xc4, 1051, 256), rec(0x0004)), dlg(), stage())
        repeat(4) { r.tick() }
        assertTrue(r.finished)
    }

    @Test
    fun `background verb reports its index`() {
        var seen = -1
        val r = TutorialRunner(listOf(rec(0x100, 2), rec(0x0004)), dlg(), stage()) { seen = it }
        repeat(3) { r.tick() }
        assertEquals(2, seen)
    }
}

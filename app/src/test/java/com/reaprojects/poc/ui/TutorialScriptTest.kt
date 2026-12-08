package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Modo Tutorial: parser .ydr, tabla DLG y player, con fixtures sintéticos
 * (no son assets del original; los guiones reales se leen del content pack).
 */
class TutorialScriptTest {

    /** Guion .ydr sintético: header + records desde 0xcc. */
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

    /** Tabla DLG sintética (text con NULs, indx con offsets u32). */
    private fun dlg(vararg lines: String): DlgTable {
        val text = ArrayList<Byte>()
        val index = ByteArray(lines.size * 4)
        lines.forEachIndexed { i, s ->
            val off = text.size
            index[i * 4] = (off and 0xff).toByte()
            index[i * 4 + 1] = ((off shr 8) and 0xff).toByte()
            index[i * 4 + 2] = ((off shr 16) and 0xff).toByte()
            index[i * 4 + 3] = ((off shr 24) and 0xff).toByte()
            text.addAll(s.toByteArray(Charsets.ISO_8859_1).toList())
            text.add(0)
        }
        return DlgTable(text.toByteArray(), index)
    }

    private class Spy : TutorialPresenter {
        val events = ArrayList<String>()
        override fun showBust(side: Int) { events.add("bust:$side") }
        override fun showText(id: Int, row: Int, line: String) { events.add("text:$id:$row:$line") }
        override fun moveCursor(x: Int, y: Int, ticks: Int, side: Int) { events.add("move:$x,$y:$ticks") }
        override fun stopCursor() { events.add("stop") }
        override fun clear() { events.add("clear") }
        override fun panel(ref: Int, param: Int) { events.add("panel:$ref:$param") }
        override fun finish() { events.add("finish") }
    }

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
    fun `verbs are named`() {
        assertEquals("BustWait", tutorialVerbName(0xeb))
        assertEquals("TutorialText", tutorialVerbName(0xed))
        assertEquals("MoveTo", tutorialVerbName(0xef))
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
    fun `player presents bust then waits for a click before the text`() {
        val spy = Spy()
        val p = TutorialPlayer(
            listOf(
                TutorialRecord(0xeb, 0, 0, 0, 0),
                TutorialRecord(0xed, 0, 0, 1, 0),
            ),
            dlg("linea"),
            spy,
        )
        p.next()
        assertEquals(listOf("bust:0"), spy.events)
        assertTrue(p.waitingForInput)
        p.advance()
        assertEquals(listOf("bust:0", "text:0:1:linea"), spy.events)
    }

    @Test
    fun `wait ticks block the following step until consumed`() {
        val spy = Spy()
        val p = TutorialPlayer(
            listOf(
                TutorialRecord(0xf1, 0, 10, 0, 0),
                TutorialRecord(0xf0, 0, 0, 0, 0),
                TutorialRecord(0x0004, 0, 9, 0, 0),
            ),
            dlg(),
            spy,
        )
        p.next()
        p.tick(TutorialPlayer.TICK_MS * 5)
        assertEquals(emptyList<String>(), spy.events)
        p.tick(TutorialPlayer.TICK_MS * 5)
        assertEquals(listOf("stop", "finish"), spy.events)
        assertTrue(p.finished)
    }

    @Test
    fun `menu lists one item per tutorial plus Fin`() {
        assertEquals(listOf("Tutorial 1", "Tutorial 2", "Fin"), tutorialMenuItems(2))
        assertEquals(5, tutorialMenuItems(4).size)
        assertEquals(0, tutorialCount("joey"))
        assertEquals(4, tutorialCount("yugi"))
        assertEquals(6, tutorialCount("kaiba"))
    }

    @Test
    fun `advance without a pending step is a no-op`() {
        val spy = Spy()
        val p = TutorialPlayer(listOf(TutorialRecord(0xf0, 0, 0, 0, 0)), dlg(), spy)
        p.advance()
        assertFalse(p.waitingForInput)
        assertEquals(emptyList<String>(), spy.events)
    }
}

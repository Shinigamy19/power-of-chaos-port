package com.reaprojects.poc.data

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class GameTextTest {

    @get:Rule
    val folder = TemporaryFolder()

    @After
    fun reset() {
        GameLanguage.current = GameLanguage.ES
        GameText.load(File("missing"))
    }

    private fun writeTable(dir: File, table: String, vararg lines: String) {
        val bin = File(dir, "chrome/bin#").apply { mkdirs() }
        val text = java.io.ByteArrayOutputStream()
        val index = java.io.ByteArrayOutputStream()
        lines.forEach { line ->
            val at = text.size()
            for (i in 0..3) index.write(at shr (8 * i) and 0xFF)
            text.write(line.toByteArray(charset("windows-1252")))
            text.write(0)
        }
        File(bin, "dlg_text$table.bin").writeBytes(text.toByteArray())
        File(bin, "dlg_indx$table.bin").writeBytes(index.toByteArray())
    }

    @Test
    fun `official lines come from the same row of the language table`() {
        val pack = folder.newFolder()
        writeTable(pack, "spa", "Selecciona un monstruo.", "Quedan %d")
        writeTable(pack, "eng", "Select a @3monster@0.", "Left: %s")
        GameLanguage.current = GameLanguage.EN
        GameText.load(pack)

        assertEquals("Select a monster.", GameText.tr("Selecciona un monstruo."))
        assertEquals("Quedan 2", GameText.tr("Quedan %d", 2)) // placeholders differ
        assertEquals("desconocido", GameText.tr("desconocido"))
    }

    @Test
    fun `art asks for the language variant before the original`() {
        assertEquals(listOf("title/menu_f_ani0", "title/menu_s_ani0"), GameLanguage.artCandidates("title/menu_s_ani0", GameLanguage.FR))
        assertEquals(listOf("title/menu_s_ani0"), GameLanguage.artCandidates("title/menu_s_ani0", GameLanguage.ES))
        assertEquals(listOf("janken/start_first_e2", "janken/start_first_s2"), GameLanguage.artCandidates("janken/start_first_s2", GameLanguage.EN))
        assertEquals(listOf("bust_up/yugi_bu/start_3a#e", "bust_up/yugi_bu/start_3a#s"), GameLanguage.artCandidates("bust_up/yugi_bu/start_3a#s", GameLanguage.EN))
        assertEquals(listOf("title/ti_ef_e_00"), GameLanguage.artCandidates("title/ti_ef_e_00", GameLanguage.DE))
    }
}

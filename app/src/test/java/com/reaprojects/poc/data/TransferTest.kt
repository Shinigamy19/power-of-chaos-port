package com.reaprojects.poc.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class TransferTest {

    @get:Rule
    val folder = TemporaryFolder()

    private fun zip(vararg names: String): ByteArrayInputStream {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { out ->
            names.forEach { out.putNextEntry(ZipEntry(it)); out.write(1); out.closeEntry() }
        }
        return ByteArrayInputStream(bytes.toByteArray())
    }

    @Test
    fun `a pack zip installs the complete games and ignores the rest`() {
        val root = folder.newFolder()
        val games = Transfer.importPacks(
            zip("yugi/catalog.json", "yugi/pools.bin", "kaiba/catalog.json", "notes.txt"), root,
        )
        assertEquals(listOf("yugi"), games)
        assertTrue(File(root, "yugi/pools.bin").isFile)
        assertFalse(File(root, "kaiba").exists())
        assertFalse(File(root, ".import").exists())
    }

    @Test
    fun `reinstalling a game replaces its folder`() {
        val root = folder.newFolder()
        File(root, "yugi").mkdirs()
        File(root, "yugi/stale").writeText("old")
        Transfer.importPacks(zip("yugi/catalog.json", "yugi/pools.bin"), root)
        assertFalse(File(root, "yugi/stale").exists())
        assertEquals(listOf("yugi"), root.list()!!.toList())
    }

    @Test(expected = IOException::class)
    fun `an entry escaping the pack folder is rejected`() {
        Transfer.importPacks(zip("yugi/../../evil"), folder.newFolder())
    }

    @Test
    fun `progress survives a backup and restore`() {
        val from = folder.newFolder()
        File(from, "collection.bin").writeText("cards")
        File(from, "decks").mkdirs()
        File(from, "decks/joey.json").writeText("deck")
        val bytes = ByteArrayOutputStream()
        Transfer.exportProgress(bytes, from, mapOf("stage_joey" to 3))

        val to = folder.newFolder()
        val counters = Transfer.importProgress(ByteArrayInputStream(bytes.toByteArray()), to)

        assertEquals(mapOf("stage_joey" to 3), counters)
        assertEquals("cards", File(to, "collection.bin").readText())
        assertEquals("deck", File(to, "decks/joey.json").readText())
    }

    @Test
    fun `a foreign zip leaves the progress alone`() {
        val dir = folder.newFolder()
        File(dir, "decks").mkdirs()
        File(dir, "decks/yugi.json").writeText("mine")
        assertNull(Transfer.importProgress(zip("photo.jpg"), dir))
        assertEquals("mine", File(dir, "decks/yugi.json").readText())
    }
}

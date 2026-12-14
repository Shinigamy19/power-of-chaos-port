package com.reaprojects.poc.data

import com.reaprojects.poc.fake.FakeEngine
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * The single shared collection reader (S10): copy counts come from the
 * engine's binary format (u8 version + u16 count + u16 id/u8 copies).
 */
class CollectionStoreTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val engine = FakeEngine()

    @Test
    fun `copiesById reads distinct ids with their copy counts`() {
        val store = CollectionStore(engine, File(tmp.root, "collection.bin"))
        store.load()
        engine.collectionAdd(store.handle, 1010)
        engine.collectionAdd(store.handle, 1010)
        engine.collectionAdd(store.handle, 335)

        assertEquals(mapOf(335 to 1, 1010 to 2), store.copiesById())
        assertEquals("count stays distinct-card count", 2, store.count())
    }

    @Test
    fun `copiesById before load is empty`() {
        val store = CollectionStore(engine, File(tmp.root, "collection.bin"))
        assertEquals(emptyMap<Int, Int>(), store.copiesById())
    }

    @Test
    fun `persist writes the engine bytes verbatim`() {
        val file = File(tmp.root, "collection.bin")
        val store = CollectionStore(engine, file)
        store.load()
        engine.collectionAdd(store.handle, 7)
        val bytes = store.persist()
        assertTrue(file.isFile)
        assertArrayEquals(bytes, file.readBytes())
        // Round trip through the real reader shape: version + count + entry.
        assertEquals(1, bytes[0].toInt())
        assertEquals(1, ((bytes[1].toInt() and 0xFF) or ((bytes[2].toInt() and 0xFF) shl 8)))
    }
}

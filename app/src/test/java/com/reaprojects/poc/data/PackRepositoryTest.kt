package com.reaprojects.poc.data

import com.reaprojects.poc.fake.FakeEngine
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PackRepositoryTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val engine = FakeEngine()

    private val monster = CatalogCard(
        id = 7, name = "Strong Monster", attribute = "Earth", level = 4,
        typeCode = "Warrior", subType = "Effect", atk = 1800, def = 1200,
    )
    private val trap = CatalogCard(
        id = 11, name = "Hole Trap", attribute = "Trap", level = 0,
        typeCode = "Trap", subType = "Trap", atk = 0, def = 0,
    )
    private val spell = CatalogCard(
        id = 13, name = "Draw Spell", attribute = "Spell", level = 0,
        typeCode = "Spell", subType = "Spell", atk = 0, def = 0,
    )
    private val weakMonster = CatalogCard(
        id = 9, name = "Weak Monster", attribute = "Dark", level = 2,
        typeCode = "Dragon", subType = "Normal", atk = 1000, def = 500,
    )

    private fun catalogJson() = """
        [
         {"id":7,"name":"Strong Monster","description":"d","attribute":"Earth","level":4,"type_code":"Warrior","sub_type":"Effect","atk":1800,"def":1200,"set":"yugi"},
         {"id":9,"name":"Weak Monster","description":"d","attribute":"Dark","level":2,"type_code":"Dragon","sub_type":"Normal","atk":1000,"def":500,"set":"yugi"},
         {"id":11,"name":"Hole Trap","description":"d","attribute":"Trap","level":0,"type_code":"Trap","sub_type":"Trap","atk":0,"def":0,"set":"yugi"},
         {"id":13,"name":"Draw Spell","description":"d","attribute":"Spell","level":0,"type_code":"Spell","sub_type":"Spell","atk":0,"def":0,"set":"yugi"}
        ]
    """.trimIndent()

    private fun poolsBin(): ByteArray {
        val ids = intArrayOf(7, 9, 11, 13)
        val out = ByteArray(2 + 3 * ids.size)
        out[0] = (ids.size and 0xFF).toByte()
        ids.forEachIndexed { i, id ->
            out[2 + 3 * i] = (id and 0xFF).toByte()
            out[3 + 3 * i] = ((id shr 8) and 0xFF).toByte()
            out[4 + 3 * i] = 0b111.toByte()
        }
        return out
    }

    /** A valid .ydc with the given main-deck ids (3 empty extra blocks). */
    private fun ydc(mainIds: IntArray): ByteArray {
        val out = ByteArray(8 + 2 + 2 * mainIds.size + 2 + 2)
        out[0] = 1
        var p = 8
        out[p++] = (mainIds.size and 0xFF).toByte()
        out[p++] = ((mainIds.size shr 8) and 0xFF).toByte()
        for (id in mainIds) {
            out[p++] = (id and 0xFF).toByte()
            out[p++] = ((id shr 8) and 0xFF).toByte()
        }
        // two remaining zero-count blocks are already zero
        return out
    }

    private fun writeBundle(game: String = "yugi", withGoodDeck: Boolean = true, root: File = tmp.root): File {
        val dir = File(root, game)
        dir.mkdirs()
        File(dir, "catalog.json").writeText(catalogJson())
        File(dir, "pools.bin").writeBytes(poolsBin())
        if (withGoodDeck) {
            val deckDir = File(dir, "decks/y/file")
            deckDir.mkdirs()
            File(deckDir, "cpu01.ydc").writeBytes(ydc(intArrayOf(7, 9, 11, 13, 7, 9)))
            // Garbage deck: must be discovered but REJECTED by parseYdc.
            File(deckDir, "broken.ydc").writeBytes(byteArrayOf(9, 9, 9, 9))
        }
        return dir
    }

    // ------------------------------------------------------------- tests

    @Test
    fun `load parses catalog and pools and keeps only parseable decks`() {
        writeBundle()
        val pack = PackRepository(tmp.root, engine).load("yugi")

        assertEquals("yugi", pack.game)
        assertEquals(listOf(7, 9, 11, 13), pack.catalog.map { it.id })
        assertEquals("Strong Monster", pack.catalog[0].name)
        assertEquals(2 + 3 * 4, pack.poolsBin.size)
        assertEquals("games mask follows the id", 0b111, pack.poolsBin[4].toInt() and 0xFF)
        assertEquals("the broken deck must be rejected", 1, pack.deckFiles.size)
        assertTrue(pack.deckFiles[0].name == "cpu01.ydc")
    }

    @Test
    fun `missing bundle reports the expected path`() {
        val repo = PackRepository(File(tmp.root, "nonexistent"), engine)
        try {
            repo.load("kaiba")
            throw AssertionError("expected PackMissingException")
        } catch (e: PackMissingException) {
            assertTrue(
                "message must state the expected path: ${e.message}",
                e.message!!.contains(File(File(tmp.root, "nonexistent"), "kaiba").absolutePath),
            )
        }
    }

    @Test
    fun `load falls back to a later root when the pack lives there`() {
        val external = tmp.newFolder("external")
        val internal = tmp.newFolder("internal")
        writeBundle(root = internal)
        val pack = PackRepository(listOf(external, internal), engine).load("yugi")
        assertEquals("yugi", pack.game)
        assertEquals(listOf(7, 9, 11, 13), pack.catalog.map { it.id })
    }

    @Test
    fun `packDir resolves to the root that contains the pack`() {
        val external = tmp.newFolder("external")
        val internal = tmp.newFolder("internal")
        writeBundle(root = internal)
        val repo = PackRepository(listOf(external, internal), engine)
        assertEquals(File(internal, "yugi"), repo.packDir("yugi"))
        // A pack nobody ships resolves to the first root (the documented
        // default used by the error path).
        assertEquals(File(external, "joey"), repo.packDir("joey"))
    }

    @Test
    fun `missing bundle message lists every candidate root`() {
        val ext = File(tmp.root, "ext")
        val int = File(tmp.root, "int")
        val repo = PackRepository(listOf(ext, int), engine)
        try {
            repo.load("kaiba")
            throw AssertionError("expected PackMissingException")
        } catch (e: PackMissingException) {
            assertTrue("ext path: ${e.message}", e.message!!.contains(File(ext, "kaiba").absolutePath))
            assertTrue("int path: ${e.message}", e.message!!.contains(File(int, "kaiba").absolutePath))
        }
    }

    @Test
    fun `encodePropWord reproduces the documented u32 bit layout`() {
        // attribute@29..31 | level@25..28 | type@20..24 | sub@18..19 | ATK/10@9..17 | DEF/10@0..8
        val expectedMonster =
            (5 shl 29) or (4 shl 25) or (15 shl 20) or (1 shl 18) or (180 shl 9) or 120
        assertEquals(expectedMonster, PackRepository.encodePropWord(monster))
        // Spell/Trap: only the 5-bit type code survives; engine checks type_code.
        assertEquals(21 shl 20, PackRepository.encodePropWord(trap))
        assertEquals(22 shl 20, PackRepository.encodePropWord(spell))
    }

    @Test
    fun `catalogArrays pairs ids with their property words`() {
        writeBundle()
        val pack = PackRepository(tmp.root, engine).load("yugi")
        val (ids, props) = PackRepository.catalogArrays(pack.catalog)
        assertArrayEquals(intArrayOf(7, 9, 11, 13), ids)
        assertEquals(PackRepository.encodePropWord(monster), props[0])
        assertEquals(PackRepository.encodePropWord(weakMonster), props[1])
    }

    @Test
    fun `opponent deck picks a random bundle deck when available`() {
        writeBundle()
        val repo = PackRepository(tmp.root, engine)
        val pack = repo.load("yugi")
        val bytes = repo.opponentDeck(pack, java.util.Random(1))
        // FakeEngine.parseYdc accepts it; the packed main block starts at byte 2.
        val packed = engine.parseYdc(bytes)
        val mainCount = (packed[0].toInt() and 0xFF) or ((packed[1].toInt() and 0xFF) shl 8)
        assertEquals(6, mainCount)
    }

    @Test
    fun `opponent deck falls back to a synthetic 40-card monster deck`() {
        writeBundle(withGoodDeck = false)
        val repo = PackRepository(tmp.root, engine)
        val pack = repo.load("yugi")
        assertTrue(pack.deckFiles.isEmpty())
        val bytes = repo.opponentDeck(pack, java.util.Random(1))
        val packed = engine.parseYdc(bytes)
        val mainCount = (packed[0].toInt() and 0xFF) or ((packed[1].toInt() and 0xFF) shl 8)
        assertEquals(40, mainCount)
        // Highest-atk monsters first, cycling: 7 (1800) then 9 (1000).
        val firstId = (packed[2].toInt() and 0xFF) or ((packed[3].toInt() and 0xFF) shl 8)
        val secondId = (packed[4].toInt() and 0xFF) or ((packed[5].toInt() and 0xFF) shl 8)
        assertEquals(7, firstId)
        assertEquals(9, secondId)
    }

    @Test
    fun `poolsMasks decodes id and games-mask pairs`() {
        val masks = PackRepository.poolsMasks(poolsBin())
        assertEquals(mapOf(7 to 0b111, 9 to 0b111, 11 to 0b111, 13 to 0b111), masks)
    }

    @Test
    fun `poolsMasks rejects a truncated payload with an empty map`() {
        assertTrue(PackRepository.poolsMasks(poolsBin().copyOf(7)).isEmpty())
        assertTrue(PackRepository.poolsMasks(ByteArray(0)).isEmpty())
    }

    @Test
    fun `unionMasks merges pack masks with a bitwise or`() {
        val union = PackRepository.unionMasks(
            listOf(mapOf(1 to 0b111, 2 to 0b110), mapOf(1 to 0b110, 3 to 0b100)),
        )
        assertEquals(mapOf(1 to 0b111, 2 to 0b110, 3 to 0b100), union)
    }
}

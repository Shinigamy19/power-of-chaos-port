package com.reaprojects.poc.data

import com.reaprojects.poc.fake.FakeEngine
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
        spellTrapType = "Counter",
    )
    private val spell = CatalogCard(
        id = 13, name = "Draw Spell", attribute = "Spell", level = 0,
        typeCode = "Spell", subType = "Spell", atk = 0, def = 0,
        spellTrapType = "Equip",
    )
    private val weakMonster = CatalogCard(
        id = 9, name = "Weak Monster", attribute = "Dark", level = 2,
        typeCode = "Dragon", subType = "Normal", atk = 1000, def = 500,
    )

    private fun catalogJson() = """
        [
         {"id":7,"name":"Strong Monster","description":"d","attribute":"Earth","level":4,"type_code":"Warrior","sub_type":"Effect","atk":1800,"def":1200,"set":"yugi"},
         {"id":9,"name":"Weak Monster","description":"d","attribute":"Dark","level":2,"type_code":"Dragon","sub_type":"Normal","atk":1000,"def":500,"set":"yugi"},
         {"id":11,"name":"Hole Trap","description":"d","attribute":"Trap","level":0,"type_code":"Trap","sub_type":"Trap","spell_trap_type":"Counter","atk":0,"def":0,"set":"yugi"},
         {"id":13,"name":"Draw Spell","description":"d","attribute":"Spell","level":0,"type_code":"Spell","sub_type":"Spell","spell_trap_type":"Equip","atk":0,"def":0,"set":"yugi"}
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
    fun `catalog carries the spell trap subtype and defaults to empty`() {
        // S15.6/T76: the 3-bit spell/trap subtype selects the affect icons;
        // monsters (and older bundles) simply carry an empty string.
        writeBundle()
        val pack = PackRepository(tmp.root, engine).load("yugi")
        assertEquals("Counter", pack.catalog[2].spellTrapType)
        assertEquals("Equip", pack.catalog[3].spellTrapType)
        assertEquals("", pack.catalog[0].spellTrapType)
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
    fun `cardBackFile resolves the bundled official back from the pack cards dir`() {
        // T11e: packbuild emits card_ura.bmp as cards/back[_mini].bmp.
        val dir = writeBundle()
        File(dir, "cards").mkdirs()
        File(dir, "cards/back.bmp").writeBytes(byteArrayOf(0x42, 0x4D, 1))
        File(dir, "cards/back_mini.bmp").writeBytes(byteArrayOf(0x42, 0x4D, 2))
        val repo = PackRepository(tmp.root, engine)
        assertEquals(
            File(dir, "cards/back.bmp").absolutePath,
            repo.cardBackFile("yugi", mini = false)!!.absolutePath,
        )
        assertEquals(
            File(dir, "cards/back_mini.bmp").absolutePath,
            repo.cardBackFile("yugi", mini = true)!!.absolutePath,
        )
        assertArrayEquals(
            byteArrayOf(0x42, 0x4D, 2),
            repo.cardBackFile("yugi", mini = true)!!.readBytes(),
        )
    }

    @Test
    fun `cardBackFile returns null for bundles that ship no back`() {
        // Documented: pre-T11e bundles fall back to procedural back art.
        writeBundle()
        val repo = PackRepository(tmp.root, engine)
        assertNull(repo.cardBackFile("yugi", mini = false))
        assertNull(repo.cardBackFile("yugi", mini = true))
    }

    @Test
    fun `cardBackFile prefers bmp then png like decodeCard`() {
        val dir = writeBundle()
        File(dir, "cards").mkdirs()
        File(dir, "cards/back_mini.png").writeBytes(byteArrayOf(0x50, 0x4E))
        val repo = PackRepository(tmp.root, engine)
        assertEquals("png", repo.cardBackFile("yugi", mini = true)!!.extension)
        // Adding the .bmp makes it win, mirroring decodeCard's extension order.
        File(dir, "cards/back_mini.bmp").writeBytes(byteArrayOf(0x42, 0x4D))
        assertEquals("bmp", repo.cardBackFile("yugi", mini = true)!!.extension)
    }

    @Test
    fun `cardBackFile falls back to a later root that contains the pack`() {
        val external = tmp.newFolder("external")
        val internal = tmp.newFolder("internal")
        val dir = writeBundle(root = internal)
        File(dir, "cards").mkdirs()
        File(dir, "cards/back_mini.bmp").writeBytes(byteArrayOf(0x42, 0x4D))
        val repo = PackRepository(listOf(external, internal), engine)
        assertEquals(
            File(dir, "cards/back_mini.bmp").absolutePath,
            repo.cardBackFile("yugi", mini = true)!!.absolutePath,
        )
    }

    @Test
    fun `findCardBack scans every installed pack when the game is unknown`() {
        // The duel view gets no pack context: it must find the back in any pack.
        val dir = writeBundle()
        File(dir, "cards").mkdirs()
        File(dir, "cards/back.bmp").writeBytes(byteArrayOf(0x42, 0x4D, 9))
        val found = PackRepository.findCardBack(listOf(tmp.root), game = null, mini = false)
        assertEquals(File(dir, "cards/back.bmp").absolutePath, found!!.absolutePath)
    }

    @Test
    fun `findCardBack prefers the requested game's own bytes`() {
        val yugiDir = writeBundle(game = "yugi")
        val kaibaDir = writeBundle(game = "kaiba")
        for ((dir, tag) in listOf(yugiDir to 1, kaibaDir to 2)) {
            File(dir, "cards").mkdirs()
            File(dir, "cards/back_mini.bmp").writeBytes(byteArrayOf(0x42, 0x4D, tag.toByte()))
        }
        val roots = listOf(tmp.root)
        assertArrayEquals(
            byteArrayOf(0x42, 0x4D, 2),
            PackRepository.findCardBack(roots, game = "kaiba", mini = true)!!.readBytes(),
        )
        assertArrayEquals(
            byteArrayOf(0x42, 0x4D, 1),
            PackRepository.findCardBack(roots, game = "yugi", mini = true)!!.readBytes(),
        )
    }

    @Test
    fun `findCardBack falls back to another pack when the own pack ships none`() {
        writeBundle(game = "yugi") // pre-T11e pack: no back files
        val kaibaDir = writeBundle(game = "kaiba")
        File(kaibaDir, "cards").mkdirs()
        File(kaibaDir, "cards/back.bmp").writeBytes(byteArrayOf(0x42, 0x4D, 7))
        val found = PackRepository.findCardBack(listOf(tmp.root), game = "yugi", mini = false)
        assertArrayEquals(byteArrayOf(0x42, 0x4D, 7), found!!.readBytes())
    }

    @Test
    fun `preferMiniBack keeps the mini at or below native scale and picks the full beyond`() {
        // Piles 50x72 = exactly native -> mini. Opponent hand 67x60 is
        // height-limited to 0.833 fit-center scale -> mini. Field zone
        // 77.4x96 would upscale the mini 1.33x into blur -> full 200x290.
        assertTrue(PackRepository.preferMiniBack(50f, 72f))
        assertTrue(PackRepository.preferMiniBack(67f, 60f))
        assertFalse(PackRepository.preferMiniBack(77.4f, 96f))
        assertFalse(PackRepository.preferMiniBack(200f, 290f))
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
    fun `player ydc ships as the pack starter when it is a legal 40-card deck`() {
        // T24: a full 40-card deck of pooled ids - with 10 copies each,
        // which is legal on purpose: the original lets you own more than
        // 3 copies, so the saved-deck 3-cap must NOT apply to the game's
        // own starter.
        val dir = writeBundle()
        val base = intArrayOf(7, 9, 11, 13)
        val starter = ydc(IntArray(40) { base[it % 4] })
        File(dir, "player.ydc").writeBytes(starter)
        val pack = PackRepository(tmp.root, engine).load("yugi")
        assertArrayEquals(starter, pack.playerDeck)
    }

    @Test
    fun `player ydc shorter than a full deck is rejected`() {
        val dir = writeBundle()
        File(dir, "player.ydc").writeBytes(ydc(intArrayOf(7, 9, 11, 13, 7, 9)))
        val pack = PackRepository(tmp.root, engine).load("yugi")
        assertNull(pack.playerDeck)
    }

    @Test
    fun `player ydc with ids outside the pool is rejected`() {
        // The KT installer's real Deck.ydc is exactly this case: 27 of its
        // 42 ids are absent from kaiba's pool (it ships JT's deck), so an
        // unvalidated starter could never duel.
        val dir = writeBundle()
        val base = intArrayOf(7, 9, 11, 13)
        File(dir, "player.ydc").writeBytes(ydc(IntArray(40) { if (it == 39) 999 else base[it % 4] }))
        val pack = PackRepository(tmp.root, engine).load("yugi")
        assertNull(pack.playerDeck)
    }

    @Test
    fun `player ydc whose ids belong to another game is rejected`() {
        // Present in pools.bin but WITHOUT yugi's bit (mask 0b010):
        // forward-only membership decides, not mere presence.
        val dir = writeBundle()
        val ids = intArrayOf(7, 9, 11, 13)
        val out = ByteArray(2 + 3 * ids.size)
        out[0] = (ids.size and 0xFF).toByte()
        ids.forEachIndexed { i, id ->
            out[2 + 3 * i] = (id and 0xFF).toByte()
            out[4 + 3 * i] = 0b010.toByte()
        }
        File(dir, "pools.bin").writeBytes(out)
        File(dir, "player.ydc").writeBytes(ydc(IntArray(40) { ids[it % 4] }))
        val pack = PackRepository(tmp.root, engine).load("yugi")
        assertNull(pack.playerDeck)
    }

    @Test
    fun `garbage player ydc is rejected`() {
        val dir = writeBundle()
        File(dir, "player.ydc").writeBytes(byteArrayOf(9, 9, 9, 9))
        val pack = PackRepository(tmp.root, engine).load("yugi")
        assertNull(pack.playerDeck)
    }

    @Test
    fun `pack without a player ydc keeps the starter null`() {
        writeBundle()
        val pack = PackRepository(tmp.root, engine).load("yugi")
        assertNull(pack.playerDeck)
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

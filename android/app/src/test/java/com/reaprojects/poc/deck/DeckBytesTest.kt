package com.reaprojects.poc.deck

import com.reaprojects.poc.fake.FakeEngine
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * LAN deck plumbing (S18/T55): a LAN duel starts from id lists, so both
 * the saved-deck path and the two single-player fallbacks (T24 starter,
 * random bundle deck) must resolve to ids the lobby can validate.
 */
class DeckBytesTest {

    private val engine = FakeEngine()

    @Test
    fun `main ids are read from a raw ydc`() {
        val ids = listOf(4, 8, 15, 16, 23, 42)
        assertArrayEquals(ids.toIntArray(), DeckBytes.mainIds(engine, rawYdc(ids)))
    }

    @Test
    fun `unparseable images yield null`() {
        assertNull(DeckBytes.mainIds(engine, ByteArray(0)))
        assertNull(DeckBytes.mainIds(engine, byteArrayOf(9, 9, 9)))
        assertNull(DeckBytes.mainIds(engine, rawYdc(emptyList())))
    }

    @Test
    fun `a validated saved deck wins over every fallback`() {
        val ids = intArrayOf(1, 2, 3)
        val resolved = DeckBytes.resolve(
            engine = engine,
            plan = PlayerDeckPlan.UseIds(ids),
            starterYdc = rawYdc(listOf(99)),
            randomYdc = { rawYdc(listOf(77)) },
        )
        assertArrayEquals(ids, resolved)
    }

    @Test
    fun `the pack starter is used when the saved deck was rejected`() {
        val resolved = DeckBytes.resolve(
            engine = engine,
            plan = PlayerDeckPlan.UseRandom("mazo inválido"),
            starterYdc = rawYdc(listOf(10, 11, 12)),
            randomYdc = { rawYdc(listOf(77)) },
        )
        assertArrayEquals(intArrayOf(10, 11, 12), resolved)
    }

    @Test
    fun `a random bundle deck is the last resort`() {
        val resolved = DeckBytes.resolve(
            engine = engine,
            plan = PlayerDeckPlan.UseRandom(null),
            starterYdc = null,
            randomYdc = { rawYdc(listOf(70, 71)) },
        )
        assertArrayEquals(intArrayOf(70, 71), resolved)
    }

    @Test
    fun `nothing parseable yields null instead of a phantom deck`() {
        val resolved = DeckBytes.resolve(
            engine = engine,
            plan = PlayerDeckPlan.UseRandom(null),
            starterYdc = byteArrayOf(1, 2),
            randomYdc = { byteArrayOf(3, 4) },
        )
        assertNull(resolved)
    }

    @Test
    fun `decode returns both the main and the fusion deck`() {
        // S19.3: the pack starter is the game's own Deck.ydc, which carries
        // a Fusion Deck block (40 main ids + [408] for yugi).
        val main = listOf(4, 8, 15, 16, 23, 42)
        val fusion = listOf(408)
        val decoded = DeckBytes.decode(engine, rawYdc(main, fusion))
        assertArrayEquals(main.toIntArray(), decoded!!.first)
        assertArrayEquals(fusion.toIntArray(), decoded.second)
    }

    @Test
    fun `decode reports an empty fusion deck for a main-only image`() {
        val decoded = DeckBytes.decode(engine, rawYdc(listOf(1, 2)))!!
        assertArrayEquals(intArrayOf(1, 2), decoded.first)
        assertEquals(0, decoded.second.size)
    }

    /** Raw .ydc: version 1 + 7 header bytes + three length-prefixed u16 blocks. */

    @Test
    fun `encode round trips through decode`() {
        val main = listOf(1, 2, 3)
        val fusion = listOf(408)
        val bytes = DeckBytes.encode(main.toIntArray(), fusion.toIntArray())
        val decoded = DeckBytes.decode(engine, bytes)
        assertNotNull(decoded)
        assertArrayEquals(main.toIntArray(), decoded!!.first)
        assertArrayEquals(fusion.toIntArray(), decoded.second)
    }

    private fun rawYdc(main: List<Int>, fusion: List<Int> = emptyList()): ByteArray {
        val out = ArrayList<Byte>()
        out.add(1)
        repeat(7) { out.add(0) }
        for (block in listOf(main, fusion, emptyList<Int>())) {
            out.add((block.size and 0xFF).toByte())
            out.add(((block.size shr 8) and 0xFF).toByte())
            for (id in block) {
                out.add((id and 0xFF).toByte())
                out.add(((id shr 8) and 0xFF).toByte())
            }
        }
        return out.toByteArray()
    }
}

package com.reaprojects.poc.deck

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DeckStoreTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val decksDir get() = File(tmp.root, "decks")

    @Test
    fun `round trip persists one json file per game`() {
        val store = DeckStore(decksDir)
        store.save("yugi", listOf(1, 2, 3))

        val file = File(decksDir, "yugi.json")
        assertTrue("deck file must live at decks/<game>.json", file.isFile)
        assertEquals(
            """{"format":1,"game":"yugi","cards":[1,2,3]}""",
            file.readText(Charsets.UTF_8),
        )

        val result = store.load("yugi")
        assertTrue("expected Loaded, got $result", result is LoadResult.Loaded)
        assertEquals(DeckModel(DeckModel.FORMAT, "yugi", listOf(1, 2, 3)), (result as LoadResult.Loaded).deck)
    }

    @Test
    fun `a file whose game field differs is returned as saved, never rewritten`() {
        decksDir.mkdirs()
        File(decksDir, "yugi.json")
            .writeText(DeckModel(DeckModel.FORMAT, "kaiba", listOf(101)).encode(), Charsets.UTF_8)

        val result = DeckStore(decksDir).load("yugi")
        assertTrue("expected Loaded, got $result", result is LoadResult.Loaded)
        val deck = (result as LoadResult.Loaded).deck
        assertEquals("the foreign game field must be surfaced", "kaiba", deck.game)
        assertEquals(listOf(101), deck.cards)

        // Surfacing: validated against the LOADING game's pool the illegal
        // ids reach the status line the user sees.
        val masks = mapOf(1 to 0b111, 101 to 0b110)
        val status = DeckValidator.deckStatusText(result, "yugi", masks, 0b001)
        assertTrue("status: $status", status.startsWith("Mazo inválido"))
        assertTrue("status: $status", status.contains("kaiba"))
        assertTrue("status: $status", status.contains("#101"))
    }

    @Test
    fun `a missing deck file reports missing`() {
        assertEquals(LoadResult.Missing, DeckStore(decksDir).load("joey"))
    }

    @Test
    fun `garbage content reports corrupt`() {
        decksDir.mkdirs()
        File(decksDir, "yugi.json").writeText("{not json at all", Charsets.UTF_8)
        assertEquals(LoadResult.Corrupt, DeckStore(decksDir).load("yugi"))
    }

    @Test
    fun `an unknown format version reports corrupt`() {
        decksDir.mkdirs()
        File(decksDir, "yugi.json")
            .writeText("""{"format":2,"game":"yugi","cards":[1]}""", Charsets.UTF_8)
        assertEquals(LoadResult.Corrupt, DeckStore(decksDir).load("yugi"))
    }
}

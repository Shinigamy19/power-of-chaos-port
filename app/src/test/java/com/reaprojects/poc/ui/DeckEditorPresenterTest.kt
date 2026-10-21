package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure list-building and tap rules of the deck editor (S6/S10): the
 * activity only wires these functions to Views.
 */
class DeckEditorPresenterTest {

    private val names = mapOf(1 to "Alpha", 2 to "Beta", 3 to "Gamma")
    private val poolIds = listOf(1, 2, 3)
    private val masks: Map<Int, Int> = buildMap { for (id in 1..45) put(id, 0b111) }
    private val yugiBit = 0b001

    // ------------------------------------------------------------------ rows

    @Test
    fun `rows show owned and deck copies and disable unowned cards`() {
        val rows = DeckEditorPresenter.rows(
            poolIds = poolIds, names = names,
            owned = mapOf(1 to 2), deckCounts = mapOf(1 to 1),
        )
        assertEquals(3, rows.size)
        assertEquals(DeckEditorRow(1, "Alpha", owned = 2, inDeck = 1, enabled = true), rows[0])
        assertEquals(DeckEditorRow(3, "Gamma", owned = 0, inDeck = 0, enabled = false), rows[2])
    }

    @Test
    fun `filter matches names case-insensitively`() {
        val rows = DeckEditorPresenter.rows(
            poolIds = poolIds, names = names,
            owned = mapOf(1 to 1, 2 to 1, 3 to 1),
            deckCounts = emptyMap(),
            query = "bet",
        )
        assertEquals(listOf(2), rows.map { it.id })
    }

    @Test
    fun `owned-only filter hides unowned cards but keeps them visible by default`() {
        val owned = mapOf(1 to 1)
        val default = DeckEditorPresenter.rows(poolIds, names, owned, emptyMap())
        assertEquals(listOf(1, 2, 3), default.map { it.id })  // progression stays visible
        val onlyOwned = DeckEditorPresenter.rows(poolIds, names, owned, emptyMap(), ownedOnly = true)
        assertEquals(listOf(1), onlyOwned.map { it.id })
    }

    // ------------------------------------------------------------------ taps

    @Test
    fun `adding a card increments the deck counts`() {
        val result = DeckEditorPresenter.add(emptyMap(), mapOf(1 to 2), 1)
        assertTrue(result is AddResult.Added)
        assertEquals(mapOf(1 to 1), (result as AddResult.Added).deckCounts)
    }

    @Test
    fun `the three-copy cap rejects with a Spanish message`() {
        val result = DeckEditorPresenter.add(mapOf(1 to 3), mapOf(1 to 5), 1)
        assertTrue(result is AddResult.Rejected)
        val message = (result as AddResult.Rejected).message
        assertTrue("message: $message", message.contains("3"))
    }

    @Test
    fun `owned copies below the cap also reject with the owned count`() {
        val result = DeckEditorPresenter.add(mapOf(1 to 2), mapOf(1 to 2), 1)
        assertTrue(result is AddResult.Rejected)
        val message = (result as AddResult.Rejected).message
        assertTrue("message: $message", message.contains("2"))
        assertTrue("message: $message", message.contains("posees"))
    }

    @Test
    fun `unowned cards cannot be added`() {
        val result = DeckEditorPresenter.add(emptyMap(), emptyMap(), 1)
        assertTrue(result is AddResult.Rejected)
        assertTrue("message: ${(result as AddResult.Rejected).message}", result.message.contains("No posees"))
    }

    @Test
    fun `removing decrements and the last copy drops the card`() {
        assertEquals(mapOf(1 to 1), DeckEditorPresenter.remove(mapOf(1 to 2), 1))
        assertEquals(emptyMap<Int, Int>(), DeckEditorPresenter.remove(mapOf(1 to 1), 1))
        assertEquals("absent id is a no-op", mapOf(2 to 1), DeckEditorPresenter.remove(mapOf(2 to 1), 1))
    }

    // -------------------------------------------------------------- deck list

    @Test
    fun `deck rows group counts by id in deck order`() {
        val deckCounts = linkedMapOf(3 to 1, 1 to 2)
        val rows = DeckEditorPresenter.deckRows(names, deckCounts)
        assertEquals(listOf(DeckCountRow(3, "Gamma", 1), DeckCountRow(1, "Alpha", 2)), rows)
    }

    // ---------------------------------------------------------------- header

    @Test
    fun `header shows count and validity for a valid deck`() {
        val cards = (1..13).flatMap { listOf(it, it, it) } + 14  // 40 cards
        assertEquals("40/40-60 · válido", DeckEditorPresenter.headerText(cards, masks, yugiBit))
    }

    @Test
    fun `header reports invalid with the reason`() {
        val header = DeckEditorPresenter.headerText(listOf(1, 1, 1), masks, yugiBit)
        assertTrue("header: $header", header.startsWith("3/40-60 · inválido"))
        assertTrue("header: $header", header.contains("3 cartas"))
        assertFalse("an invalid deck must not end with the plain valid marker", header.endsWith("· válido"))
    }
}

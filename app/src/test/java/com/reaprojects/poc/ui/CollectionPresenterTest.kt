package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure list-building of the collection screen (S10): pool section with
 * owned/unowned state, and the "other games" section proving forward-only
 * compatibility (owned elsewhere, unusable here).
 */
class CollectionPresenterTest {

    private val masks: Map<Int, Int> = mapOf(
        1 to 0b111, 2 to 0b111, 3 to 0b111,
        50 to 0b110,   // kaiba-only
        100 to 0b110,  // kaiba-only, owned by the player
        200 to 0b100,  // joey-only, owned by the player
    )
    private val names = mapOf(
        1 to "Alpha", 2 to "Beta", 3 to "Gamma",
        50 to "Kaiba Spare", 100 to "Kaiba Only", 200 to "Joey Only",
    )
    private val poolIds = listOf(1, 2, 3)
    private val owned = mapOf(1 to 2, 100 to 1, 200 to 3)
    private val yugiBit = 0b001

    // ------------------------------------------------------------ pool section

    @Test
    fun `pool rows mark owned copies and grey out unowned cards`() {
        val rows = CollectionPresenter.rows(poolIds, owned, masks, yugiBit, names)
        assertEquals(3, rows.size)
        val alpha = rows[0]
        assertEquals(CollectionRow(1, "Alpha", copies = 2, owned = true, availableHere = true,
            usableGames = listOf("Yugi the Destiny", "Kaiba the Revenge", "Joey the Passion")), alpha)
        val beta = rows[1]
        assertEquals(0, beta.copies)
        assertFalse(beta.owned)
        assertTrue(beta.availableHere)  // visible but locked: progression display
    }

    @Test
    fun `header counts owned pool cards against the pool size`() {
        assertEquals("Colección: 1/3", CollectionPresenter.headerText(poolIds.size, ownedInPool = 1))
    }

    // ---------------------------------------------------------- foreign section

    @Test
    fun `foreign section lists owned cards that lack the game bit`() {
        val rows = CollectionPresenter.foreignRows(owned, masks, yugiBit, names)
        assertEquals(listOf(100, 200), rows.map { it.id })  // sorted by id
        assertTrue(rows.all { it.owned && !it.availableHere })
        assertEquals("No disponible here means listing where it IS usable", 2, rows[0].usableGames.size)
    }

    @Test
    fun `cards usable in this game never appear in the foreign section`() {
        val rows = CollectionPresenter.foreignRows(owned, masks, yugiBit, names)
        assertFalse("id 1 carries the yugi bit", rows.any { it.id == 1 })
    }

    @Test
    fun `foreign owned ids unknown to every loaded pack still show`() {
        val rows = CollectionPresenter.foreignRows(mapOf(999 to 1), masks, yugiBit, names)
        assertEquals(listOf(999), rows.map { it.id })
        assertEquals(emptyList<String>(), rows[0].usableGames)
    }

    // -------------------------------------------------------------- game names

    @Test
    fun `usable game names derive from the mask bits`() {
        assertEquals(
            listOf("Yugi the Destiny", "Kaiba the Revenge", "Joey the Passion"),
            CollectionPresenter.gameNames(0b111),
        )
        assertEquals(listOf("Kaiba the Revenge", "Joey the Passion"), CollectionPresenter.gameNames(0b110))
        assertEquals(listOf("Yugi the Destiny"), CollectionPresenter.gameNames(0b001))
        assertEquals(emptyList<String>(), CollectionPresenter.gameNames(0))
    }

    // ------------------------------------------------- paging + counter (S11.5)

    @Test
    fun `page count fits the painted 9x5 grid and never drops below one`() {
        // 45 cells per page is the measured list_bg grid -> yugi's 155 cards = 4 pages
        // ("pág 1/4" in the reference screenshot).
        assertEquals(45, CollectionPresenter.PAGE_SIZE)
        assertEquals(4, CollectionPresenter.pageCount(155, CollectionPresenter.PAGE_SIZE))
        assertEquals(1, CollectionPresenter.pageCount(45, CollectionPresenter.PAGE_SIZE))
        assertEquals(2, CollectionPresenter.pageCount(46, CollectionPresenter.PAGE_SIZE))
        assertEquals(1, CollectionPresenter.pageCount(0, CollectionPresenter.PAGE_SIZE))
    }

    @Test
    fun `page slice walks the filtered pool rows in order and clamps`() {
        val rows = CollectionPresenter.rows(poolIds, owned, masks, yugiBit, names)
        val more = rows + rows.map { it.copy(id = it.id + 1000) }  // 6 rows -> 2 pages at size 3
        assertEquals(listOf(1, 2, 3), CollectionPresenter.pageSlice(more, 0, 3).map { it.id })
        assertEquals(listOf(1001, 1002, 1003), CollectionPresenter.pageSlice(more, 1, 3).map { it.id })
        assertEquals(listOf(1001, 1002, 1003), CollectionPresenter.pageSlice(more, 42, 3).map { it.id })
        assertEquals(listOf(1, 2, 3), CollectionPresenter.pageSlice(more, -1, 3).map { it.id })
        assertTrue(CollectionPresenter.pageSlice(emptyList<CollectionRow>(), 0, 45).isEmpty())
    }

    @Test
    fun `counter text renders owned over pool total`() {
        assertEquals("32 / 155", CollectionPresenter.counterText(32, 155))
        assertEquals("0 / 155", CollectionPresenter.counterText(0, 155))
    }
}

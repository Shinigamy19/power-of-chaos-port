package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
    fun `page count fits the painted 10x5 grid and never drops below one`() {
        // 50 cells per page is the measured list_bg grid -> yugi's 155 cards
        // = 4 pages, exactly the original screen's "1 / 4" (s9/kb_try.png).
        assertEquals(50, CollectionPresenter.PAGE_SIZE)
        assertEquals(4, CollectionPresenter.pageCount(155, CollectionPresenter.PAGE_SIZE))
        assertEquals(1, CollectionPresenter.pageCount(50, CollectionPresenter.PAGE_SIZE))
        assertEquals(2, CollectionPresenter.pageCount(51, CollectionPresenter.PAGE_SIZE))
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
    fun `counter text renders owned over pool total like the original`() {
        // Recording of the original: "32/155" (no spaces), alternating with "20.6%".
        assertEquals("32/155", CollectionPresenter.counterText(32, 155))
        assertEquals("0/155", CollectionPresenter.counterText(0, 155))
    }

    @Test
    fun `the counter alternates with the owned percentage at one decimal`() {
        assertEquals("20.6%", CollectionPresenter.percentText(32, 155))
        assertEquals("0.0%", CollectionPresenter.percentText(0, 155))
        assertEquals("100.0%", CollectionPresenter.percentText(155, 155))
        assertEquals("0.0%", CollectionPresenter.percentText(0, 0))
    }

    @Test
    fun `symbol strip spans follow the list_scene widths for slash dot and percent`() {
        // list_scene: get_symbol "/.%", 2 digits of width each - yugi 110520 = 11+5+20 = 36 px strip.
        val widths = Triple(11, 5, 20)
        assertEquals(0 to 11, CollectionPresenter.symbolSpan('/', widths))
        assertEquals(11 to 5, CollectionPresenter.symbolSpan('.', widths))
        assertEquals(16 to 20, CollectionPresenter.symbolSpan('%', widths))
        assertNull(CollectionPresenter.symbolSpan('x', widths))
        // kaiba perce_symbol 060612 and joey get_symbol 130916 also add up to their strip widths.
        assertEquals(12 to 12, CollectionPresenter.symbolSpan('%', Triple(6, 6, 12)))
        assertEquals(22 to 16, CollectionPresenter.symbolSpan('%', Triple(13, 9, 16)))
    }

    @Test
    fun `the detail stats line pads ATK and DEF to four characters like the original`() {
        assertEquals("ATK/ 500 DEF/1100", CollectionPresenter.statsLine(500, 1100))
        assertEquals("ATK/1200 DEF/ 800", CollectionPresenter.statsLine(1200, 800))
    }

    @Test
    fun `kaiba page count is ten for its 466 card pool at 50 per page`() {
        // 466/50 = 9.32 -> 10 pages. The earlier "1 / 11" on device came
        // from the 45-cell 9x5 grid; with the measured ten-column grid it
        // matches the original's page math.
        assertEquals(10, CollectionPresenter.pageCount(466, CollectionPresenter.PAGE_SIZE))
    }

    // ------------------------------------------------- digit strips (T16)

    @Test
    fun `digit strips slice into ten uniform cells reproducing the measured glyph spans`() {
        // T16 PIL column probe of the six packed strips: every glyph's
        // ink stays inside its uniform width/10 cell, so uniform slicing
        // reproduces the per-game span tables below EXACTLY. Kaiba's
        // page_font is the T13-flagged "irregular" strip (ink runs
        // 1-17/22-31/.../163-179 of 180): the runs are IRREGULAR INK
        // inside REGULAR 18px cells (each run is contained in its
        // digit's cell), so width/10 slicing is correct there too.
        // Merged-run strips (yugi/joey page_font, yugi/joey get_font)
        // were verified digit-by-digit via per-cell crop reads; their
        // tables record the split points the cells reproduce.
        val tables = mapOf(
            "yugi page_font" to Triple(
                150, 15,
                listOf(1 to 14, 16 to 29, 30 to 44, 46 to 59, 60 to 74, 75 to 89, 91 to 104, 105 to 119, 120 to 134, 135 to 149),
            ),
            "yugi get_font" to Triple(120, 12, (0..9).map { it * 12 to it * 12 + 11 }),
            "kaiba page_font" to Triple(
                180, 18,
                listOf(1 to 17, 22 to 31, 37 to 53, 55 to 71, 76 to 89, 91 to 107, 109 to 125, 133 to 143, 145 to 161, 163 to 179),
            ),
            "kaiba perce_font" to Triple(80, 8, (0..9).map { it * 8 + 1 to it * 8 + 7 }),
            "joey page_font" to Triple(
                120, 12,
                listOf(1 to 10, 13 to 21, 24 to 34, 37 to 47, 48 to 59, 61 to 71, 72 to 82, 85 to 95, 96 to 107, 108 to 119),
            ),
            "joey get_font" to Triple(140, 14, (0..9).map { it * 14 to it * 14 + 13 }),
        )
        for ((strip, spec) in tables) {
            val (width, cell, extents) = spec
            assertEquals("$strip cell width", cell, CollectionPresenter.digitCellWidth(width))
            extents.forEachIndexed { digit, ink ->
                assertTrue(
                    "$strip digit $digit ink ${ink.first} starts inside cell ${digit * cell}",
                    ink.first >= digit * cell,
                )
                assertTrue(
                    "$strip digit $digit ink ${ink.second} ends inside cell ${digit * cell + cell - 1}",
                    ink.second <= digit * cell + cell - 1,
                )
            }
        }
    }

    @Test
    fun `page digits center on the list scene anchor inside the painted box`() {
        // The painted page boxes only fit the strips when the anchor y
        // is the strip's vertical CENTER: yugi's box interior is
        // y553-571 (top-anchoring at 561 hung the 19px digits 9px below
        // the box) and joey's hazard plate interior is y560-588 (21px
        // digits at top-576 spilled below); kaiba ships no box.
        assertEquals(552, CollectionPresenter.digitTop(561, 19))   // yugi page_font 150x19
        assertEquals(556, CollectionPresenter.digitTop(559, 7))    // kaiba page_font 180x7
        assertEquals(566, CollectionPresenter.digitTop(576, 21))   // joey page_font 120x21
    }

    @Test
    fun `strip key detection keys the measured chroma backgrounds`() {
        // T16 corner probe of the six strips: yugi page_font/get_font
        // and kaiba perce_font sit on #00FF00 green; kaiba page_font on
        // #FF0000 red with the "9" glyph ink touching ONE corner (3-of-4
        // agreement must still key); joey page_font on #E40000; joey
        // get_font on #8DD4FF light blue.
        //
        // T16b (device regression): the decision must filter samples to
        // the CHROMA palette BEFORE the majority — ChromeArt samples
        // 2x2 corner BLOCKS and kaiba's perce_font glyphs touch the
        // strip edges (ink runs 1-7 of every 8px cell, all 10 rows), so
        // its corner blocks yield exactly 8 green samples + 8 white-ink
        // samples. The old all-samples majority called that "no
        // majority" -> the strip stayed PLAIN on device and the green
        // screen rendered as a halo around every counter digit
        // (`t16_kaiba_counter.png`). Chroma-only majority keys it.
        fun corners(rgb: Int, ink: Int = rgb) = IntArray(16) { i ->
            if (i < 4) ink else rgb   // one corner (TL) carries glyph ink
        }
        assertEquals(0x00FF00, CollectionPresenter.stripKey(corners(0x00FF00)))
        assertEquals(0xFF0000.toInt(), CollectionPresenter.stripKey(corners(0xFF0000.toInt(), 0xFCB376)))
        assertEquals(0xE40000, CollectionPresenter.stripKey(corners(0xE40000)))
        assertEquals(0x8DD4FF, CollectionPresenter.stripKey(corners(0x8DD4FF)))
        // Kaiba perce_font's REAL corner-sample shape (2x2 blocks: two
        // green corners, two white-ink corners) -> green, the T16b pin.
        assertEquals(
            "kaiba perce_font: 8 green + 8 white ink must still key green",
            0x00FF00,
            CollectionPresenter.stripKey(IntArray(16) { if (it < 8) 0x00FF00 else 0xFFFFFF }),
        )
        assertNull(
            "no chroma sample at all -> plain strip",
            CollectionPresenter.stripKey(IntArray(16) { 0x123456 }),
        )
        assertNull(
            "two known keys split evenly -> plain strip",
            CollectionPresenter.stripKey(IntArray(16) { if (it < 8) 0x00FF00 else 0xFF00FF.toInt() }),
        )
    }
}

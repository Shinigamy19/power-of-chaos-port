package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * S11.4/S11.5 frame geometry: the two re-skinned screens compose in the
 * virtual 800x600 frame under the L38 full-bleed per-axis transform, the
 * same policy as the duel screen. Every rect here is pinned against its
 * evidence source (asset size, `list_bg.bmp` painted-cell pixel scan, or
 * the `deck_c`/`list` `.txt` coordinate configs).
 */
class S11FrameTest {

    // -------------------------------------------------- collection grid (S11.5)

    @Test
    fun `grid cells sit on the painted list_bg cells`() {
        // Pixel scan of list_bg.bmp: first cell border (230,108), cell 50x71,
        // pitch 55x87; card_waku_s in list_scene.txt confirms origin 230108.
        assertEquals(FrameRect(230f, 108f, 280f, 179f), CollectionFrame.cellRect(0, 0))
        assertEquals(FrameRect(285f, 108f, 335f, 179f), CollectionFrame.cellRect(1, 0))
        assertEquals(FrameRect(725f, 108f, 775f, 179f), CollectionFrame.cellRect(9, 0))   // col 10, last border x=725
        assertEquals(FrameRect(230f, 456f, 280f, 527f), CollectionFrame.cellRect(0, 4))   // row 5, last border y=527
    }

    @Test
    fun `page size is the full painted 10x5 grid`() {
        // Original screen `s9/kb_try.png`: ten card columns, "1 / 4" for 155 cards.
        assertEquals(50, CollectionFrame.PAGE_SIZE)
        assertEquals(CollectionFrame.PAGE_SIZE, CollectionFrame.GRID_COLS * CollectionFrame.GRID_ROWS)
    }

    @Test
    fun `hit testing maps points into cells and rejects the gaps`() {
        assertEquals(0, CollectionFrame.cellIndex(231f, 109f))
        assertEquals(4, CollectionFrame.cellIndex(450f, 140f))    // first cell of a row-1 column
        assertEquals(48, CollectionFrame.cellIndex(719f, 526f))   // bottom-right of the 10-wide grid
        assertEquals(49, CollectionFrame.cellIndex(730f, 526f))   // its tenth column
        // Gaps between cells (measured pitch - cell size) are un-hittable.
        assertNull(CollectionFrame.cellIndex(282f, 140f))          // 2px gutter after col 0
        assertNull(CollectionFrame.cellIndex(240f, 187f))          // 16px gutter after row 0
        assertNull(CollectionFrame.cellIndex(100f, 300f))          // outside the grid (left panel)
    }

    @Test
    fun `the selection frame stays centered on the selected cell`() {
        // 58x80 frame re-centered on the cell so the aspect lock hugs the
        // tile (list_scene.txt anchors the original at 230108; see S11Frame).
        val frame = CollectionFrame.selectionFrame(0)
        assertEquals(58f, frame.width, 0.01f)
        assertEquals(80f, frame.height, 0.01f)
        val cell = CollectionFrame.cellRect(0, 0)
        assertEquals((cell.left + cell.right) / 2f, (frame.left + frame.right) / 2f, 0.01f)
        assertEquals((cell.top + cell.bottom) / 2f, (frame.top + frame.bottom) / 2f, 0.01f)
        // Index 21 = row 2, column 1 of the 10-wide grid.
        val cell21 = CollectionFrame.cellRect(1, 2)
        val frame21 = CollectionFrame.selectionFrame(21)
        assertEquals((cell21.left + cell21.right) / 2f, (frame21.left + frame21.right) / 2f, 0.01f)
        assertEquals((cell21.top + cell21.bottom) / 2f, (frame21.top + frame21.bottom) / 2f, 0.01f)
    }

    @Test
    fun `navigation rects match the configured arrow art positions`() {
        // yugi list_scene.txt: pe_yaji_l1 368537, pe_yaji_r1 553537 (art 89x50),
        // back_on/off 695007 (art 96x65).
        assertEquals(FrameRect(368f, 537f, 457f, 587f), CollectionFrame.pagePrev)
        assertEquals(FrameRect(553f, 537f, 642f, 587f), CollectionFrame.pageNext)
        assertEquals(FrameRect(695f, 7f, 791f, 72f), CollectionFrame.backButton("yugi"))
    }

    // ----------------------------------------------------- deck editor (S11.4)

    @Test
    fun `deck tiles stay clear of the painted deck piles`() {
        // S19.1: kabegami_c.bmp 467x600 stretched to the 800-wide frame puts
        // the painted Deck / SideDeck / FusionDeck piles at x 617..788
        // (360 * 800/467 = 617) and y 341..600. Tiles are 6x4 at pitch
        // 64x89 from (230,84), so the last column ends at x=610.
        assertEquals(FrameRect(230f, 84f, 290f, 162f), DeckEditorFrame.tileRect(0, 0))
        assertEquals(FrameRect(550f, 84f, 610f, 162f), DeckEditorFrame.tileRect(5, 0))
        val last = DeckEditorFrame.tileRect(5, 3)
        assertEquals(610f, last.right)
        assertEquals(429f, last.bottom)
        assertTrue("grid must never enter the painted piles (x>=617)", last.right < 617f)
        assertEquals(24, DeckEditorFrame.PAGE_SIZE)
        assertEquals(DeckEditorFrame.GRID_COLS * DeckEditorFrame.GRID_ROWS, DeckEditorFrame.PAGE_SIZE)
    }

    @Test
    fun `deck header bands are disjoint and stay inside the frame`() {
        // S19.2: the old status band was 418..1058 (640 wide on an 800
        // frame) and its second line was clipped at the band edge.
        val title = DeckEditorFrame.headerTitle
        val status = DeckEditorFrame.headerStatus
        val legend = DeckEditorFrame.headerLegend
        assertTrue("title must end before the status band", title.right <= status.left)
        assertTrue("status must end before the legend", status.right <= legend.left)
        assertTrue("legend must stay inside the frame", legend.right <= 800f)
        assertEquals("all three bands share the header strip", title.top, status.top)
        assertEquals(title.top, legend.top)
        assertEquals(title.bottom, status.bottom)
        assertTrue("status band must fit a two-line message", status.width >= 320f)
        assertTrue("bands must stay in the header", title.bottom <= DeckEditorFrame.GRID_Y0)
    }

    @Test
    fun `deck list panel keeps its measured kaban dimensions`() {
        // kaban.bmp is 189x600 (kaban_list.txt first entry); right.bmp 31x600
        // is its scrollbar, placed right of the panel -> browser starts x=230.
        assertEquals(FrameRect(0f, 0f, 189f, 600f), DeckEditorFrame.deckListPanel)
        assertEquals(FrameRect(189f, 0f, 220f, 600f), DeckEditorFrame.listScrollbar)
        assertTrue("browser must start right of the scrollbar", DeckEditorFrame.GRID_X0 >= 220f)
        // Content clip: below the Export/Import buttons (btn coords y<=87),
        // above the Back button (btn_back y=553).
        val clip = DeckEditorFrame.listContent
        assertTrue("clip starts under the buttons", clip.top >= 88f)
        assertTrue("clip ends above Back", clip.bottom <= 553f)
    }

    @Test
    fun `browser control rects stay in frame and do not overlap the tiles`() {
        val tabs = DeckEditorFrame.tabRect(0)
        val pager = DeckEditorFrame.pagePrev
        assertTrue(tabs.bottom <= DeckEditorFrame.GRID_Y0)
        assertTrue(pager.top >= DeckEditorFrame.GRID_Y0 + DeckEditorFrame.GRID_ROWS * DeckEditorFrame.TILE_PITCH_Y)
        assertTrue("buttons stay inside the 800x600 frame", DeckEditorFrame.buttonSave.right <= 800f)
        assertTrue(DeckEditorFrame.buttonSave.bottom <= 600f)
    }

    // ----------------------------------------------------- L38 aspect lock math

    @Test
    fun `aspect-locked tile keeps uniform sy scale under the per-axis transform`() {
        // 2400x1080 -> sx=3.0, sy=1.8 (the numbers L38 pins). A locked element's
        // NET rect is width*sy by height*sy around the stretched center.
        val cell = CollectionFrame.cellRect(0, 0)                 // 50x71 at (230,108)
        val locked = DuelLayout.aspectLockedRect(2400, 1080, cell)
        assertEquals(50f * 1.8f, locked.width, 0.01f)            // uniform sy, not sx
        assertEquals(71f * 1.8f, locked.height, 0.01f)
        assertEquals(255f * 3f, (locked.left + locked.right) / 2f, 0.01f)   // center stretches by sx
        assertEquals(143.5f * 1.8f, (locked.top + locked.bottom) / 2f, 0.01f)
        // Portrait-ish width keeps the aspect: ratio equals the frame ratio.
        assertEquals(50f / 71f, locked.width / locked.height, 0.001f)
        val tile = DeckEditorFrame.tileRect(2, 1)
        val lockedTile = DuelLayout.aspectLockedRect(2400, 1080, tile)
        assertEquals(tile.width / tile.height, lockedTile.width / lockedTile.height, 0.001f)
    }

    @Test
    fun `transform exposes the per-axis scale the screens reuse`() {
        val t = FrameMapper.compute(2400, 1080)
        assertEquals(3f, t.sx, 0f)
        assertEquals(1.8f, t.sy, 0f)
        assertEquals(0.6f, t.aspectCounter, 0.001f)
        assertEquals(100f, t.toFrameX(300f), 0.01f)      // inverse per axis
        assertEquals(100f, t.toFrameY(180f), 0.01f)
        assertFalse(t.toFrameX(1f) == t.toFrameY(1f))     // per-axis, not uniform
    }
}

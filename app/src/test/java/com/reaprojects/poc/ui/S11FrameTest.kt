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
        // S19.17 measured on the original capture: full cards 39x68 at
        // pitch 39x95, span x266-656, y26-379 (4 rows = 40/page).
        assertEquals(FrameRect(266f, 26f, 305f, 94f), DeckEditorFrame.tileRect(0, 0))
        assertEquals(FrameRect(617f, 26f, 656f, 94f), DeckEditorFrame.tileRect(9, 0))
        val last = DeckEditorFrame.tileRect(9, 3)
        assertEquals(656f, last.right)
        assertEquals(379f, last.bottom)
        assertEquals(40, DeckEditorFrame.PAGE_SIZE)
        assertEquals(DeckEditorFrame.GRID_COLS * DeckEditorFrame.GRID_ROWS, DeckEditorFrame.PAGE_SIZE)
    }

    @Test
    fun `deck title sits top-left over the kaban panel`() {
        // Original capture: dark banner top-left (x 18..219, y 8..54),
        // x-disjoint from the grid (x>=266).
        val title = DeckEditorFrame.headerTitle
        assertEquals(FrameRect(18f, 8f, 219f, 54f), title)
        assertTrue("title must stay over the left panel", title.right <= 220f)
        assertTrue("title must clear the grid", title.right <= DeckEditorFrame.GRID_X0)
        assertTrue("title inside frame", title.bottom <= 600f)
    }

    @Test
    fun `counter strip sits between the scrollbar and the grid`() {
        // S19.31: the capsules are painted in `kabegami_c`; these rects
        // must land on its plates (art y 75-99, 122-146, 169-193,
        // 216-240, 263-287, pitch 47) plus the total at 354-378.
        assertEquals(FrameRect(222f, 53f, 256f, 100f), DeckEditorFrame.counterRow(0))
        assertEquals(FrameRect(222f, 75f, 256f, 100f), DeckEditorFrame.counterPlate(0))
        assertEquals(75f, DeckEditorFrame.counterPlate(0).top)
        assertEquals(122f, DeckEditorFrame.counterPlate(1).top)
        assertEquals(169f, DeckEditorFrame.counterPlate(2).top)
        assertEquals(216f, DeckEditorFrame.counterPlate(3).top)
        assertEquals(263f, DeckEditorFrame.counterPlate(4).top)
        assertEquals(354f, DeckEditorFrame.counterTotalPlate.top)
        assertEquals(460f, DeckEditorFrame.sideCount.top)
        assertEquals(566f, DeckEditorFrame.fusionCount.top)
        val last = DeckEditorFrame.counterRow(DeckEditorFrame.COUNTER_ROWS - 1)
        assertTrue("strip ends before the total row", last.bottom <= DeckEditorFrame.counterTotal.top)
        assertTrue("strip clears the scrollbar visually", DeckEditorFrame.COUNTER_X0 >= 220f)
        assertTrue("strip clears the grid", DeckEditorFrame.COUNTER_X1 <= DeckEditorFrame.GRID_X0)
        assertTrue("total inside frame", DeckEditorFrame.counterTotal.bottom <= 600f)
    }

    @Test
    fun `deck list panel keeps its measured kaban dimensions`() {
        // kaban.bmp is 189x600 (kaban_list.txt first entry); right.bmp 31x600
        // is its scrollbar, a thin strip over the items region only -> counter strip x=224.
        assertEquals(FrameRect(0f, 0f, 189f, 600f), DeckEditorFrame.deckListPanel)
        assertEquals(FrameRect(203f, 386f, 221f, 540f), DeckEditorFrame.listScrollbar)
        assertTrue("browser must start right of the scrollbar", DeckEditorFrame.GRID_X0 >= 224f)
        // Content clip covers the vortex + brown panel (detail while open).
        val clip = DeckEditorFrame.listContent
        assertTrue("clip starts under the buttons", clip.top >= 88f)
        assertTrue("clip inside frame", clip.bottom <= 600f)
    }

    @Test
    fun `browser control rects stay in frame and do not overlap the tiles`() {
        val save = DeckEditorFrame.buttonSave
        assertTrue("GUARDAR stays inside the 800x600 frame", save.right <= 800f)
        assertTrue(save.bottom <= 600f)
        // GUARDAR stacks above Atrás on the left panel, inside the brown panel.
        assertTrue("GUARDAR stays on the kaban column", save.left >= 0f && save.right <= 220f)
        // Pager runs horizontally under the grid (the right edge is the
        // detail stat column, S19.12); it must start below the tiles.
        val gridBottom = DeckEditorFrame.GRID_Y0 + DeckEditorFrame.GRID_ROWS * DeckEditorFrame.TILE_PITCH_Y
        assertTrue("pager stays clear of the tiles", DeckEditorFrame.pagePrev.top >= gridBottom)
        assertTrue("pager inside the frame", DeckEditorFrame.pageNext.right <= 800f && DeckEditorFrame.pageNext.bottom <= 600f)
        assertTrue("toggles stay inside the frame", DeckEditorFrame.lateralToggle.right <= 800f && DeckEditorFrame.attrGems.bottom <= 600f)
        // S19.36: the filter UI is the original's centred 385x121 modal.
        val panel = DeckEditorFrame.filterPanel
        assertEquals(385f, panel.width)
        assertEquals(121f, panel.height)
        assertTrue(
            "filter modal inside the frame",
            panel.left >= 0f && panel.top >= 0f && panel.right <= 800f && panel.bottom <= 600f,
        )
        for (index in 0 until 6) {
            val slot = DeckEditorFrame.filterSlotRect(index)
            assertTrue(
                "filter slot $index stays inside the modal",
                slot.left >= panel.left && slot.right <= panel.right &&
                    slot.top >= panel.top && slot.bottom <= panel.bottom,
            )
        }
        // S19.36: the seven attribute orbs (TODOS + 6 attributes) + ABC
        // button sit in a row top-right above the deck list, clear of the
        // swap arrows, the grid tiles, the scrollbar strip and the panel.
        assertTrue("gems stay clear of the swap arrows", DeckEditorFrame.attrGems.top >= DeckEditorFrame.lateralToggle.bottom)
        assertTrue("gems stay clear of the grid tiles", DeckEditorFrame.attrGems.left >= 656f)
        assertTrue("gems stay clear of the scrollbar strip", DeckEditorFrame.attrGems.right <= DeckEditorFrame.rightScrollbar.left)
        for (index in 0 until 7) {
            val gem = DeckEditorFrame.attrGemRect(index)
            assertEquals(11f, gem.width, 0.01f)
            assertTrue(
                "gem $index stays inside the gems row",
                gem.left >= DeckEditorFrame.attrGems.left && gem.right <= DeckEditorFrame.attrGems.right &&
                    gem.top >= DeckEditorFrame.attrGems.top && gem.bottom <= DeckEditorFrame.attrGems.bottom,
            )
        }
        // S19.36: the ABC button sits after the 7 orbs, still inside the row.
        val abc = DeckEditorFrame.abcBtnRect()
        assertEquals(20f, abc.width, 0.01f)
        assertTrue(
            "ABC button stays inside the gems row after the orbs",
            abc.left >= DeckEditorFrame.attrGemRect(6).right && abc.right <= DeckEditorFrame.attrGems.right,
        )
    }

    @Test
    fun `detail stat column sits right of the grid with its scrollbar strip`() {
        // S19.12: the original's right column (kaban_detail + detail_bar).
        val panel = DeckEditorFrame.detailPanel
        assertEquals(FrameRect(690f, 64f, 800f, 600f), panel)
        assertTrue("panel inside frame", panel.right <= 800f && panel.bottom <= 600f)
        // The grid ends at x = GRID_X0 + 9*39 + 39 = 656; the column
        // starts right of it (gutter, no overlap with tiles).
        val gridRight = DeckEditorFrame.GRID_X0 + 9 * DeckEditorFrame.TILE_PITCH_X + DeckEditorFrame.TILE_W
        assertTrue("panel clears the grid", panel.left >= gridRight)
        // Scrollbar arrows are the native 16x14 bar_up/bar_down art size.
        assertEquals(16f, DeckEditorFrame.detailScrollUp.width, 0.01f)
        assertEquals(14f, DeckEditorFrame.detailScrollUp.height, 0.01f)
        assertTrue("arrows inside panel", DeckEditorFrame.detailScrollUp.left >= panel.left && DeckEditorFrame.detailScrollDown.bottom <= panel.bottom)
        assertTrue("track between arrows", DeckEditorFrame.detailTrack.top >= DeckEditorFrame.detailScrollUp.bottom && DeckEditorFrame.detailTrack.bottom <= DeckEditorFrame.detailScrollDown.top)
        // Panel shows ~9-10 rows like the original (pitch measured 56px).
        val visibleRows = (panel.height - 0f) / DeckEditorFrame.DETAIL_ROW_PITCH
        assertTrue("panel shows 9-10 rows (original look)", visibleRows >= 9f && visibleRows < 11f)
    }

    @Test
    fun `art dialogs sit in frame with their buttons inside the windows`() {
        // S19.14: success window centered 386x88, warning at (53,45) per
        // warning.txt. Button coords are window-relative (parsed dlg configs).
        val success = DeckDialogFrame.successWindow
        assertEquals(386f, success.width, 0.01f)
        assertEquals(88f, success.height, 0.01f)
        assertEquals(207f, success.left, 0.01f)   // centered in 800x600
        assertEquals(256f, success.top, 0.01f)
        val ok = DeckDialogFrame.successOk
        assertTrue("OK inside success window", ok.left >= success.left && ok.right <= success.right && ok.top >= success.top && ok.bottom <= success.bottom)
        assertEquals(75f, ok.width, 0.01f)        // native 75x20 button art
        assertEquals(20f, ok.height, 0.01f)

        val warning = DeckDialogFrame.warningWindow
        assertEquals(FrameRect(53f, 45f, 397f, 237f), warning)
        val msg = DeckDialogFrame.warningMessage
        assertTrue("message inside warning window", msg.left >= warning.left && msg.right <= warning.right && msg.top >= warning.top && msg.bottom <= warning.bottom)
        val wok = DeckDialogFrame.warningOk
        assertTrue("warning OK inside window", wok.left >= warning.left && wok.right <= warning.right && wok.bottom <= warning.bottom)
        val force = DeckDialogFrame.warningForce
        assertTrue("Guardar igual inside window", force.left >= warning.left && force.right <= warning.right && force.bottom <= warning.bottom)
        assertTrue("windows inside the 800x600 frame", success.right <= 800f && warning.bottom <= 600f)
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

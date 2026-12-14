package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * T11c/S11 (L31 exact parity, L38 amended to FULL-BLEED): the duel screen
 * composes inside a virtual 800x600 frame mapped onto the view with
 * PER-AXIS scale (sx = w/800, sy = h/600, no letterbox offsets). Every
 * element sits at the coordinates measured from the original game's
 * 800x600 live capture, so the mapping view<->frame must be exact,
 * round-trip stable and - per axis - invertible for hit testing.
 *
 * Spec-change note (L38): the letterbox assertions these tests replaced
 * pinned s = min(w/800, h/600) + centering offsets (480/795). They are
 * edited IN PLACE to the sanctioned per-axis math; the round-trip and
 * DuelFrame geometry blocks keep their structure untouched.
 */
class FrameMapperTest {

    private val eps = 0.001f

    @Test
    fun `landscape 2400x1080 maps per axis 3_0 by 1_8 with no letterbox`() {
        val t = FrameMapper.compute(2400, 1080)
        assertEquals(3.0f, t.sx, eps)
        assertEquals(1.8f, t.sy, eps)
        // L38 full-bleed: zero offsets - the frame corners land exactly
        // on the view edges (the letterbox build had 480 px bars here).
        assertEquals(0f, t.toViewX(0f), eps)
        assertEquals(2400f, t.toViewX(800f), eps)
        // Per-axis hit inverse: screen -> frame divides by EACH axis.
        // The old uniform math gave (720-480)/1.8 = 133.33 for x; the
        // per-axis result 720/3.0 = 240 is pinned here.
        assertEquals(240f, t.toFrameX(720f), eps)
        assertEquals(500f, t.toFrameY(900f), eps)
    }

    @Test
    fun `stats divider is line bmp at 7_512 and stats start at 514`() {
        // T20: measured on the captures with a monster in the panel
        // (`s9/o_now.png`): a 177-wide pure-white row at y=512 (x 7..183,
        // exactly line.bmp's 177 px) and the stats text at y 515..523.
        // `s9/orig_c.png` (spell) has NEITHER - the divider is monsters
        // only, and the divider sits ABOVE the stats line.
        val d = DuelFrame.DETAIL_STATS_DIVIDER
        assertEquals(177f, d.width, eps)
        assertEquals(7f, d.left, eps)
        assertEquals(512f, d.top, eps)
        assertTrue(d.bottom <= 514f)
        assertEquals(514f, DuelFrame.DETAIL_STATS_TOP, eps)
        // The divider never overlaps the description block above it.
        assertTrue(d.top >= DuelFrame.DETAIL_DESC_BOTTOM)
    }

    @Test
    fun `stats line is right anchored like the original`() {
        // Both original samples end their stats ink at x=179, so the box
        // runs 6..179 and the view right-aligns the text inside it; the
        // divider (7..184) wraps the line from the outside.
        assertEquals(179f, DuelFrame.DETAIL_STATS_RIGHT, eps)
        assertTrue(DuelFrame.DETAIL_STATS_RIGHT < DuelFrame.DETAIL_STATS_DIVIDER.right)
    }

    @Test
    fun `native 800x600 is identity`() {
        val t = FrameMapper.compute(800, 600)
        assertEquals(1f, t.sx, eps)
        assertEquals(1f, t.sy, eps)
        assertEquals(1f, t.aspectCounter, eps)
        assertEquals(123f, t.toViewX(123f), eps)
        assertEquals(456f, t.toViewY(456f), eps)
    }

    @Test
    fun `portrait 1080x2400 maps per axis 1_35 by 4_0`() {
        val t = FrameMapper.compute(1080, 2400)
        assertEquals(1.35f, t.sx, eps)
        assertEquals(4.0f, t.sy, eps)
        // No letterbox bars: the frame fills the view corner to corner.
        assertEquals(0f, t.toViewX(0f), eps)
        assertEquals(0f, t.toViewY(0f), eps)
        // Per-axis inverse differs from the old uniform math:
        // old (400-795)/1.35 = -292.6, new 400/4.0 = 100.
        assertEquals(100f, t.toFrameY(400f), eps)
    }

    @Test
    fun `aspect counter is sy over sx so the net scale is uniform`() {
        // L38: aspect-locked children set scaleX = counter about their
        // center -> net x-scale = counter * sx must equal sy (uniform
        // aspect at the height-based scale).
        val land = FrameMapper.compute(2400, 1080)
        assertEquals(0.6f, land.aspectCounter, eps)
        assertEquals(land.sy, land.aspectCounter * land.sx, eps)
        val port = FrameMapper.compute(1080, 2400)
        assertEquals(4f / 1.35f, port.aspectCounter, eps)
        assertEquals(port.sy, port.aspectCounter * port.sx, eps)
    }

    @Test
    fun `frame to view and back round-trips every sampled point`() {
        val t = FrameMapper.compute(2400, 1080)
        for (p in listOf(
            0f to 0f, 799.5f to 599.5f, 400f to 300f, 118f to 600f, 137f to 60f,
        )) {
            val viewX = t.toViewX(p.first)
            val viewY = t.toViewY(p.second)
            assertEquals("x round-trip ${p.first}", p.first, t.toFrameX(viewX), eps)
            assertEquals("y round-trip ${p.second}", p.second, t.toFrameY(viewY), eps)
        }
    }

    @Test
    fun `frame corners fill the whole view - full bleed`() {
        val t = FrameMapper.compute(1920, 1080) // sx 2.4, sy 1.8 - no bars
        assertEquals(0f, t.toViewX(0f), eps)
        assertEquals(1920f, t.toViewX(800f), eps)
        assertEquals(0f, t.toViewY(0f), eps)
        assertEquals(1080f, t.toViewY(600f), eps)
    }

    // ------------------------------------------------ DuelFrame geometry

    @Test
    fun `zone grid covers the measured original coordinates`() {
        // T11c-cal2 re-measurement of the painted grid (2x crop of
        // s9/orig_title.png): gold frame band 326..330, painted cells
        // from x=330 with borders at 407/485/560/638/717 -> pitch 77.4;
        // row tops 87 (opp S/T), 189 (opp monsters), 307 (my monsters),
        // 406 (my S/T); zone height 96 keeps the inter-row seams
        // un-hittable.
        val mine = DuelFrame.zoneRect(player = 0, zone = 0, monsterRow = true)
        assertEquals(330f, mine.left, eps)
        assertEquals(307f, mine.top, eps)
        assertEquals(407.4f, mine.right, eps)
        assertEquals(403f, mine.bottom, eps)
        // Opponent S/T zone 5 spans the right edge of the grid.
        val oppSt = DuelFrame.zoneRect(player = 1, zone = 4, monsterRow = false)
        assertEquals(639.6f, oppSt.left, eps)
        assertEquals(87f, oppSt.top, eps)
        assertEquals(717f, oppSt.right, eps)
    }

    @Test
    fun `zone card sprites draw at the measured native 50x72 placement`() {
        // T28, measured on s10/orig_c_frame.png (original demo with cards
        // in zone): face-up monster in MY_MON zone 1 at (343..394,
        // 315..387) - 50x72 native, centred on the slot X centre, bottom
        // 16 px above the slot (the ATK/DEF lane measured at 387..401);
        // face-up spell in MY_ST zone 1 at (344..394, 424..496) - bottom
        // 6 px above the slot.
        val mon = DuelFrame.zoneRect(0, 0, monsterRow = true)
        val monCard = DuelFrame.zoneCardRect(mon, withStats = true)
        assertEquals(343.7f, monCard.left, 0.01f)
        assertEquals(315f, monCard.top, eps)
        assertEquals(393.7f, monCard.right, 0.01f)
        assertEquals(387f, monCard.bottom, eps)
        assertEquals(50f, monCard.width, eps)
        assertEquals(72f, monCard.height, eps)
        val st = DuelFrame.zoneRect(0, 0, monsterRow = false)
        val stCard = DuelFrame.zoneCardRect(st, withStats = false)
        assertEquals(424f, stCard.top, eps)
        assertEquals(496f, stCard.bottom, eps)
        assertEquals(50f, stCard.width, eps)
        // Defense rotates the same native sprite into a 72x50 box about the upright sprite's centre.
        val defCard = DuelFrame.zoneCardRotatedRect(st, withStats = false)
        assertEquals(72f, defCard.width, eps)
        assertEquals(50f, defCard.height, eps)
        assertEquals((stCard.top + stCard.bottom) / 2f, (defCard.top + defCard.bottom) / 2f, eps)
        assertEquals((stCard.left + stCard.right) / 2f, (defCard.left + defCard.right) / 2f, eps)
        // T30: ATK/DEF glyph line - 7x12 glyph boxes anchored at
        // top = slot.bottom - 11 (measured ink 393..402, slot bottom
        // 403) and the MEASURED cluster offsets from the slot X centre
        // (ATK box at -35, slash glyph at -3, DEF at +3; ink 335..362 /
        // 367..371 / 373..398 for centre 368.7).
        assertEquals(392f, mon.bottom - DuelFrame.STATS_TOP_GAP, eps)
        assertEquals(12, DuelFrame.STATS_GLYPH_DRAW_H)
        assertEquals(-35f, DuelFrame.STATS_ATK_OFFSET, eps)
        assertEquals(-3f, DuelFrame.STATS_SLASH_OFFSET, eps)
        assertEquals(3f, DuelFrame.STATS_DEF_OFFSET, eps)
        assertEquals(7, DuelFrame.STATS_GLYPH_W)
    }

    @Test
    fun `T29 panel scroll track sits at the measured stone-band slot`() {
        // s10/orig_c_frame.png + s10/orig_state.png: identical stone band
        // x186..207, y357..523 (byte-equal from y=362 down; no arrow
        // pixels - the panel blits the track column only).
        val track = DuelFrame.DETAIL_SCROLL_TRACK
        assertEquals(186f, track.left, eps)
        assertEquals(357f, track.top, eps)
        assertEquals(207f, track.right, eps)
        assertEquals(523f, track.bottom, eps)
    }

    @Test
    fun `T31 pile chassis composition and count anchors`() {
        // Composed pile chassis: 60x82 with a 10px pages strip + 50x72
        // back + 10px shelf; the count runs centred on the chassis with
        // duelling glyph tops at slot.bottom + 7.
        assertEquals(60, DuelFrame.PILE_CHASSIS_W)
        assertEquals(82, DuelFrame.PILE_CHASSIS_H)
        assertEquals(10, DuelFrame.PILE_PAGES_W)
        assertEquals(10, DuelFrame.PILE_SHELF_H)
        assertEquals(7f, DuelFrame.PILE_COUNT_TOP_GAP, eps)
        assertEquals(6, DuelFrame.COUNT_GLYPH_W)
        assertEquals(8, DuelFrame.COUNT_GLYPH_H)
        // MY_DECK: chassis left = slot.left - 10 -> 733, count run centre
        // = chassis centre 763 (measured white core ~760-766).
        assertEquals(733f, DuelFrame.MY_DECK.left - DuelFrame.PILE_PAGES_W, eps)
        assertEquals(763f, DuelFrame.MY_DECK.left - DuelFrame.PILE_PAGES_W + DuelFrame.PILE_CHASSIS_W / 2f, eps)        // OPP_DECK mirrored: pages right, chassis 257..317 (centre 287,
        // measured "31" run centre 288).
        assertEquals(317f, DuelFrame.OPP_DECK.left + DuelFrame.PILE_CHASSIS_W, eps)
        assertEquals(287f, DuelFrame.OPP_DECK.left + DuelFrame.PILE_CHASSIS_W / 2f, eps)
        assertEquals(495f, DuelFrame.MY_DECK.bottom + DuelFrame.PILE_COUNT_TOP_GAP, eps)
    }

    @Test
    fun `hit testing resolves zones and rejects outside points`() {
        assertEquals(DuelFrame.ZoneRef(0, 0, true), DuelFrame.hitZone(380f, 340f))
        assertEquals(DuelFrame.ZoneRef(1, 4, false), DuelFrame.hitZone(700f, 120f))
        assertEquals(DuelFrame.ZoneRef(0, 2, false), DuelFrame.hitZone(540f, 450f))
        // The left detail panel and the screen edge are not zones.
        assertNull(DuelFrame.hitZone(60f, 300f))
        assertNull(DuelFrame.hitZone(760f, 300f))
        assertNull(DuelFrame.hitZone(380f, 285f)) // the center band between rows
    }

    @Test
    fun `graveyards and fusion decks are hittable on their drawn pile`() {
        // A pile grows PILE_DEPTH_MAX toward the screen edge and up (ClassicPile.plan).
        val myGrave = DuelFrame.MY_GY // right-hand: pages to the right
        val oppGrave = DuelFrame.OPP_GY // left-hand: pages to the left
        assertEquals(DuelFrame.PileRef(0), DuelFrame.hitPile(myGrave.left + 2f, myGrave.top + 2f))
        assertEquals(DuelFrame.PileRef(0), DuelFrame.hitPile(myGrave.right + 5f, myGrave.top - 5f))
        assertEquals(DuelFrame.PileRef(1), DuelFrame.hitPile(oppGrave.left + 2f, oppGrave.top + 2f))
        assertEquals(DuelFrame.PileRef(1), DuelFrame.hitPile(oppGrave.left - 5f, oppGrave.top - 5f))
        assertEquals(
            DuelFrame.PileRef(0, fusion = true),
            DuelFrame.hitPile(DuelFrame.MY_FUSION.left + 2f, DuelFrame.MY_FUSION.top + 2f),
        )
        assertEquals(
            DuelFrame.PileRef(1, fusion = true),
            DuelFrame.hitPile(DuelFrame.OPP_FUSION.right + 5f, DuelFrame.OPP_FUSION.top + 2f),
        )
        // The decks and the field zones are not viewers.
        assertNull(DuelFrame.hitPile(DuelFrame.MY_DECK.centerX, DuelFrame.MY_DECK.centerY))
        // Joey seats its piles 6 px off (REA JoeyPile): the tap follows the drawn pile.
        val joeyGrave = DuelFrame.graveSlot(0, joey = true)
        assertEquals(366f, joeyGrave.centerY)
        assertEquals(DuelFrame.PileRef(0), DuelFrame.hitPile(joeyGrave.left + 2f, joeyGrave.bottom - 2f, joey = true))
        assertEquals(284f, DuelFrame.fusionSlot(0, joey = true).centerX)
        assertEquals(766f, DuelFrame.fusionSlot(1, joey = true).centerX)
        assertNull(DuelFrame.hitPile(DuelFrame.OPP_FIELD.centerX, DuelFrame.OPP_FIELD.centerY))
        // A zone tap must keep resolving to its ZONE.
        assertNull("the grid is not a pile", DuelFrame.hitPile(380f, 340f))
        assertEquals(DuelFrame.ZoneRef(0, 0, true), DuelFrame.hitZone(380f, 340f))
    }

    @Test
    fun `hit testing round-trips through the view transform`() {
        val t = FrameMapper.compute(2400, 1080)
        val zone = DuelFrame.zoneRect(0, 3, monsterRow = true)
        // Tap dead-center of the zone in VIEW coordinates.
        val viewX = t.toViewX((zone.left + zone.right) / 2)
        val viewY = t.toViewY((zone.top + zone.bottom) / 2)
        assertEquals(DuelFrame.ZoneRef(0, 3, true), DuelFrame.hitZone(t.toFrameX(viewX), t.toFrameY(viewY)))
    }

    @Test
    fun `phase pill hit testing matches the measured column`() {
        // T20: phase.txt puts the static pills at x=207, 82 px apart, each
        // 40x90 -> DP body center (227, 94), EP body center (227, 504).
        assertEquals(0, DuelFrame.hitPhasePill(227f, 94f))
        assertEquals(5, DuelFrame.hitPhasePill(227f, 504f))
        assertNull(DuelFrame.hitPhasePill(160f, 94f))
        assertNull(DuelFrame.hitPhasePill(227f, 20f)) // above the first pill
        // The declared steps, straight from phase.txt.
        assertEquals(49f, DuelFrame.pillTop(0), eps)
        assertEquals(459f, DuelFrame.pillTop(5), eps)
    }

    @Test
    fun `hand card rects march left to right at the measured pitch`() {
        // T11c-cal2 re-measurement: art 93x135 (native 200x290 aspect)
        // at x0=271, top=529, pitch 103; the row is cut at the frame
        // bottom exactly like the original.
        val first = DuelFrame.handCardRect(0)
        assertEquals(271f, first.left, eps)
        assertEquals(529f, first.top, eps)
        assertEquals(364f, first.right, eps)
        assertEquals(664f, first.bottom, eps)
        val second = DuelFrame.handCardRect(1)
        assertEquals(374f, second.left, eps)
        // Hit round-trip inside card 3.
        val card = DuelFrame.handCardRect(2)
        assertTrue(card.contains((card.left + card.right) / 2, (card.top + card.bottom) / 2))
        assertFalse(card.contains(first.left - 1f, card.top + 1f))
    }

    @Test
    fun `opponent hand backs sit in the measured top row`() {
        // T20 re-measure from a 3x crop of the original capture: five backs
        // span x 273..767, so 93 wide at pitch 103, clipped to 72 px tall.
        val back = DuelFrame.oppHandCardRect(0)
        assertEquals(273f, back.left, eps)
        assertEquals(1f, back.top, eps)
        assertEquals(366f, back.right, eps)
        assertEquals(73f, back.bottom, eps)
        assertEquals(376f, DuelFrame.oppHandCardRect(1).left, eps)
        // Five of them still fit inside the frame, the last one flush right.
        assertEquals(778f, DuelFrame.oppHandCardRect(4).right, eps)
        assertTrue(DuelFrame.oppHandCardRect(4).right <= 800f)
    }
}

package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * T11c-cal2 (S11.2 / L33-L35), amended by L38 FULL-BLEED: pins the
 * SCREEN-space rects of the duel screen's key elements for the 2400x1080
 * emulator (per-axis sx=3.0, sy=1.8, NO letterbox offsets) against the
 * reference re-measured pixel-by-pixel on the original's live 800x600
 * capture (`s9/orig_title.png`):
 *
 * - hand cards: art 93x135 at x0=271, pitch 103, top=529 (card frame
 *   grey border starts x=269-271, art at 273..365 + 10 px seam to the
 *   next art at 376; top border ~526, art from ~531; 93x135 keeps the
 *   native 200x290 aspect; the row is cut at the frame bottom like the
 *   original).
 * - piles are DIAGONAL (L34 re-measure, confirmed here on the salmon
 *   border of the back sprite): opp deck (257,96)-(307,168), opp GY
 *   (735,104)-(785,176), my deck (743,416)-(793,488), my GY
 *   (265,424)-(315,496) - all 50x72 backs.
 * - the painted zone grid starts at x=330 (gold frame band 326..330),
 *   cell borders at 407/485/560/638/717 -> pitch 77.4; row tops
 *   87/189/307/406.
 *
 * [DuelLayout.screenRects] maps the RAW stretched layout (x_screen =
 * x_frame*sx); the NET visual rect of an aspect-LOCKED element (L38
 * counter-scale) is [DuelLayout.aspectLockedRect]. Any layout math that
 * drifts from the once-transformed 800x600 container fails here on the
 * JVM.
 *
 * Spec-change note (L38): the letterbox expectations these blocks
 * replaced (480 px bars, s=1.8 uniform) are edited IN PLACE to the
 * sanctioned per-axis math, keeping each assertion's structure.
 */
class DuelLayoutTest {

    private val eps = 0.01f

    private fun assertRect(label: String, expected: FrameRect, actual: FrameRect) {
        assertEquals("$label.left", expected.left, actual.left, eps)
        assertEquals("$label.top", expected.top, actual.top, eps)
        assertEquals("$label.right", expected.right, actual.right, eps)
        assertEquals("$label.bottom", expected.bottom, actual.bottom, eps)
    }

    @Test
    fun `bg full and field canvas fill the whole 2400x1080 screen`() {
        val r = DuelLayout.screenRects(2400, 1080)
        // L38 full-bleed: 800x600 frame at sx=3.0 / sy=1.8 -> the whole
        // screen; the 480 px letterbox bars are gone (root black never shows).
        assertRect("bgFull", FrameRect(0f, 0f, 2400f, 1080f), r.bgFull)
        assertRect("fieldCanvas", FrameRect(0f, 0f, 2400f, 1080f), r.fieldCanvas)
    }

    @Test
    fun `detail clip maps to the whole 206 frame px panel`() {
        val r = DuelLayout.screenRects(2400, 1080)
        // T20: the panel interior is 200 px wide (x 5..205) plus its left
        // frame, so the clip is 206 * sx = 206 * 3.0 = 618. The old 118
        // clip centred every child in the left third of the marble.
        assertRect("detailClip", FrameRect(0f, 0f, 618f, 1080f), r.detailClip)
    }

    @Test
    fun `detail card is the native 200x290 and fits the panel uncut`() {
        val card = DuelFrame.DETAIL_CARD
        assertEquals(200f, card.width, eps)
        assertEquals(290f, card.height, eps)
        assertEquals(5f, card.left, eps)
        assertEquals(66f, card.top, eps)
        // The card never reaches the panel's clip edge.
        assertTrue(card.right <= DuelFrame.DETAIL_PANEL_WIDTH.toFloat())
        // 200/290 is the card's own aspect: the aspect lock inside the
        // full-bleed transform adds no distortion of its own.
        assertEquals(200f / 290f, card.width / card.height, 1e-4f)
    }

    @Test
    fun `hand row is centred per count and never leaves the frame`() {
        // Five cards reproduce the measured x=271 exactly.
        assertEquals(271f, DuelFrame.handRowLeft(5), 0.5f)
        // A shorter hand centres instead of hugging the left edge.
        assertEquals(322.5f, DuelFrame.handRowLeft(4), 0.5f)
        for (count in 1..DuelFrame.MAX_HAND_CARDS) {
            val left = DuelFrame.handRowLeft(count)
            val last = DuelFrame.handCardRect(count - 1, count)
            assertTrue("count=$count left=$left", left >= DuelFrame.HAND_ROW_MIN_LEFT - 0.01f)
            assertTrue("count=$count right=${last.right}", last.right <= DuelFrame.HAND_ROW_MAX_RIGHT + 0.01f)
        }
        // Six cards no longer fit at the natural pitch, so it compresses
        // rather than pushing the last card off the screen.
        assertTrue(DuelFrame.handPitch(6) < DuelFrame.HAND_PITCH)
        assertTrue(DuelFrame.handPitch(5) == DuelFrame.HAND_PITCH)
    }

    @Test
    fun `field art stretches 690 to 2400 - full bleed right side`() {
        val r = DuelLayout.screenRects(2400, 1080)
        // fie_normal is 570 frame px wide starting at x=230:
        // 230*3 = 690 .. 800*3 = 2400, i.e. the art now reaches the
        // right screen edge (letterbox stopped it at 1920; the L34
        // width-as-right squeeze bug showed 1506) - pinned here.
        assertRect("fieldArt", FrameRect(690f, 0f, 2400f, 1080f), r.fieldArt)
    }

    @Test
    fun `hand row viewport and first card stretch to proportional positions`() {
        val r = DuelLayout.screenRects(2400, 1080)
        // Scroll viewport: frame (230,525)-(800,668) -> x*3.0, y*1.8
        // (T20: it now starts on the field edge, not 10 px before x0).
        assertRect("handRow", FrameRect(690f, 945f, 2400f, 1202.4f), r.handRow)
        // RAW layout rect of card 1 BEFORE the aspect lock: 93*3 = 279
        // wide stretched (the NET locked size 167.4x243 is pinned below).
        assertRect("handFirstCard", FrameRect(813f, 952.2f, 1092f, 1195.2f), r.handFirstCard)
        assertEquals("handFirstCard.width", 279f, r.handFirstCard.width, eps)
        // Pitch 103 -> second card starts 103*3 = 309 px further right.
        assertEquals("handSecondCard.left", 1122f, r.handSecondCard.left, eps)
    }

    @Test
    fun `aspect-locked hand card renders 167x243 at proportional x`() {
        // L38: child scaleX = aspectCounter (= sy/sx) about its center ->
        // NET uniform size at scale sy (93*1.8 = 167.4 wide, 135*1.8 = 243
        // tall) with the CENTER at the proportional screen x
        // (317.5 * 3.0 = 952.5). This is the geometry lockAspect() and
        // DuelView's sprite compensation produce.
        val r = DuelLayout.aspectLockedRect(2400, 1080, DuelFrame.handCardRect(0))
        assertRect("lockedHandFirstCard", FrameRect(868.8f, 952.2f, 1036.2f, 1195.2f), r)
        assertEquals("locked.width", 167.4f, r.width, eps)
        assertEquals("locked.height", 243f, r.height, eps)
        assertEquals("locked.centerX", 952.5f, (r.left + r.right) / 2f, eps)
    }

    @Test
    fun `aspect-locked canvas pile renders 90 wide at proportional center`() {
        // DuelView compensates sprite draws with the SAME math (width *
        // counter centered on the slot): the 50x72 opp deck back renders
        // 90x129.6 centered at (282*3, 132*1.8) = (846, 237.6), while the
        // zone grid it sits in stretches uncompensated with the field art.
        val r = DuelLayout.aspectLockedRect(2400, 1080, DuelFrame.OPP_DECK)
        assertRect("lockedOppDeck", FrameRect(801f, 172.8f, 891f, 302.4f), r)
        assertEquals("lockedOppDeck.width", 90f, r.width, eps)
    }

    @Test
    fun `end pair sits flush in the bottom-right corner`() {
        val r = DuelLayout.screenRects(2400, 1080)
        // Frame (636,504)-(796,542) -> (1908,907.2)-(2388,975.6): still
        // the bottom-right corner under full bleed (2400-2388 = 12 px).
        assertRect("endPair", FrameRect(1908f, 907.2f, 2388f, 975.6f), r.endPair)
    }

    @Test
    fun `pile rects match the re-measured reference capture`() {
        // Re-measured on s9/orig_title.png (T11c-cal2, salmon-border
        // bbox): four 50x72 backs arranged DIAGONALLY.
        assertRect("oppDeck", FrameRect(257f, 96f, 307f, 168f), DuelFrame.OPP_DECK)
        assertRect("oppGy", FrameRect(735f, 104f, 785f, 176f), DuelFrame.OPP_GY)
        assertRect("myDeck", FrameRect(743f, 416f, 793f, 488f), DuelFrame.MY_DECK)
        assertRect("myGy", FrameRect(265f, 424f, 315f, 496f), DuelFrame.MY_GY)
        // And on screen under full-bleed per-axis mapping (x*3.0, y*1.8).
        val r = DuelLayout.screenRects(2400, 1080)
        assertRect("oppDeckScreen", FrameRect(771f, 172.8f, 921f, 302.4f), r.oppDeck)
        assertRect("oppGyScreen", FrameRect(2205f, 187.2f, 2355f, 316.8f), r.oppGy)
        assertRect("myDeckScreen", FrameRect(2229f, 748.8f, 2379f, 878.4f), r.myDeck)
        assertRect("myGyScreen", FrameRect(795f, 763.2f, 945f, 892.8f), r.myGy)
    }

    @Test
    fun `zone grid spans the painted 330 to 717 cells`() {
        // Painted cell borders measured at 407/485/560/638/717 -> the
        // grid spans 330..717 with pitch 77.4 (L34 said ~330, confirmed).
        assertEquals(330f, DuelFrame.ZONE_X0, eps)
        val zone0 = DuelFrame.zoneRect(0, 0, monsterRow = true)
        assertEquals("zone0.left", 330f, zone0.left, eps)
        assertEquals("zone0.top", 307f, zone0.top, eps)
        val zone4 = DuelFrame.zoneRect(0, 4, monsterRow = true)
        assertEquals("zone4.right", 717f, zone4.right, eps)
        val oppSt4 = DuelFrame.zoneRect(1, 4, monsterRow = false)
        assertEquals("oppSt4.right", 717f, oppSt4.right, eps)
        assertEquals("oppSt4.top", 87f, oppSt4.top, eps)
    }

    @Test
    fun `zone hit testing is aligned with the drawn zones`() {
        // One source of truth: the center of every drawn zone hit-tests
        // to that very zone.
        for (player in intArrayOf(0, 1)) {
            for (monsterRow in booleanArrayOf(true, false)) {
                for (zone in 0..4) {
                    val rect = DuelFrame.zoneRect(player, zone, monsterRow)
                    val cx = (rect.left + rect.right) / 2f
                    val cy = (rect.top + rect.bottom) / 2f
                    assertEquals(
                        "center of zone($player,$zone,$monsterRow)",
                        DuelFrame.ZoneRef(player, zone, monsterRow),
                        DuelFrame.hitZone(cx, cy),
                    )
                }
            }
        }
        // The seam between the opponent's rows stays un-hittable.
        assertEquals(null, DuelFrame.hitZone(380f, 285f))
    }

    @Test
    fun `hand cards march at the measured pitch and never exceed the cap`() {
        val first = DuelFrame.handCardRect(0)
        assertEquals(271f, first.left, eps)
        assertEquals(529f, first.top, eps)
        assertEquals(93f, first.width, eps)
        assertEquals(135f, first.height, eps)
        assertEquals(374f, DuelFrame.handCardRect(1).left, eps)
        // Every index the render loop may produce is capped.
        val cap = DuelFrame.MAX_HAND_CARDS
        for (i in 0 until cap) {
            val r = DuelFrame.handCardRect(i)
            assertEquals("card$i.left", 271f + 103f * i, r.left, eps)
        }
    }
}

package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * T11c-cal2 (S11.2 / L33-L35): pins the SCREEN-space rects of the duel
 * screen's key elements for the 2400x1080 emulator (uniform s=1.8,
 * letterbox offsetX=480) against the reference re-measured pixel-by-pixel
 * on the original's live 800x600 capture (`s9/orig_title.png`):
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
 * Any layout math that drifts from the once-transformed 800x600
 * container fails here on the JVM.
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
    fun `bg full and field canvas fill the letterboxed 1440x1080 content`() {
        val r = DuelLayout.screenRects(2400, 1080)
        // 800x600 frame at s=1.8 -> 1440x1080 centered between 480 px bars.
        assertRect("bgFull", FrameRect(480f, 0f, 1920f, 1080f), r.bgFull)
        assertRect("fieldCanvas", FrameRect(480f, 0f, 1920f, 1080f), r.fieldCanvas)
    }

    @Test
    fun `detail clip maps to the leftmost 118 frame px`() {
        val r = DuelLayout.screenRects(2400, 1080)
        // 118 * 1.8 = 212.4 -> clip right edge at 480 + 212.4 = 692.4.
        assertRect("detailClip", FrameRect(480f, 0f, 692.4f, 1080f), r.detailClip)
    }

    @Test
    fun `field art spans 894 to 1920 - the L33 offset-1 regression`() {
        val r = DuelLayout.screenRects(2400, 1080)
        // fie_normal is 570 frame px wide starting at x=230:
        // 480 + 230*1.8 = 894 .. 480 + 800*1.8 = 1920. The emulator pass
        // showed it ending at 1506 (a 340 px squeezed view) - pinned here.
        assertRect("fieldArt", FrameRect(894f, 0f, 1920f, 1080f), r.fieldArt)
    }

    @Test
    fun `hand row viewport and first card land at 167x243 from 93x135`() {
        val r = DuelLayout.screenRects(2400, 1080)
        // Scroll viewport: frame (261,525)-(800,668).
        assertRect("handRow", FrameRect(949.8f, 945f, 1920f, 1202.4f), r.handRow)
        // First card: frame (271,529)-(364,664) -> 93*1.8=167.4 wide,
        // 135*1.8=243 tall. The dp() bug showed ~378 px wide cards.
        assertRect("handFirstCard", FrameRect(967.8f, 952.2f, 1135.2f, 1195.2f), r.handFirstCard)
        assertEquals("handFirstCard.width", 167.4f, r.handFirstCard.width, eps)
        assertEquals("handFirstCard.height", 243f, r.handFirstCard.height, eps)
        // Pitch 103 -> second card starts 185.4 px further right.
        assertEquals("handSecondCard.left", 1153.2f, DuelLayout.screenRects(2400, 1080).handSecondCard.left, eps)
    }

    @Test
    fun `end pair sits flush in the bottom-right corner`() {
        val r = DuelLayout.screenRects(2400, 1080)
        // Frame (636,504)-(796,542) -> (1624.8,907.2)-(1912.8,975.6).
        assertRect("endPair", FrameRect(1624.8f, 907.2f, 1912.8f, 975.6f), r.endPair)
    }

    @Test
    fun `pile rects match the re-measured reference capture`() {
        // Re-measured on s9/orig_title.png (T11c-cal2, salmon-border
        // bbox): four 50x72 backs arranged DIAGONALLY.
        assertRect("oppDeck", FrameRect(257f, 96f, 307f, 168f), DuelFrame.OPP_DECK)
        assertRect("oppGy", FrameRect(735f, 104f, 785f, 176f), DuelFrame.OPP_GY)
        assertRect("myDeck", FrameRect(743f, 416f, 793f, 488f), DuelFrame.MY_DECK)
        assertRect("myGy", FrameRect(265f, 424f, 315f, 496f), DuelFrame.MY_GY)
        // And on screen at s=1.8.
        val r = DuelLayout.screenRects(2400, 1080)
        assertRect("oppDeckScreen", FrameRect(942.6f, 172.8f, 1032.6f, 302.4f), r.oppDeck)
        assertRect("oppGyScreen", FrameRect(1803f, 187.2f, 1893f, 316.8f), r.oppGy)
        assertRect("myDeckScreen", FrameRect(1817.4f, 748.8f, 1907.4f, 878.4f), r.myDeck)
        assertRect("myGyScreen", FrameRect(957f, 763.2f, 1047f, 892.8f), r.myGy)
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

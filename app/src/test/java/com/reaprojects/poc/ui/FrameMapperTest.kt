package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * T11c/S11 (L31): the duel screen composes inside a virtual 800x600 frame
 * with UNIFORM scale + centering (letterbox, never stretched). Every
 * element sits at the coordinates measured from the original game's
 * 800x600 live capture, so the mapping view<->frame must be exact and
 * round-trip stable.
 */
class FrameMapperTest {

    private val eps = 0.001f

    @Test
    fun `landscape 2400x1080 scales 1_8 with pillarbox sides`() {
        val t = FrameMapper.compute(2400, 1080)
        assertEquals(1.8f, t.scale, eps)
        // (2400 - 800*1.8) / 2 = 480 px pillarbox on each side.
        // NOTE: the task brief said "~360px"; the correct arithmetic is
        // 2400-1440=960 total -> 480 per side. Pinned here.
        assertEquals(480f, t.offsetX, eps)
        assertEquals(0f, t.offsetY, eps)
    }

    @Test
    fun `native 800x600 is identity`() {
        val t = FrameMapper.compute(800, 600)
        assertEquals(1f, t.scale, eps)
        assertEquals(0f, t.offsetX, eps)
        assertEquals(0f, t.offsetY, eps)
        assertEquals(123f, t.toViewX(123f), eps)
        assertEquals(456f, t.toViewY(456f), eps)
    }

    @Test
    fun `portrait 1080x2400 letterboxes vertically`() {
        val t = FrameMapper.compute(1080, 2400)
        // min(1080/800, 2400/600) = min(1.35, 4.0) = 1.35.
        assertEquals(1.35f, t.scale, eps)
        assertEquals(0f, t.offsetX, eps)
        // (2400 - 600*1.35) / 2 = 795 px bars top and bottom.
        assertEquals(795f, t.offsetY, eps)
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
    fun `frame corners land exactly inside the letterboxed area`() {
        val t = FrameMapper.compute(1920, 1080) // scale 1.8, offsetX 240
        assertEquals(240f, t.toViewX(0f), eps)
        assertEquals(1680f, t.toViewX(800f), eps)
        assertEquals(0f, t.toViewY(0f), eps)
        assertEquals(1080f, t.toViewY(600f), eps)
    }

    // ------------------------------------------------ DuelFrame geometry

    @Test
    fun `zone grid covers the measured original coordinates`() {
        // Player monster zone 1 (measured: face-up monster at 347..423 x 307..395).
        val mine = DuelFrame.zoneRect(player = 0, zone = 0, monsterRow = true)
        assertEquals(347f, mine.left, eps)
        assertEquals(307f, mine.top, eps)
        assertEquals(423f, mine.right, eps)
        assertEquals(395f, mine.bottom, eps)
        // Opponent S/T zone 5 (measured: activated Swords at ~659..727 x 80..168).
        val oppSt = DuelFrame.zoneRect(player = 1, zone = 4, monsterRow = false)
        assertEquals(651f, oppSt.left, eps)
        assertEquals(80f, oppSt.top, eps)
        assertEquals(727f, oppSt.right, eps)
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
        // DP pill body center (125, 111); EP pill center (125, 448).
        assertEquals(0, DuelFrame.hitPhasePill(125f, 111f))
        assertEquals(5, DuelFrame.hitPhasePill(125f, 448f))
        assertNull(DuelFrame.hitPhasePill(60f, 111f))
        assertNull(DuelFrame.hitPhasePill(125f, 140f)) // gap between pills
    }

    @Test
    fun `hand card rects march left to right at the measured pitch`() {
        val first = DuelFrame.handCardRect(0)
        assertEquals(147f, first.left, eps)
        assertEquals(477f, first.top, eps)
        assertEquals(232f, first.right, eps)
        assertEquals(600f, first.bottom, eps)
        val second = DuelFrame.handCardRect(1)
        assertEquals(234f, second.left, eps)
        // Hit round-trip inside card 3.
        val card = DuelFrame.handCardRect(2)
        assertTrue(card.contains((card.left + card.right) / 2, (card.top + card.bottom) / 2))
        assertFalse(card.contains(first.left - 1f, card.top + 1f))
    }

    @Test
    fun `opponent hand backs sit in the measured top row`() {
        val back = DuelFrame.oppHandCardRect(0)
        assertEquals(247f, back.left, eps)
        assertEquals(-8f, back.top, eps)
        assertEquals(314f, back.right, eps)
        assertEquals(52f, back.bottom, eps)
        assertEquals(322f, DuelFrame.oppHandCardRect(1).left, eps)
    }
}

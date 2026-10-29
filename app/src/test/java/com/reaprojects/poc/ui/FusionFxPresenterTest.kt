package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * S21.7 (L101/L103): the fusion animation timeline. Durations and geometry
 * are the measured ones from the fusion recording (60 fps, native 800x600):
 * card flight to the vortex sides, 3000 ms spiral, 600 ms ring flash.
 */
class FusionFxPresenterTest {

    private val fromHand = FrameRect(620f, 500f, 670f, 568f)
    private val fromField = FrameRect(120f, 280f, 170f, 348f)
    private val cards = listOf(10 to fromHand, 20 to fromField)

    private fun started(): FusionFxPresenter =
        FusionFxPresenter().also { it.start(0L, zone = 2, centerX = 400f, centerY = 320f, materials = cards) }

    @Test
    fun `nothing is drawn before start or after cancel`() {
        assertNull(FusionFxPresenter().frame(0L))
        val presenter = started()
        presenter.cancel()
        assertNull(presenter.frame(100L))
        assertFalse(presenter.running)
    }

    @Test
    fun `the two cards fly from their sources to the vortex sides`() {
        val presenter = started()
        val mid = presenter.frame(FusionFxPresenter.FLIGHT_MS / 2)!!
        assertEquals(2, mid.cards.size)
        // The first card starts at the hand and ends LEFT of the centre, the
        // second (field) ends RIGHT of it (measured card centres +-85 px).
        val firstX = (mid.cards[0].rect.left + mid.cards[0].rect.right) / 2f
        val secondX = (mid.cards[1].rect.left + mid.cards[1].rect.right) / 2f
        // The hand card (first) travels from the right toward the LEFT side
        // of the vortex; the field card (second) crosses to the RIGHT side.
        assertTrue("hand card must move left", firstX < (fromHand.left + fromHand.right) / 2f)
        assertTrue("hand card must not overshoot", firstX > 400f - FusionFxPresenter.CARD_SIDE_OFFSET)
        assertTrue("field card must move right", secondX > (fromField.left + fromField.right) / 2f)
        assertTrue("field card must not overshoot", secondX < 400f + FusionFxPresenter.CARD_SIDE_OFFSET)

        val settled = presenter.frame(FusionFxPresenter.FLIGHT_MS - 1)!!
        val leftX = (settled.cards[0].rect.left + settled.cards[0].rect.right) / 2f
        val rightX = (settled.cards[1].rect.left + settled.cards[1].rect.right) / 2f
        assertEquals(400f - FusionFxPresenter.CARD_SIDE_OFFSET, leftX, 1.5f)
        assertEquals(400f + FusionFxPresenter.CARD_SIDE_OFFSET, rightX, 1.5f)
        assertEquals(320f, (settled.cards[0].rect.top + settled.cards[0].rect.bottom) / 2f, 1.5f)
        assertEquals(FusionFxPresenter.CARD_W, settled.cards[0].rect.width, 1.5f)
    }

    @Test
    fun `the vortex grows to the measured scale and fades out`() {
        val presenter = started()
        val appear = presenter.frame(FusionFxPresenter.FLIGHT_MS + 10)!!
        assertTrue("the spiral must fade in", appear.uzuAlpha < 0.2f)
        val peak = presenter.frame(FusionFxPresenter.FLIGHT_MS + 1500)!!
        assertEquals(FusionFxPresenter.UZU_SCALE, peak.uzuScale, 0.01f)
        assertEquals(1f, peak.uzuAlpha, 0.01f)
        assertEquals(400f, peak.centerX, 0.01f)
        assertEquals(320f, peak.centerY, 0.01f)
        // Its tail is inside the measured 3000 ms window.
        val tail = presenter.frame(FusionFxPresenter.FLIGHT_MS + FusionFxPresenter.VORTEX_MS - 50)!!
        assertTrue(tail.uzuAlpha < 0.2f)
    }

    @Test
    fun `the ring flashes at the end and the timeline finishes`() {
        val presenter = started()
        val ringAt = FusionFxPresenter.FLIGHT_MS + FusionFxPresenter.VORTEX_MS
        val ring = presenter.frame(ringAt - 100)!!
        assertTrue("the white ring must be visible", ring.circleAlpha > 0.5f)
        assertTrue(ring.circleScale > 0f)
        // The ring starts after the vortex has begun, not at time zero.
        assertTrue(presenter.frame(FusionFxPresenter.FLIGHT_MS + 100)!!.circleAlpha == 0f)

        assertNull(presenter.frame(FusionFxPresenter.TOTAL_MS + 1))
        assertFalse(presenter.running)
    }

    @Test
    fun `sparkles cycle only while the vortex draws`() {
        val presenter = started()
        assertEquals(-1, presenter.frame(100L)!!.sparkle)
        val during = presenter.frame(FusionFxPresenter.FLIGHT_MS + 100)!!
        assertTrue(during.sparkle in 0 until FusionFxPresenter.SPARKLE_FRAMES)
        val later = presenter.frame(FusionFxPresenter.FLIGHT_MS + 400)!!
        assertTrue(later.sparkle in 0 until FusionFxPresenter.SPARKLE_FRAMES)
    }
}

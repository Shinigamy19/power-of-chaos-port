package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * T35 (S13.4): action-bubble layout pinned to the measured original
 * (captures m4/hv201, L75): ellipse ~5.4 px/glyph + 4 px padding, the
 * primary bubble overlapping the card top by 9 px, a 3-oval thought
 * chain trailing down-left (12/8/5 px), and one bubble per item
 * stacked upward at a 36 px pitch (the port's documented touch
 * adaptation of the cursor-anchored original).
 */
class PopupBubblePresenterTest {

    private val anchor = FrameRect(270f, 530f, 370f, 629f)  // a hand card

    @Test
    fun `single primary bubble overlaps the card top and centres on it`() {
        val items = listOf(PopupItem("summon", "¡Convocar!", true))
        val b = PopupBubblePresenter.layout(items, anchor).single()
        assertEquals(12f, b.y - anchor.top, 0.001f)
        assertEquals((anchor.left + anchor.right) / 2f, b.cx, 0.001f)
        // scaled ~1.35x (T40/S14.3): ¡Convocar! = 10 glyphs -> 81 px wide
        assertEquals(10 * 7.3f + 8f, b.w, 0.001f)
        assertEquals(26f, b.h, 0.001f)
    }

    @Test
    fun `bubble width scales with the label and clamps`() {
        val short = PopupBubblePresenter.layout(
            listOf(PopupItem("set", "Set", true)), anchor,
        ).single()
        assertEquals("short label clamps at MIN", PopupBubblePresenter.MIN_W, short.w, 0.001f)
        val mid = PopupBubblePresenter.layout(
            listOf(PopupItem("summon", "Invocar", true)), anchor,
        ).single()
        assertEquals(7 * 7.3f + 8f, mid.w, 0.001f)
        val long = PopupBubblePresenter.layout(
            listOf(PopupItem("x", "Una etiqueta muy larga de accion", true)), anchor,
        ).single()
        assertTrue("long label clamps at MAX", long.w <= PopupBubblePresenter.MAX_W)
    }

    @Test
    fun `the thought chain shrinks and drifts down-left toward the card`() {
        val b = PopupBubblePresenter.layout(
            listOf(PopupItem("summon", "¡Convocar!", true)), anchor,
        ).single()
        assertEquals(3, b.chain.size)
        val o = b.chain
        assertEquals(16f, o[0].width, 0.001f)
        assertEquals(11f, o[1].width, 0.001f)
        assertEquals(7f, o[2].width, 0.001f)
        val cx0 = (o[0].left + o[0].right) / 2f
        val cx1 = (o[1].left + o[1].right) / 2f
        val cx2 = (o[2].left + o[2].right) / 2f
        // each oval lower and further left (centre) than the previous
        assertTrue(o[1].top > o[0].top && o[2].top > o[1].top)
        assertTrue(cx1 < cx0 && cx2 < cx1)
        // first oval starts just below the bubble and left of its centre
        assertTrue(o[0].top >= b.y + b.h)
        assertTrue(cx0 < b.cx)
    }

    @Test
    fun `multiple items stack upward with the primary closest to the card`() {
        val items = listOf(
            PopupItem("summon", "Invocar", true),
            PopupItem("set", "Set", true),
        )
        val bubbles = PopupBubblePresenter.layout(items, anchor)
        assertEquals(2, bubbles.size)
        assertEquals("Invocar", bubbles[0].label)
        assertEquals("Set", bubbles[1].label)
        assertEquals(12f, bubbles[0].y - anchor.top, 0.001f)
        assertEquals(
            PopupBubblePresenter.PITCH,
            bubbles[0].y - bubbles[1].y, 0.001f,
        )
        assertTrue("upper bubble is above the card", bubbles[1].y < anchor.top)
    }

    @Test
    fun `disabled items keep their slot and flag`() {
        val items = listOf(
            PopupItem("a", "Atacar", true),
            PopupItem("b", "Cambiar", false),
        )
        val bubbles = PopupBubblePresenter.layout(items, anchor)
        assertTrue(bubbles[0].enabled)
        assertEquals(false, bubbles[1].enabled)
    }

    @Test
    fun `a custom text measurer drives the ellipse width`() {
        // The Activity passes real Paint metrics (the port's font is
        // wider than the original's condensed 5.4 px/glyph run).
        val items = listOf(PopupItem("summon", "Invocar", true))
        val wide = PopupBubblePresenter.layout(items, anchor) { s -> s.length * 7.5f }
        assertEquals(7 * 7.5f + PopupBubblePresenter.PADDING_X, wide.single().w, 0.001f)
        val narrow = PopupBubblePresenter.layout(items, anchor) { s -> s.length * 3f }
        assertEquals(PopupBubblePresenter.MIN_W, narrow.single().w, 0.001f)
    }
}

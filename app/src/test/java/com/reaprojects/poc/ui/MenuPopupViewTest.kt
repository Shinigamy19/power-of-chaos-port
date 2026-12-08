package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Layout puro del menú de popup (sin Android): las filas se apilan bajo el
 * borde superior del marco y la fila tocada se resuelve por coordenada y.
 */
class MenuPopupViewTest {

    @Test
    fun `rows stack below the top border`() {
        val r0 = MenuPopupView.rowRect(0)
        val r1 = MenuPopupView.rowRect(1)
        assertEquals(MenuPopupView.TOP_H, r0.top, 0.001f)
        assertEquals(r0.top + MenuPopupView.ROW_H, r1.top, 0.001f)
        assertEquals(MenuPopupView.PAD, r0.left, 0.001f)
        assertEquals(MenuPopupView.WIDTH - MenuPopupView.PAD, r0.right, 0.001f)
    }

    @Test
    fun `popup height grows with the row count`() {
        assertEquals(
            MenuPopupView.TOP_H + MenuPopupView.BOTTOM_H + 2 * MenuPopupView.ROW_H + MenuPopupView.PAD,
            MenuPopupView.popupHeight(2),
            0.001f,
        )
        assertEquals(MenuPopupView.popupHeight(1) + MenuPopupView.ROW_H, MenuPopupView.popupHeight(2), 0.001f)
    }

    @Test
    fun `rowAt resolves the touched row and rejects the frame`() {
        val rows = 3
        assertEquals(-1, MenuPopupView.rowAt(2f, rows)) // borde superior
        assertEquals(0, MenuPopupView.rowAt(MenuPopupView.TOP_H + 1f, rows))
        assertEquals(1, MenuPopupView.rowAt(MenuPopupView.TOP_H + MenuPopupView.ROW_H + 1f, rows))
        assertEquals(2, MenuPopupView.rowAt(MenuPopupView.TOP_H + 2 * MenuPopupView.ROW_H + 1f, rows))
        assertEquals(-1, MenuPopupView.rowAt(MenuPopupView.TOP_H + 3 * MenuPopupView.ROW_H + 1f, rows))
    }
}

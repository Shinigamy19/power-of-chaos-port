package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RevivePresenterTest {

    @Test
    fun `the engine code packs index, graveyard side and position`() {
        assertEquals(1, RevivePresenter.code(0, 0, false))
        assertEquals(4, RevivePresenter.code(0, 1, true))
        assertEquals(1 + (5 shl 2) + 2, RevivePresenter.code(5, 1, false))
    }

    @Test
    fun `lists only monsters of both graveyards with their engine index`() {
        val rows = RevivePresenter.targets(
            gy = listOf(listOf(10, 99, 11), listOf(12)),
            isMonster = { it != 99 },
            label = { "card$it" },
        )
        assertEquals(listOf("revive:0:0", "revive:2:0", "revive:0:1"), rows.map { it.id })
        assertEquals("card12 (rival)", rows.last().label)
    }

    @Test
    fun `positions carry the final engine code and ids parse back`() {
        val items = RevivePresenter.positions(2, 1)
        assertEquals(RevivePresenter.code(2, 1, false), RevivePresenter.parsePosition(items[0].id))
        assertEquals(RevivePresenter.code(2, 1, true), RevivePresenter.parsePosition(items[1].id))
        assertEquals(2 to 1, RevivePresenter.parsePick("revive:2:1"))
        assertNull(RevivePresenter.parsePick("revive_pos:5"))
        assertNull(RevivePresenter.parsePosition("revive:2:1"))
    }
}

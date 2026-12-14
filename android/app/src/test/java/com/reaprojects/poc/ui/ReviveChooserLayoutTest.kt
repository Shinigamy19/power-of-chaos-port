package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * T11/S13: the Monster Reborn chooser is the original's GENERIC list viewer
 * (REA: ctor FUN_0042e820 / vtable 0x59b0f8 / draw FUN_0042e2c0, the same one
 * the graveyard uses). This pins the pure page math used by showRevivePick
 * without needing a device. The engine choice encoding is pinned separately
 * in [RevivePresenterTest] and is deliberately untouched here.
 */
class ReviveChooserLayoutTest {

    @Test
    fun `shows five cells on the decoded 64px grid`() {
        assertEquals(5, DuelActivity.REVIVE_PER_PAGE)
        assertEquals(62f, DuelActivity.reviveCellX(0))
        assertEquals(126f, DuelActivity.reviveCellX(1))
        assertEquals(318f, DuelActivity.reviveCellX(4))
        assertEquals(64f, DuelActivity.REVIVE_CELL_PITCH)
    }

    @Test
    fun `row text is name with plain ATK and DEF digits, no level`() {
        assertEquals(listOf("Harpie Lady", "ATK 1300", "DEF 1100"), DuelActivity.listRowText("Harpie Lady", 1300, 1100))
        assertEquals(listOf("#999", "ATK 0", "DEF 0"), DuelActivity.listRowText(null, 0, 0, "#999"))
    }

    @Test
    fun `scroll clamps to count minus five`() {
        assertEquals(0, DuelActivity.reviveMaxScroll(5))
        assertEquals(2, DuelActivity.reviveMaxScroll(7))
        assertEquals(2, DuelActivity.revivePageStart(99, 7))
        assertEquals(0, DuelActivity.revivePageStart(-3, 7))
    }
}

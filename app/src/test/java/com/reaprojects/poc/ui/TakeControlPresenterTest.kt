package com.reaprojects.poc.ui

import com.reaprojects.poc.engine.ZoneMonster
import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull

class TakeControlPresenterTest {
    private fun monster(id: Int, down: Boolean = false) =
        ZoneMonster(id, "atk", down, attacked = false, changed = false)

    @Test
    fun listsRivalMonstersByZoneAndHidesFaceDownNames() {
        val rows = TakeControlPresenter.targets(
            listOf(monster(10), null, monster(20, down = true)),
        ) { "Card $it" }
        assertEquals(listOf("take:0", "take:2"), rows.map { it.id })
        assertEquals(listOf("Card 10", "Carta boca abajo"), rows.map { it.label })
    }

    @Test
    fun rowIdBecomesOnePlusZoneAndForeignIdsAreIgnored() {
        assertEquals(3, TakeControlPresenter.parse("take:2"))
        assertNull(TakeControlPresenter.parse("revive:1:0"))
    }
}

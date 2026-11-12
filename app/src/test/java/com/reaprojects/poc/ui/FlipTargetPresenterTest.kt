package com.reaprojects.poc.ui

import com.reaprojects.poc.engine.ZoneMonster
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FlipTargetPresenterTest {
    private fun monster(id: Int, down: Boolean = false) =
        ZoneMonster(id, "atk", down, attacked = false, changed = false)

    @Test
    fun listsBothFieldsAndHidesTheRivalsFaceDownNames() {
        val rows = FlipTargetPresenter.targets(
            listOf(listOf(monster(1, down = true), null), listOf(null, monster(2, down = true))),
        ) { "Card $it" }
        assertEquals(listOf("flip:0:0", "flip:1:1"), rows.map { it.id })
        assertEquals(listOf("Card 1 (tuyo)", "Carta boca abajo (rival)"), rows.map { it.label })
    }

    @Test
    fun rowIdBecomesTheEngineChoice() {
        assertEquals(1, FlipTargetPresenter.parse("flip:0:0"))
        assertEquals(1 + 5 + 3, FlipTargetPresenter.parse("flip:1:3"))
        assertNull(FlipTargetPresenter.parse("take:2"))
    }
}

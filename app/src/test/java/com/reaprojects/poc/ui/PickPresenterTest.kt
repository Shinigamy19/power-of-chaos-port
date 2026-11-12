package com.reaprojects.poc.ui

import com.reaprojects.poc.engine.SetCard
import com.reaprojects.poc.engine.ZoneMonster
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PickPresenterTest {
    private fun monster(id: Int, down: Boolean = false) =
        ZoneMonster(id, "atk", down, attacked = false, changed = false)

    @Test
    fun encodesTheEnginesChoiceInts() {
        assertEquals(1, PickPresenter.boostChoice(0))
        assertEquals(1 + 5 + 2, PickPresenter.spellChoice(1, 2))
        assertEquals(1 + 1 + 5 * 2 + 25 * 3, PickPresenter.twoProngedChoice(1, 2, 3))
    }

    @Test
    fun ownMonstersSkipTheAlreadyPickedZone() {
        val mon = listOf(listOf(monster(1), monster(2), null), listOf(monster(9)))
        val rows = PickPresenter.ownMonsters("tp2:0:", mon, skip = setOf(0)) { "Card $it" }
        assertEquals(listOf("tp2:0:1"), rows.map { it.id })
        assertEquals(listOf(1), PickPresenter.numbers("tp2:0:1", "tp2:0:")?.drop(0))
    }

    @Test
    fun spellRowsListBothSidesAndHideTheRivalsFaceDownCards() {
        val st = listOf(
            listOf(SetCard(10, down = true), null),
            listOf(null, SetCard(20, down = true)),
        )
        val rows = PickPresenter.spellRows("despell:", st) { "Card $it" }
        assertEquals(listOf("despell:0:0", "despell:1:1"), rows.map { it.id })
        assertEquals(listOf("Card 10 (tuyo)", "Carta boca abajo (rival)"), rows.map { it.label })
    }

    @Test
    fun numbersParseOnlyTheirOwnPrefix() {
        assertEquals(listOf(1, 2, 3), PickPresenter.numbers("tp3:1:2:3", "tp3:"))
        assertNull(PickPresenter.numbers("boost:1", "tp1:"))
        assertNull(PickPresenter.numbers("boost:x", "boost:"))
    }
}

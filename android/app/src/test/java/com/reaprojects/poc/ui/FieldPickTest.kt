package com.reaprojects.poc.ui

import com.reaprojects.poc.engine.CanAct
import com.reaprojects.poc.engine.DuelState
import com.reaprojects.poc.engine.SetCard
import com.reaprojects.poc.engine.WindowInfo
import com.reaprojects.poc.engine.ZoneMonster
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FieldPickTest {
    private fun monster(id: Int, down: Boolean = false) =
        ZoneMonster(id, "atk", down, attacked = false, changed = false)

    private fun state(
        own: List<ZoneMonster?>,
        rival: List<ZoneMonster?>,
        ownSt: List<SetCard?> = List(5) { null },
        rivalSt: List<SetCard?> = List(5) { null },
    ) = DuelState(
        phase = "main1", current = 0, over = false, winner = -1,
        lp = listOf(8000, 8000), deck = listOf(30, 30),
        hand = listOf(emptyList(), emptyList()),
        mon = listOf(own, rival), st = listOf(ownSt, rivalSt),
        gy = listOf(emptyList(), emptyList()),
        window = WindowInfo.CLOSED, canAct = CanAct.NONE,
    )

    private val none = List<ZoneMonster?>(5) { null }

    @Test
    fun encodesTheEnginesChoiceInts() {
        assertEquals(1, PickPresenter.boostChoice(0))
        assertEquals(1 + 2, PickPresenter.rivalMonsterChoice(2))
        assertEquals(1 + 5 + 2, PickPresenter.sideZoneChoice(1, 2))
        assertEquals(1 + 1 + 5 * 2 + 25 * 3, PickPresenter.twoProngedChoice(1, 2, 3))
    }

    @Test
    fun monstersListsTheChosenSidesIncludingFaceDownOnes() {
        val s = state(listOf(monster(1), null, monster(2, down = true), null, null), listOf(null, monster(9), null, null, null))
        assertEquals(
            listOf(DuelFrame.ZoneRef(0, 0, true), DuelFrame.ZoneRef(0, 2, true), DuelFrame.ZoneRef(1, 1, true)),
            FieldPick.monsters(s),
        )
        assertEquals(listOf(DuelFrame.ZoneRef(1, 1, true)), FieldPick.monsters(s, own = false))
        assertEquals(
            listOf(DuelFrame.ZoneRef(0, 2, true)),
            FieldPick.monsters(s, rival = false, skip = setOf(DuelFrame.ZoneRef(0, 0, true))),
        )
    }

    @Test
    fun spellTrapsHonourTheAcceptFilter() {
        val s = state(
            none, none,
            ownSt = listOf(SetCard(10, down = true), null, SetCard(11, down = false), null, null),
            rivalSt = listOf(null, SetCard(20, down = false), null, null, null),
        )
        assertEquals(3, FieldPick.spellTraps(s).size)
        assertEquals(
            listOf(DuelFrame.ZoneRef(0, 2, false), DuelFrame.ZoneRef(1, 1, false)),
            FieldPick.spellTraps(s) { !it.down },
        )
    }

    @Test
    fun matchAnswersOnlyOnATarget() {
        val targets = listOf(DuelFrame.ZoneRef(1, 0, true))
        assertEquals(targets[0], FieldPick.match(targets, 1, 0, true))
        assertNull(FieldPick.match(targets, 1, 0, false))  // right zone, wrong row
        assertNull(FieldPick.match(targets, 0, 0, true))   // wrong side
    }
}

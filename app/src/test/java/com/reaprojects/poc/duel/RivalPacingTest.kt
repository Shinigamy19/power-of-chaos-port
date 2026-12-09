package com.reaprojects.poc.duel

import com.reaprojects.poc.engine.CanAct
import com.reaprojects.poc.engine.DuelState
import com.reaprojects.poc.engine.SetCard
import com.reaprojects.poc.engine.WindowInfo
import com.reaprojects.poc.engine.ZoneMonster
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RivalPacingTest {
    private fun mon(down: Boolean = false, pos: String = "atk", attacked: Boolean = false) =
        ZoneMonster(id = 9, pos = pos, down = down, attacked = attacked, changed = false)

    private fun state(
        current: Int = 1,
        phase: String = "main1",
        lp: List<Int> = listOf(8000, 8000),
        mine: List<ZoneMonster?> = List(5) { null },
        rival: List<ZoneMonster?> = List(5) { null },
        rivalBack: List<SetCard?> = List(5) { null },
        window: WindowInfo = WindowInfo.CLOSED,
        over: Boolean = false,
    ) = DuelState(
        phase = phase, current = current, over = over, winner = -1, lp = lp,
        deck = listOf(30, 30), hand = listOf(listOf(1), listOf(3)),
        mon = listOf(mine, rival), st = listOf(List(5) { null }, rivalBack),
        gy = listOf(emptyList(), emptyList()), window = window, canAct = CanAct.NONE,
    )

    private fun slot(first: ZoneMonster?) = List(5) { if (it == 0) first else null }

    @Test
    fun `a rival attack is read from the board change`() {
        val attack = com.reaprojects.poc.ui.BattleFxPresenter::rivalAttack
        val ready = state(phase = "battle", mine = slot(mon()), rival = slot(mon()))
        val kill = state(phase = "battle", rival = slot(mon(attacked = true)))
        assertEquals(0 to 0, attack(ready, kill))
        // Direct attack: nothing on my side.
        val open = state(phase = "battle", rival = slot(mon()))
        assertEquals(0 to -1, attack(open, kill))
        // The attacker dies on my monster.
        assertEquals(0 to 0, attack(ready, state(phase = "battle", mine = slot(mon()))))
        assertEquals(null, attack(ready, ready))
    }

    @Test
    fun `an idle rival turn plays the opening banners then the End Phase`() {
        val start = state()
        val end = state(current = 0)
        val steps = RivalPacing.plan(start, listOf(end))
        assertEquals(listOf("draw", "standby", "main1", "end"), steps.map { it.state.phase })
        assertEquals(listOf(3370L, 650L, 800L, 1400L), steps.map { it.holdMs })
        // About 6.2 s of this plus the engine overhead; the exe predicts 6.7 s, the footage about 7 s.
        assertTrue(steps.sumOf { it.holdMs } in 6000L..7000L)
    }

    @Test
    fun `a set monster holds for the set effect before the End Phase`() {
        val start = state()
        val placed = state(rival = slot(mon(down = true, pos = "def")))
        val steps = RivalPacing.plan(start, listOf(placed, state(current = 0, rival = slot(mon(down = true, pos = "def")))))
        assertEquals(listOf("draw", "standby", "main1", "main1", "end"), steps.map { it.state.phase })
        assertEquals(RivalPacing.SET_MS + RivalPacing.COMMAND_OVERHEAD_MS, steps[3].holdMs)
    }

    @Test
    fun `a face-up summon holds longer than a set`() {
        val prev = state()
        val next = state(rival = slot(mon()))
        assertEquals(RivalPacing.SUMMON_MS + RivalPacing.COMMAND_OVERHEAD_MS, RivalPacing.holdAfter(prev, next))
    }

    @Test
    fun `an attack on a monster takes declare plus the longer result, a direct one the shorter`() {
        val rival = slot(mon())
        val attacked = slot(mon(attacked = true))
        val vsMonster = RivalPacing.holdAfter(
            state(mine = slot(mon()), rival = rival),
            state(mine = slot(mon()), rival = attacked),
        )
        val direct = RivalPacing.holdAfter(state(rival = rival), state(rival = attacked))
        assertEquals(RivalPacing.ATTACK_DECLARE_MS + RivalPacing.BATTLE_VS_MONSTER_MS + RivalPacing.COMMAND_OVERHEAD_MS, vsMonster)
        assertEquals(RivalPacing.ATTACK_DECLARE_MS + RivalPacing.BATTLE_DIRECT_MS + RivalPacing.COMMAND_OVERHEAD_MS, direct)
        val withDamage = RivalPacing.holdAfter(
            state(rival = rival),
            state(lp = listOf(6000, 8000), rival = attacked),
        )
        assertEquals(direct + RivalPacing.LP_CHANGE_MS, withDamage)
    }

    @Test
    fun `entering the Battle Phase holds for its banner and a position change for the rotation`() {
        assertEquals(
            RivalPacing.BATTLE_BANNER_MS + RivalPacing.COMMAND_OVERHEAD_MS,
            RivalPacing.holdAfter(state(), state(phase = "battle")),
        )
        assertEquals(
            RivalPacing.POSITION_MS + RivalPacing.COMMAND_OVERHEAD_MS,
            RivalPacing.holdAfter(state(rival = slot(mon())), state(rival = slot(mon(pos = "def")))),
        )
    }

    @Test
    fun `a call that resumes after a window skips the opening banners`() {
        val start = state(phase = "main1")
        val steps = RivalPacing.plan(start, listOf(state(current = 0)), opening = false)
        assertEquals(listOf("end"), steps.map { it.state.phase })
    }

    @Test
    fun `an interrupted turn leaves the final state to the caller and shows no End Phase`() {
        val start = state()
        val window = WindowInfo(open = true, owner = 0, kind = "trap", zones = listOf(0))
        val placed = state(rival = slot(mon()))
        val steps = RivalPacing.plan(start, listOf(placed, state(rival = slot(mon()), window = window)))
        assertEquals(listOf("draw", "standby", "main1", "main1"), steps.map { it.state.phase })
    }

    @Test
    fun `no beats means nothing to replay`() {
        assertTrue(RivalPacing.plan(state(), emptyList()).isEmpty())
    }
}

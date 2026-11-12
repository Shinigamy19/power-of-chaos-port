package com.reaprojects.poc.ui

import com.reaprojects.poc.data.CatalogCard
import com.reaprojects.poc.engine.CanAct
import com.reaprojects.poc.engine.DuelState
import com.reaprojects.poc.engine.SetCard
import com.reaprojects.poc.engine.WindowInfo
import com.reaprojects.poc.engine.ZoneMonster
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * T11c/S11 (L31): the original's interaction is a contextual popup with
 * the LEGAL actions for whatever was tapped - the generic button column
 * is gone. This presenter maps engine state -> popup items (labels +
 * enabled flags); the controller API behind each item is unchanged.
 */
class PopupPresenterTest {

    private val monster = CatalogCard(
        id = 42, name = "Summoned Skull", attribute = "Light", level = 6,
        typeCode = "Monster", subType = "Effect", atk = 2450, def = 2000,
    )
    private val spell = CatalogCard(
        id = 13, name = "Draw Spell", attribute = "Spell", level = 0,
        typeCode = "Spell", subType = "Spell", atk = 0, def = 0,
    )
    private val trap = CatalogCard(
        id = 11, name = "Hole Trap", attribute = "Trap", level = 0,
        typeCode = "Trap", subType = "Trap", atk = 0, def = 0,
    )

    private fun canAct(
        summon: Boolean = false,
        setMonster: Boolean = false,
        setSt: Boolean = false,
        activateSpell: Boolean = false,
        enterBattle: Boolean = false,
        attack: Boolean = false,
        changePos: Boolean = false,
        endTurn: Boolean = false,
    ) = CanAct(
        summon = summon, setMonster = setMonster, setSt = setSt,
        activateSpell = activateSpell, enterBattle = enterBattle,
        attack = attack, changePos = changePos, endTurn = endTurn,
    )

    private fun itemsById(items: List<PopupItem>) = items.associate { it.id to it }

    // ------------------------------------------------------- hand cards

    @Test
    fun `a spirit in the hand is activated, never summoned or set`() {
        val spirit = monster.copy(id = 1517, name = "Aqua Spirit", attribute = "Water", level = 4)
        val items = itemsById(
            PopupPresenter.forHandCard(spirit, canAct(summon = true, setMonster = true, activateSpell = true)),
        )
        assertTrue(items.getValue(PopupPresenter.ACTION_ACTIVATE).enabled)
        assertFalse(items.getValue(PopupPresenter.ACTION_SUMMON).enabled)
        assertFalse(items.getValue(PopupPresenter.ACTION_SET_MONSTER).enabled)
    }

    @Test
    fun `hand monster offers Invocar and Set gated by can_act`() {
        val items = itemsById(PopupPresenter.forHandCard(monster, canAct(summon = true, setMonster = false)))
        assertEquals(listOf(PopupPresenter.ACTION_SUMMON, PopupPresenter.ACTION_SET_MONSTER), items.keys.toList())
        assertEquals("Invocar", items.getValue(PopupPresenter.ACTION_SUMMON).label)
        assertTrue(items.getValue(PopupPresenter.ACTION_SUMMON).enabled)
        assertFalse(items.getValue(PopupPresenter.ACTION_SET_MONSTER).enabled)
    }

    @Test
    fun `hand spell offers Activar and Set gated by can_act`() {
        val items = itemsById(PopupPresenter.forHandCard(spell, canAct(setSt = true, activateSpell = true)))
        assertTrue(items.getValue(PopupPresenter.ACTION_ACTIVATE).enabled)
        assertTrue(items.getValue(PopupPresenter.ACTION_SET_ST).enabled)
        assertFalse(items.containsKey(PopupPresenter.ACTION_SUMMON))
    }

    @Test
    fun `hand trap offers only Set`() {
        val items = itemsById(PopupPresenter.forHandCard(trap, canAct(setSt = true, summon = true)))
        assertEquals(listOf(PopupPresenter.ACTION_SET_ST), items.keys.toList())
        assertTrue(items.getValue(PopupPresenter.ACTION_SET_ST).enabled)
    }

    @Test
    fun `no card means no popup`() {
        assertEquals(emptyList<PopupItem>(), PopupPresenter.forHandCard(null, canAct(summon = true)))
    }

    @Test
    fun `every engine action reachable from a hand card appears in some popup`() {
        val all = buildSet {
            addAll(PopupPresenter.forHandCard(monster, canAct(summon = true, setMonster = true)))
            addAll(PopupPresenter.forHandCard(spell, canAct(activateSpell = true, setSt = true)))
            addAll(PopupPresenter.forHandCard(trap, canAct(setSt = true)))
        }.map { it.id }
        for (id in listOf(
            PopupPresenter.ACTION_SUMMON,
            PopupPresenter.ACTION_SET_MONSTER,
            PopupPresenter.ACTION_SET_ST,
            PopupPresenter.ACTION_ACTIVATE,
        )) assertTrue("missing $id", id in all)
    }

    // ---------------------------------------------------- own monsters

    @Test
    fun `own monster in battle offers Atacar and Cambiar from can_act`() {
        val items = itemsById(PopupPresenter.forOwnMonster(canAct(attack = true, changePos = true)))
        assertEquals("Atacar", items.getValue(PopupPresenter.ACTION_ATTACK).label)
        assertTrue(items.getValue(PopupPresenter.ACTION_ATTACK).enabled)
        assertTrue(items.getValue(PopupPresenter.ACTION_CHANGE).enabled)
    }

    @Test
    fun `Atacar is also enabled in Main1 when the battle entry is legal`() {
        // The one-tap battle entry (L24): can_act.attack is only true INSIDE
        // battle; in Main1 the popup must still offer Atacar via enter_battle.
        val items = itemsById(PopupPresenter.forOwnMonster(canAct(enterBattle = true)))
        assertTrue(items.getValue(PopupPresenter.ACTION_ATTACK).enabled)
        assertFalse(items.getValue(PopupPresenter.ACTION_CHANGE).enabled)
    }

    @Test
    fun `own monster with nothing legal offers nothing`() {
        assertEquals(emptyList<PopupItem>(), PopupPresenter.forOwnMonster(canAct()))
    }

    // ---------------------------------------------------------- window

    @Test
    fun `an own monster with a field effect gets an enabled Activar even with nothing else legal`() {
        val items = itemsById(PopupPresenter.forOwnMonster(canAct(), activatable = true))
        assertTrue(items.getValue(PopupPresenter.ACTION_ACTIVATE_MONSTER).enabled)
        assertFalse(items.getValue(PopupPresenter.ACTION_ATTACK).enabled)
        assertEquals(emptyList<PopupItem>(), PopupPresenter.forOwnMonster(canAct()))
    }

    @Test
    fun `trap window offers one Activar per candidate zone plus Omitir`() {
        val items = PopupPresenter.forWindow(listOf(0, 3)) { zone -> "Trampa $zone" }
        assertEquals(3, items.size)
        assertEquals("Activar: Trampa 0", items[0].label)
        assertEquals(PopupPresenter.ACTION_RESOLVE_WINDOW, items.last().id)
        assertEquals("Omitir", items.last().label)
        assertTrue(items.all { it.enabled })
    }

    @Test
    fun `T120 self window offers Activar with the card name plus Omitir`() {
        val items = PopupPresenter.forSelfWindow("Sangan")
        assertEquals(
            listOf(PopupPresenter.ACTION_ACTIVATE_SELF, PopupPresenter.ACTION_RESOLVE_WINDOW),
            items.map { it.id },
        )
        assertEquals("Activar: Sangan", items[0].label)
        assertEquals("Omitir", items[1].label)
        assertTrue(items.all { it.enabled })
    }

    @Test
    fun `empty window zone list offers only Omitir`() {
        val items = PopupPresenter.forWindow(emptyList()) { "x" }
        assertEquals(listOf(PopupPresenter.ACTION_RESOLVE_WINDOW), items.map { it.id })
    }

    // ---------------------------------------------------- field / global

    private fun state(
        phase: String = "main1",
        current: Int = 0,
        over: Boolean = false,
        windowOpen: Boolean = false,
        endTurn: Boolean = false,
    ) = DuelState(
        phase = phase, current = current, over = over, winner = -1,
        lp = listOf(8000, 8000), deck = listOf(30, 30),
        hand = listOf(emptyList(), emptyList()),
        mon = List(2) { emptyList<ZoneMonster?>() },
        st = List(2) { emptyList<SetCard?>() },
        gy = List(2) { emptyList<Int>() },
        window = WindowInfo(open = windowOpen, owner = if (windowOpen) 0 else -1),
        canAct = canAct(endTurn = endTurn),
    )

    @Test
    fun `field tap in battle offers Principal 2 and Fin de turno`() {
        val items = itemsById(PopupPresenter.forFieldTap(state(phase = "battle", endTurn = true)))
        assertEquals("Principal 2", items.getValue(PopupPresenter.ACTION_MAIN2).label)
        assertTrue(items.getValue(PopupPresenter.ACTION_MAIN2).enabled)
        assertTrue(items.getValue(PopupPresenter.ACTION_END_TURN).enabled)
    }

    @Test
    fun `Principal 2 is disabled outside battle or during a window`() {
        assertFalse(itemsById(PopupPresenter.forFieldTap(state(phase = "main1")))
            .getValue(PopupPresenter.ACTION_MAIN2).enabled)
        assertFalse(itemsById(PopupPresenter.forFieldTap(state(phase = "battle", current = 1)))
            .getValue(PopupPresenter.ACTION_MAIN2).enabled)
        assertFalse(itemsById(PopupPresenter.forFieldTap(state(phase = "battle", windowOpen = true)))
            .getValue(PopupPresenter.ACTION_MAIN2).enabled)
        assertFalse(itemsById(PopupPresenter.forFieldTap(state(phase = "battle", over = true)))
            .getValue(PopupPresenter.ACTION_MAIN2).enabled)
    }

    @Test
    fun `Fin de turno follows can_act_end_turn`() {
        assertTrue(itemsById(PopupPresenter.forFieldTap(state(endTurn = true)))
            .getValue(PopupPresenter.ACTION_END_TURN).enabled)
        assertFalse(itemsById(PopupPresenter.forFieldTap(state(endTurn = false)))
            .getValue(PopupPresenter.ACTION_END_TURN).enabled)
    }
}

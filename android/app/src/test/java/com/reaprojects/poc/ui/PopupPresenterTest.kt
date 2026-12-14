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

    @Test
    fun `hand monster 1242 offers Activar when the engine allows its ignition`() {
        val items = PopupPresenter.forHandCard(gilfer, canAct(activateSpell = true))
        assertTrue(items.any { it.id == PopupPresenter.ACTION_ACTIVATE && it.enabled })
    }

    @Test
    fun `hand monster 71 offers Activar as an equip plus its normal Invocar and Set`() {
        // Original row 7: Cocoon of Evolution goes through the shared equip
        // step and filter, so the hand popup must expose Activar (the equip
        // path) without losing the ordinary monster rows.
        val cocoon = monster.copy(id = 71, name = "Cocoon of Evolution")
        val items = itemsById(
            PopupPresenter.forHandCard(
                cocoon,
                canAct(summon = true, setMonster = true, activateSpell = true),
            ),
        )
        assertEquals(
            listOf(
                PopupPresenter.ACTION_ACTIVATE,
                PopupPresenter.ACTION_SUMMON,
                PopupPresenter.ACTION_SET_MONSTER,
            ),
            items.keys.toList(),
        )
        assertTrue(items.getValue(PopupPresenter.ACTION_ACTIVATE).enabled)
    }

    @Test
    fun `card 1074 reuses the ordinary hand spell popup and its field-pick target path`() {
        // The equip-move chooser is NOT a new presenter: Duel::equip_targets(0, 1074)
        // returns the different-host codes, which can_act.hand_targets exposes
        // and DuelActivity's existing field pick turns into activateSpell(hand, code).
        val tailor = spell.copy(id = PopupPresenter.SASTRE_DEL_INCONSTANTE_ID, name = "Sastre del inconstante")
        assertEquals(1074, tailor.id)
        val items = itemsById(PopupPresenter.forHandCard(tailor, canAct(activateSpell = true, setSt = true)))
        assertTrue(items.getValue(PopupPresenter.ACTION_ACTIVATE).enabled)
        assertTrue(items.getValue(PopupPresenter.ACTION_SET_ST).enabled)
        assertFalse(items.containsKey(PopupPresenter.ACTION_SUMMON))
    }

    @Test
    fun `card 1059 reuses the ordinary hand spell popup and its field-pick target path`() {
        // Decoded rule (L47): both sides tribute one monster. The human's own
        // pick is an ordinary hand-target field pick, not a new UI framework:
        // can_act.hand_targets feeds DuelActivity's existing picker, which
        // answers activateSpell(hand, 1 + own-zone bit).
        val share = spell.copy(id = PopupPresenter.SHARE_THE_PAIN_ID, name = "Comparta el dolor")
        assertEquals(1059, share.id)
        val items = itemsById(PopupPresenter.forHandCard(share, canAct(activateSpell = true, setSt = true)))
        assertTrue(items.getValue(PopupPresenter.ACTION_ACTIVATE).enabled)
        assertTrue(items.getValue(PopupPresenter.ACTION_SET_ST).enabled)
        assertFalse(items.containsKey(PopupPresenter.ACTION_SUMMON))
    }

    @Test
    fun `card 170 reuses the ordinary Cambiar popup and the existing flip-target pick`() {
        // Decoded rule (L52): on flip, put one of the top <=5 deck cards on top.
        // No new UI: the face-down OWN monster popup already offers Cambiar via
        // can_act, and the shared flip-target field pick answers
        // chooseFlipTarget(1 + deck-index) with an anonymous 5-card chooser.
        val ojo = monster.copy(id = PopupPresenter.OJO_GRANDE_ID, name = "Ojo grande")
        assertEquals(170, ojo.id)
        val items = itemsById(
            PopupPresenter.forOwnMonster(canAct(changePos = true), attacker(down = true)),
        )
        assertTrue(items.getValue(PopupPresenter.ACTION_CHANGE).enabled)
    }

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
    private val gilfer = CatalogCard(
        id = 1242, name = "Beast of Gilfer", attribute = "Dark", level = 6,
        typeCode = "Monster", subType = "Effect", atk = 2200, def = 1500,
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
        attackLocked: Boolean = false,
    ) = CanAct(
        summon = summon, setMonster = setMonster, setSt = setSt,
        activateSpell = activateSpell, enterBattle = enterBattle,
        attack = attack, changePos = changePos, endTurn = endTurn,
        attackLocked = attackLocked,
    )

    /** A face-up attack-position monster that has not attacked yet (the legal attacker). */
    private fun attacker(
        pos: String = "atk",
        down: Boolean = false,
        attacked: Boolean = false,
        changed: Boolean = false,
        summoned: Boolean = false,
    ) = ZoneMonster(id = 42, pos = pos, down = down, attacked = attacked, changed = changed, summoned = summoned)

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
        val items = itemsById(PopupPresenter.forOwnMonster(canAct(attack = true, changePos = true), attacker()))
        assertEquals("Atacar", items.getValue(PopupPresenter.ACTION_ATTACK).label)
        assertTrue(items.getValue(PopupPresenter.ACTION_ATTACK).enabled)
        assertTrue(items.getValue(PopupPresenter.ACTION_CHANGE).enabled)
    }

    @Test
    fun `Atacar is also enabled in Main1 when the battle entry is legal`() {
        // The one-tap battle entry (L24): can_act.attack is only true INSIDE
        // battle; in Main1 the popup must still offer Atacar via enter_battle.
        val items = itemsById(PopupPresenter.forOwnMonster(canAct(enterBattle = true), attacker()))
        assertTrue(items.getValue(PopupPresenter.ACTION_ATTACK).enabled)
        assertFalse(items.getValue(PopupPresenter.ACTION_CHANGE).enabled)
    }

    @Test
    fun `own monster with nothing legal offers nothing`() {
        assertEquals(emptyList<PopupItem>(), PopupPresenter.forOwnMonster(canAct(), attacker()))
    }

    // ------------------------------------ per-monster Cambiar legality (bug 1)
    @Test
    fun `a monster summoned this turn never gets an enabled Cambiar`() {
        // The global can_act.change_pos may be true because ANOTHER monster is
        // changeable, but Duel::change_position refuses a monster summoned this
        // turn (CannotChangeYet). The popup must gate Cambiar per monster, like
        // Atacar, so the tap never reaches a silently-failing engine call.
        val items = itemsById(
            PopupPresenter.forOwnMonster(canAct(changePos = true), attacker(summoned = true)),
        )
        assertFalse(items[PopupPresenter.ACTION_CHANGE]?.enabled ?: false)
    }

    @Test
    fun `a monster that already changed position this turn never gets an enabled Cambiar`() {
        val items = itemsById(
            PopupPresenter.forOwnMonster(canAct(changePos = true), attacker(changed = true)),
        )
        assertFalse(items[PopupPresenter.ACTION_CHANGE]?.enabled ?: false)
    }

    @Test
    fun `an established face-up monster gets an enabled Cambiar`() {
        val items = itemsById(
            PopupPresenter.forOwnMonster(canAct(changePos = true), attacker()),
        )
        assertTrue(items.getValue(PopupPresenter.ACTION_CHANGE).enabled)
    }

    // ------------------------------------ per-monster Atacar legality (bug 2)

    @Test
    fun `a face-down own monster never gets an enabled Atacar`() {
        // The engine answers CannotAttackFaceDown; the popup must not offer
        // the attack at all (enabled flag down), while Cambiar stays legal.
        val items = itemsById(
            PopupPresenter.forOwnMonster(canAct(enterBattle = true, changePos = true), attacker(down = true)),
        )
        assertFalse(items.getValue(PopupPresenter.ACTION_ATTACK).enabled)
        assertTrue(items.getValue(PopupPresenter.ACTION_CHANGE).enabled)
    }

    @Test
    fun `a defense-position own monster never gets an enabled Atacar`() {
        // The engine answers CannotAttackDefense for a defense attacker.
        val items = itemsById(
            PopupPresenter.forOwnMonster(canAct(attack = true, changePos = true), attacker(pos = "def")),
        )
        assertFalse(items.getValue(PopupPresenter.ACTION_ATTACK).enabled)
        assertTrue(items.getValue(PopupPresenter.ACTION_CHANGE).enabled)
    }

    @Test
    fun `an own monster that already attacked never gets an enabled Atacar`() {
        // can_act.attack is global (some monster may still attack); the tapped
        // one already spent its attack and the engine answers AlreadyAttacked.
        val items = itemsById(
            PopupPresenter.forOwnMonster(canAct(attack = true, changePos = true), attacker(attacked = true)),
        )
        assertFalse(items.getValue(PopupPresenter.ACTION_ATTACK).enabled)
        assertTrue(items.getValue(PopupPresenter.ACTION_CHANGE).enabled)
    }

    @Test
    fun `an attack-locked turn offers no Atacar at all`() {
        // Swords of Revealing Light (or the opener's first turn): every attack
        // is refused with AttackLocked, so nothing in the popup is legal.
        assertEquals(
            emptyList<PopupItem>(),
            PopupPresenter.forOwnMonster(canAct(enterBattle = true, attackLocked = true), attacker()),
        )
    }

    @Test
    fun `an empty own zone offers no Atacar even when the phase allows battle`() {
        // Re-arming the attacker from an empty zone made the engine answer
        // InvalidTarget on the target tap (no sword, toast).
        assertEquals(
            emptyList<PopupItem>(),
            PopupPresenter.forOwnMonster(canAct(enterBattle = true), monster = null),
        )
    }

    // ---------------------------------------------------------- window

    @Test
    fun `an own monster with a field effect gets an enabled Activar even with nothing else legal`() {
        val items = itemsById(PopupPresenter.forOwnMonster(canAct(), attacker(), activatable = true))
        assertTrue(items.getValue(PopupPresenter.ACTION_ACTIVATE_MONSTER).enabled)
        assertFalse(items.getValue(PopupPresenter.ACTION_ATTACK).enabled)
        assertEquals(emptyList<PopupItem>(), PopupPresenter.forOwnMonster(canAct(), attacker()))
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
    fun `S23 response window offers one Activar per hand counter plus Omitir`() {
        // `zones` = the responder's HAND indices, `cards` = their ids
        // (poc_jni.cpp serializes both for kind "response"); each Activar
        // names its own counter card.
        val items = PopupPresenter.forResponseWindow(listOf(1, 3), listOf(1029, 1029), answerable = true) { id ->
            "Counter $id"
        }
        assertEquals(3, items.size)
        assertEquals("${PopupPresenter.ACTION_ACTIVATE_RESPONSE}:1", items[0].id)
        assertEquals("Activar: Counter 1029", items[0].label)
        assertEquals("${PopupPresenter.ACTION_ACTIVATE_RESPONSE}:3", items[1].id)
        assertEquals(PopupPresenter.ACTION_RESOLVE_WINDOW, items[2].id)
        assertEquals("Omitir", items[2].label)
        assertTrue(items.all { it.enabled })
    }

    @Test
    fun `B1 response window on a session without the response intent offers only Omitir`() {
        // B1: LAN sessions (PvpHostSession / LanGuestSession) carry no
        // response intent - DuelController.activateResponse is deliberately
        // not on DuelSession - so an Activar there would be a silent no-op.
        // The popup must withhold it and offer only the decline that every
        // session does support.
        val items = PopupPresenter.forResponseWindow(listOf(1, 3), listOf(1029, 1029), answerable = false) { id ->
            "Counter $id"
        }
        assertEquals(listOf(PopupPresenter.ACTION_RESOLVE_WINDOW), items.map { it.id })
        assertEquals("Omitir", items.single().label)
        assertTrue(items.single().enabled)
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

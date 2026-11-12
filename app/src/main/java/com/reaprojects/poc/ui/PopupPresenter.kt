package com.reaprojects.poc.ui

import com.reaprojects.poc.data.CatalogCard
import com.reaprojects.poc.engine.CanAct
import com.reaprojects.poc.engine.DuelState

/**
 * T11c/S11 (L31): the original's interaction is a CONTEXTUAL POPUP with
 * the legal actions for whatever was tapped - the generic right-side
 * button column is gone. This presenter is the pure mapping
 * engine-state -> popup items (id + Spanish label + enabled flag); every
 * id maps 1:1 to an existing [com.reaprojects.poc.duel.DuelController]
 * call whose semantics are unchanged.
 */
data class PopupItem(val id: String, val label: String, val enabled: Boolean)

object PopupPresenter {

    const val ACTION_SUMMON = "summon"
    const val ACTION_SET_MONSTER = "set_monster"
    const val ACTION_SET_ST = "set_st"
    const val ACTION_ACTIVATE = "activate_spell"
    const val ACTION_ATTACK = "attack"
    const val ACTION_CHANGE = "change_pos"
    const val ACTION_ACTIVATE_MONSTER = "activate_monster"
    const val ACTION_MAIN2 = "enter_main2"
    const val ACTION_END_TURN = "end_turn"
    const val ACTION_RESOLVE_WINDOW = "resolve_window"
    const val ACTION_ACTIVATE_TRAP = "activate_trap"
    const val ACTION_ACTIVATE_SELF = "activate_self"

    /** Aqua Spirit and Garuda the Wind Spirit. */
    val SPIRIT_IDS = setOf(1517, 1519)

    fun isMonster(card: CatalogCard): Boolean =
        card.typeCode != "Spell" && card.typeCode != "Trap"

    /** Popup for a tapped HAND card, gated by `can_act` exactly like the old buttons. */
    fun forHandCard(card: CatalogCard?, canAct: CanAct): List<PopupItem> {
        card ?: return emptyList()
        return when {
            // Aqua Spirit / Garuda: activated from the hand (Special Summon by removing a
            // monster of their Attribute from the Graveyard); no Summon, no Set.
            isMonster(card) && card.id in SPIRIT_IDS -> listOf(
                PopupItem(ACTION_ACTIVATE, "Activar", canAct.activateSpell),
                PopupItem(ACTION_SUMMON, "Invocar", false),
                PopupItem(ACTION_SET_MONSTER, "Set", false),
            )
            // A ritual monster is only summoned by its ritual spell.
            isMonster(card) && card.subType == "Ritual" -> listOf(
                PopupItem(ACTION_SUMMON, "Invocar", false),
                PopupItem(ACTION_SET_MONSTER, "Set", false),
            )
            isMonster(card) -> listOf(
                PopupItem(ACTION_SUMMON, "Invocar", canAct.summon),
                PopupItem(ACTION_SET_MONSTER, "Set", canAct.setMonster),
            )
            card.typeCode == "Spell" -> listOf(
                PopupItem(ACTION_ACTIVATE, "Activar", canAct.activateSpell),
                PopupItem(ACTION_SET_ST, "Set", canAct.setSt),
            )
            else -> listOf(
                PopupItem(ACTION_SET_ST, "Set", canAct.setSt),
            )
        }
    }

    /**
     * Popup for a tapped OWN face-up monster: Atacar / Cambiar from
     * `can_act` - both listed with enabled flags (like the hand popup),
     * shown only when at least one is legal. Atacar is also enabled in
     * Main1 through `enter_battle` (the one-tap battle entry fixed on
     * device in L24: `can_act.attack` is only true INSIDE battle).
     */
    fun forOwnMonster(canAct: CanAct, activatable: Boolean = false): List<PopupItem> {
        val canAttack = canAct.attack || canAct.enterBattle
        if (!canAttack && !canAct.changePos && !activatable) return emptyList()
        val items = mutableListOf(
            PopupItem(ACTION_ATTACK, "Atacar", canAttack),
            PopupItem(ACTION_CHANGE, "Cambiar", canAct.changePos),
        )
        // A monster with a field effect it can activate now (Cannon Soldier...).
        if (activatable) items += PopupItem(ACTION_ACTIVATE_MONSTER, "Activar", true)
        return items
    }

    /** Trap-activation window: one "Activar: <name>" per candidate zone + Omitir. */
    fun forWindow(zones: List<Int>, nameOf: (Int) -> String): List<PopupItem> =
        zones.map { zone -> PopupItem("$ACTION_ACTIVATE_TRAP:$zone", "Activar: ${nameOf(zone)}", true) } +
            PopupItem(ACTION_RESOLVE_WINDOW, "Omitir", true)

    /** T120: destroyed-card trigger window: Activar <name> + Omitir. */
    fun forSelfWindow(cardName: String): List<PopupItem> = listOf(
        PopupItem(ACTION_ACTIVATE_SELF, "Activar: $cardName", true),
        PopupItem(ACTION_RESOLVE_WINDOW, "Omitir", true),
    )

    /**
     * Popup for tapping an EMPTY field area: the original-style
     * Principal 2 / Fin de turno pair. Main Phase 2 keeps the exact
     * enable rule of the old button (battle phase, player's turn, no
     * open window, duel not over - the engine still validates).
     */
    fun forFieldTap(state: DuelState): List<PopupItem> {
        val main2 = state.phase == "battle" && state.current == 0 &&
            !state.window.open && !state.over
        return listOf(
            PopupItem(ACTION_MAIN2, "Principal 2", main2),
            PopupItem(ACTION_END_TURN, "Fin de turno", state.canAct.endTurn),
        )
    }
}

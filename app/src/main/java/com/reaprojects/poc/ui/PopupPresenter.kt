package com.reaprojects.poc.ui

import com.reaprojects.poc.data.GameText.tr
import com.reaprojects.poc.data.CatalogCard
import com.reaprojects.poc.engine.CanAct
import com.reaprojects.poc.engine.DuelState
import com.reaprojects.poc.engine.ZoneMonster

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
    /** S23: answer a response window (`<action>:<hand index>` of the counter). */
    const val ACTION_ACTIVATE_RESPONSE = "activate_response"

    /** Aqua Spirit and Garuda the Wind Spirit. */
    val SPIRIT_IDS = setOf(1517, 1519)

    /**
     * Monsters that the original plays from the hand as an EQUIP: Cocoon of
     * Evolution 71 (row 7 of the handler table uses the shared equip step and
     * filter). They keep their normal Invocar/Set rows and gain Activar.
     */
    val MONSTER_EQUIP_IDS = setOf(71)

    /**
     * Card 1074 "Sastre del inconstante" (Kaiba tutorial 4). EXE row 0x5abed8
     * -> handler FUN_0055c080 at 0x55c080-0x55c17e, filter FUN_00550b10:
     * rebind one own equip from its face-up host to a DIFFERENT valid host.
     * The exact response window is undecoded, so the ports model it as a hand
     * Ignition. No new presenter is needed: this is an ordinary hand SPELL,
     * so [forHandCard] offers the standard Activar row, and the engine's
     * `can_act.hand_targets` (Duel::equip_targets(viewer, 1074)) already feeds
     * the existing field-pick path, which answers activateSpell(hand, choice)
     * with the shared 1 + side*5 + zone code. Keeping the id here documents
     * that reuse and lets the popup test pin it.
     */
    const val SASTRE_DEL_INCONSTANTE_ID = 1074

    /**
     * Card 1059 "Comparta el dolor" (Share the Pain, Kaiba tutorial 6).
     * odd/tasks/battle-phase-parity.md L47: the decoded EXE rule makes BOTH
     * sides tribute one monster. As with 1074, no new presenter is needed:
     * it is an ordinary hand SPELL, so [forHandCard] offers the standard
     * Activar row (gated by `can_act.activateSpell`, whose core requirement is
     * "a monster on each field"). The human's own-tribute pick travels through
     * the engine's existing `can_act.hand_targets` and DuelActivity's field-pick
     * path as `activateSpell(hand, 1 + own-zone bit)`; the opponent's monster
     * is auto-picked by the engine. Keeping the id here documents that reuse.
     */
    const val SHARE_THE_PAIN_ID = 1059

    /**
     * Card 170 "Ojo grande" (Big Eye, Kaiba tutorial 2). parity log L52: the
     * decoded FLIP handler 0x555d30 lists the controller's top <=5 deck cards
     * and puts the chosen one ON TOP (choice = 1 + index, 0 = already on top).
     * The flip trigger itself was not independently located (the one documented
     * uncertainty); the port models the human as always the activator. No new
     * presenter is needed: a tapped face-down OWN monster already gets the
     * ordinary Cambiar row from [forOwnMonster], and the existing flip-target
     * field pick answers `chooseFlipTarget(1 + index)` through the same shared
     * anonymous 5-card chooser used by every other flip effect. Keeping the id
     * here documents that reuse and lets the popup test pin it.
     */
    const val OJO_GRANDE_ID = 170

    fun isMonster(card: CatalogCard): Boolean =
        card.typeCode != "Spell" && card.typeCode != "Trap"

    /** Popup for a tapped HAND card, gated by `can_act` exactly like the old buttons. */
    fun forHandCard(card: CatalogCard?, canAct: CanAct): List<PopupItem> {
        card ?: return emptyList()
        return when {
            // Aqua Spirit / Garuda: activated from the hand (Special Summon by removing a
            // monster of their Attribute from the Graveyard); no Summon, no Set.
            isMonster(card) && card.id in SPIRIT_IDS -> listOf(
                PopupItem(ACTION_ACTIVATE, tr("Activar"), canAct.activateSpell),
                PopupItem(ACTION_SUMMON, tr("Invocar"), false),
                PopupItem(ACTION_SET_MONSTER, tr("Set"), false),
            )
            // A ritual monster is only summoned by its ritual spell.
            isMonster(card) && card.subType == "Ritual" -> listOf(
                PopupItem(ACTION_SUMMON, tr("Invocar"), false),
                PopupItem(ACTION_SET_MONSTER, tr("Set"), false),
            )
            // D11 (L82): Beast of Gilfer 1242 has an Ignition hand effect
            // (approximation of the original's Graveyard activation).
            isMonster(card) && card.id == 1242 -> listOf(
                PopupItem(ACTION_ACTIVATE, tr("Activar"), canAct.activateSpell),
                PopupItem(ACTION_SUMMON, tr("Invocar"), canAct.summon),
                PopupItem(ACTION_SET_MONSTER, tr("Set"), canAct.setMonster),
            )
            // A monster that also equips (71): Activar is the equip activation,
            // gated per card by can_act.hand_activatable in DuelActivity.
            isMonster(card) && card.id in MONSTER_EQUIP_IDS -> listOf(
                PopupItem(ACTION_ACTIVATE, tr("Activar"), canAct.activateSpell),
                PopupItem(ACTION_SUMMON, tr("Invocar"), canAct.summon),
                PopupItem(ACTION_SET_MONSTER, tr("Set"), canAct.setMonster),
            )
            isMonster(card) -> listOf(
                PopupItem(ACTION_SUMMON, tr("Invocar"), canAct.summon),
                PopupItem(ACTION_SET_MONSTER, tr("Set"), canAct.setMonster),
            )
            card.typeCode == "Spell" -> listOf(
                PopupItem(ACTION_ACTIVATE, tr("Activar"), canAct.activateSpell),
                PopupItem(ACTION_SET_ST, tr("Set"), canAct.setSt),
            )
            else -> listOf(
                PopupItem(ACTION_SET_ST, tr("Set"), canAct.setSt),
            )
        }
    }

    /**
     * Popup for a tapped OWN monster: Atacar / Cambiar from `can_act` -
     * both listed with enabled flags (like the hand popup), shown only
     * when at least one is legal. Atacar is also enabled in Main1 through
     * `enter_battle` (the one-tap battle entry fixed on device in L24:
     * `can_act.attack` is only true INSIDE battle), and it is gated per
     * monster by [canAttackWith] so the popup never offers an attack the
     * engine would reject (`CannotAttackFaceDown`, `CannotAttackDefense`,
     * `AlreadyAttacked`, `AttackLocked`).
     */
    fun forOwnMonster(canAct: CanAct, monster: ZoneMonster?, activatable: Boolean = false): List<PopupItem> {
        val canAttack = canAttackWith(monster, canAct)
        val canChange = canChangeWith(monster, canAct)
        if (!canAttack && !canChange && !activatable) return emptyList()
        val items = mutableListOf(
            PopupItem(ACTION_ATTACK, tr("Atacar"), canAttack),
            PopupItem(ACTION_CHANGE, tr("Cambiar"), canChange),
        )
        // A monster with a field effect it can activate now (Cannon Soldier...).
        if (activatable) items += PopupItem(ACTION_ACTIVATE_MONSTER, tr("Activar"), true)
        return items
    }

    /**
     * Whether [monster] could declare an attack right now. The `can_act`
     * flags are global (some monster may attack / the phase may start), so
     * the popup must also check the per-monster gates of `Duel::attack`
     * the state snapshot exposes (face-up, attack position, not already
     * attacked) plus the turn-level refusal ([CanAct.attackLocked]: Swords
     * of Revealing Light, a continuous card, the opener's first turn).
     * Without the gate the popup offered attacks the engine answered with
     * `CannotAttackFaceDown` / `CannotAttackDefense` / `AlreadyAttacked` /
     * `AttackLocked` - and the toast arrived only after the battle sword
     * was armed and cancelled again (bug 2).
     */
    fun canAttackWith(monster: ZoneMonster?, canAct: CanAct): Boolean =
        !canAct.attackLocked &&
            (canAct.attack || canAct.enterBattle) &&
            monster != null && !monster.down && monster.pos == "atk" && !monster.attacked

    /**
     * Bug 1: per-monster position-change legality. `can_act.change_pos` is a
     * GLOBAL flag (true when SOME monster is changeable), but `Duel::change_position`
     * (duel.cpp:1116) refuses THIS monster when it was summoned this turn or
     * already changed position. Gate Cambiar by the tapped monster's own flags
     * so a legal-looking button never reaches a silently-failing engine call.
     */
    fun canChangeWith(monster: ZoneMonster?, canAct: CanAct): Boolean =
        canAct.changePos && monster != null && !monster.summoned && !monster.changed

    /** Trap-activation window: one "Activar: <name>" per candidate zone + Omitir. */
    fun forWindow(zones: List<Int>, nameOf: (Int) -> String): List<PopupItem> =
        zones.map { zone -> PopupItem("$ACTION_ACTIVATE_TRAP:$zone", "Activar: ${nameOf(zone)}", true) } +
            PopupItem(ACTION_RESOLVE_WINDOW, tr("Omitir"), true)

    /** T120: destroyed-card trigger window: Activar <name> + Omitir. */
    fun forSelfWindow(cardName: String): List<PopupItem> = listOf(
        PopupItem(ACTION_ACTIVATE_SELF, "Activar: $cardName", true),
        PopupItem(ACTION_RESOLVE_WINDOW, tr("Omitir"), true),
    )

    /**
     * S23: response window (Magic Jammer / Seven Tools). [zones] holds the
     * responder's HAND indices, [cards] their ids (parallel lists from
     * `window.zones`/`window.cards`); each Activar names its own counter,
     * Omitir declines and lets the pending activation resolve (S23.3).
     * The original's response dialog art was never measured - reusing this
     * popup style is the declared assumption of S23.5.
     *
     * B1: [answerable] is false on a session that carries no response
     * intent (the LAN DuelSession implementations - see
     * DuelController.activateResponse). Those sessions still MUST see the
     * window (the engine blocks until it is answered), but Activar would
     * be a silent no-op there, so only the decline item is offered.
     */
    fun forResponseWindow(
        zones: List<Int>,
        cards: List<Int>,
        answerable: Boolean,
        nameOf: (Int) -> String,
    ): List<PopupItem> {
        if (!answerable) return listOf(PopupItem(ACTION_RESOLVE_WINDOW, tr("Omitir"), true))
        return zones.indices.mapNotNull { i ->
            val cardId = cards.getOrNull(i) ?: return@mapNotNull null
            PopupItem("$ACTION_ACTIVATE_RESPONSE:${zones[i]}", "Activar: ${nameOf(cardId)}", true)
        } + PopupItem(ACTION_RESOLVE_WINDOW, tr("Omitir"), true)
    }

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
            PopupItem(ACTION_MAIN2, tr("Principal 2"), main2),
            PopupItem(ACTION_END_TURN, tr("Fin de turno"), state.canAct.endTurn),
        )
    }
}

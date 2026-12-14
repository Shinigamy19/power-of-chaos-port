package com.reaprojects.poc.ui

import com.reaprojects.poc.engine.DuelState
import com.reaprojects.poc.engine.SetCard

/**
 * Choosers that point at the field, as the original does ("Designa al
 * monstruo que deseas destruir." + OK, then the cursor picks the monster on
 * the board). A [Request] names the zones that may be tapped; the zone grid
 * highlights them and the first tap on one of them answers.
 *
 * Player 0 is the viewer's own side and player 1 the rival's, the same
 * convention as the engine's choice encodings (see [PickPresenter]).
 */
object FieldPick {
    class Request(
        val message: String,
        val targets: List<DuelFrame.ZoneRef>,
        /** A tap outside the targets backs out (hand activations); windows cannot. */
        val cancelable: Boolean,
        /** Tied to an open trigger window (closes with it) instead of the own turn. */
        val windowBound: Boolean,
        val onPick: (DuelFrame.ZoneRef) -> Unit,
    )

    /** Monsters on the chosen sides, face-down ones included. */
    fun monsters(
        state: DuelState,
        own: Boolean = true,
        rival: Boolean = true,
        skip: Set<DuelFrame.ZoneRef> = emptySet(),
    ): List<DuelFrame.ZoneRef> {
        val out = mutableListOf<DuelFrame.ZoneRef>()
        for (player in 0..1) {
            if ((player == 0 && !own) || (player == 1 && !rival)) continue
            state.mon.getOrNull(player).orEmpty().forEachIndexed { zone, monster ->
                val ref = DuelFrame.ZoneRef(player, zone, monsterRow = true)
                if (monster != null && ref !in skip) out += ref
            }
        }
        return out
    }

    /** Empty monster zones Ground Collapse does not block, on both sides. */
    fun openMonsterZones(state: DuelState, skip: Set<DuelFrame.ZoneRef> = emptySet()): List<DuelFrame.ZoneRef> {
        val out = mutableListOf<DuelFrame.ZoneRef>()
        for (player in 0..1) {
            val blocked = state.blocked.getOrNull(player) ?: 0
            state.mon.getOrNull(player).orEmpty().forEachIndexed { zone, monster ->
                val ref = DuelFrame.ZoneRef(player, zone, monsterRow = true)
                if (monster == null && (blocked shr zone) and 1 == 0 && ref !in skip) out += ref
            }
        }
        return out
    }

    /** Spell / trap row cards on both sides that [accept] allows. */
    fun spellTraps(
        state: DuelState,
        accept: (SetCard) -> Boolean = { true },
    ): List<DuelFrame.ZoneRef> {
        val out = mutableListOf<DuelFrame.ZoneRef>()
        for (player in 0..1) {
            state.st.getOrNull(player).orEmpty().forEachIndexed { zone, card ->
                if (card != null && accept(card)) {
                    out += DuelFrame.ZoneRef(player, zone, monsterRow = false)
                }
            }
        }
        return out
    }

    /** The target a tap landed on, or null when it missed every one. */
    fun match(
        targets: List<DuelFrame.ZoneRef>,
        player: Int,
        zone: Int,
        monsterRow: Boolean,
    ): DuelFrame.ZoneRef? =
        targets.firstOrNull { it.player == player && it.zone == zone && it.monsterRow == monsterRow }
}

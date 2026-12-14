package com.reaprojects.poc.audio

import com.reaprojects.poc.engine.DuelState

/**
 * PURE state-diff event detection (S7/T7): derives [PocEvent]s from two
 * consecutive [DuelState] snapshots. No Android types, no engine changes —
 * 100% JVM-testable (StateDiffDetectorTest).
 *
 * Rules (parent-designed, L-task T7):
 * 1. turn_changed: `current` flipped.
 * 2. monster_summoned(side, id): a `mon` slot went null -> non-null.
 * 3. monster_destroyed(side, id): a `mon` slot went non-null -> null and
 *    the duel is not over.
 * 4. damage(side, amount): lp strictly decreased; amount = the delta.
 * 5. direct attack MERGED into damage: the same lp drop with no zone
 *    change anywhere carries direct=true.
 * 6. window_open: `window.open` went false -> true.
 * 7. duel_won(winner): `over` went false -> true (emitted exactly once;
 *    a frozen over-state diffs to nothing).
 * 8. spell_activated(side, id): the hand shrank by exactly one card with
 *    no monster appearing, no set card entering the st zone and no open
 *    window (a set/summon also shrinks the hand but is NOT an activation).
 *
 * Identical events inside one snapshot pair are deduplicated.
 */
object StateDiffDetector {

    fun detect(prev: DuelState, next: DuelState): List<PocEvent> {
        val events = mutableListOf<PocEvent>()

        if (prev.current != next.current) {
            events += PocEvent.TurnChanged(next.current)
        }
        if (prev.phase != next.phase && next.phase == BATTLE) {
            events += PocEvent.PhaseChanged(BATTLE)
        }

        // T123: monsters that merely changed side. Their arrival on one field
        // and departure from the other are NOT a summon and a destruction.
        val seenControl = prev.controlChanges.maxOfOrNull { it.seq } ?: 0
        val newControl = next.controlChanges.filter { it.seq > seenControl }
        val movedIn = newControl.map { it.to to it.id }.toMutableList()
        val movedOut = newControl.map { it.from to it.id }.toMutableList()

        for (side in 0..1) {
            val before = prev.mon.getOrElse(side) { emptyList() }
            val after = next.mon.getOrElse(side) { emptyList() }
            for (zone in before.indices) {
                val was = before[zone]
                val now = after.getOrNull(zone)
                when {
                    was == null && now != null && movedIn.remove(side to now.id) -> Unit
                    was != null && now == null && movedOut.remove(side to was.id) -> Unit
                    was == null && now != null -> {
                        events += PocEvent.MonsterSummoned(side, now.id, special = now.special)
                        // S15.2/T75: a FACE-DOWN arrival is the Normal Set; the
                        // set flash needs the zone, which the summon event
                        // does not carry.
                        if (now.down) events += PocEvent.MonsterSet(side, now.id, zone)
                        // S15.5/T78: the special summon effect needs the zone
                        // and the battle position (a/d layer set).
                        if (now.special && !now.down) {
                            events += PocEvent.SpecialSummoned(
                                side, now.id, zone, defense = now.pos == "def",
                            )
                        }
                    }
                    was != null && now == null && !next.over ->
                        events += PocEvent.MonsterDestroyed(side, was.id)
                }
            }
        }

        // S15.2/T75: a face-down spell/trap arriving in a zone is a Set.
        for (side in 0..1) {
            val before = prev.st.getOrElse(side) { emptyList() }
            val after = next.st.getOrElse(side) { emptyList() }
            for (zone in before.indices) {
                val was = before[zone]
                val now = after.getOrNull(zone)
                if (was == null && now != null && now.down) {
                    events += PocEvent.SpellTrapSet(side, now.id, zone)
                }
            }
        }

        if (!prev.window.open && next.window.open) {
            events += PocEvent.WindowOpen(next.window.owner, next.window.kind)
        }

        for (side in 0..1) {
            val activation = spellActivation(prev, next, side)
            if (activation != null) events += activation
        }

        newControl.forEach { events += PocEvent.ControlChanged(it.from, it.to, it.id) }

        // T74: every native activation not present in the previous snapshot,
        // in resolution order (a whole AI turn may arrive in one snapshot).
        val seen = prev.activations.maxOfOrNull { it.seq } ?: 0
        next.activations.filter { it.seq > seen }.forEach {
            events += PocEvent.CardActivated(it.side, it.id, it.kind, it.zone)
        }

        val zonesChanged = zonesChanged(prev, next)
        for (side in 0..1) {
            val before = prev.lp.getOrElse(side) { 0 }
            val now = next.lp.getOrElse(side) { 0 }
            if (now < before) {
                events += PocEvent.Damage(side, before - now, direct = !zonesChanged)
            }
        }

        if (!prev.over && next.over) {
            events += PocEvent.DuelWon(next.winner)
        }

        return events.distinct()
    }

    /** Any monster or set-card slot gaining/losing a card on either side. */
    private fun zonesChanged(prev: DuelState, next: DuelState): Boolean {
        for (side in 0..1) {
            val pm = prev.mon.getOrElse(side) { emptyList() }
            val nm = next.mon.getOrElse(side) { emptyList() }
            for (zone in pm.indices) {
                if (pm[zone]?.id != nm.getOrNull(zone)?.id) return true
            }
            val ps = prev.st.getOrElse(side) { emptyList() }
            val ns = next.st.getOrElse(side) { emptyList() }
            for (zone in ps.indices) {
                if (ps[zone]?.id != ns.getOrNull(zone)?.id) return true
            }
        }
        return false
    }

    /** Hand shrank by exactly one with no summon/set/window; null otherwise. */
    private fun spellActivation(prev: DuelState, next: DuelState, side: Int): PocEvent? {
        val before = prev.hand.getOrElse(side) { emptyList() }
        val after = next.hand.getOrElse(side) { emptyList() }
        if (before.size - after.size != 1) return null
        if (next.window.open) return null

        val pm = prev.mon.getOrElse(side) { emptyList() }
        val nm = next.mon.getOrElse(side) { emptyList() }
        if (pm.indices.any { pm[it] == null && nm.getOrNull(it) != null }) return null

        val ps = prev.st.getOrElse(side) { emptyList() }
        val ns = next.st.getOrElse(side) { emptyList() }
        if (ps.indices.any { ps[it] == null && ns.getOrNull(it) != null }) return null

        // Multiset difference: the card present before but not after.
        val counts = after.groupingBy { it }.eachCount().toMutableMap()
        var removed = UNKNOWN_CARD
        for (id in before) {
            val left = counts[id] ?: 0
            if (left > 0) {
                counts[id] = left - 1
            } else {
                removed = id
                break
            }
        }
        return PocEvent.SpellActivated(side, removed)
    }

    private const val BATTLE = "battle"
    private const val UNKNOWN_CARD = -1
}

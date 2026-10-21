package com.reaprojects.poc.audio

/**
 * Duel events derived from consecutive [com.reaprojects.poc.engine.DuelState]
 * snapshots by [StateDiffDetector] (S7/T7).
 *
 * The C++ engine is NOT modified: events are inferred by diffing the
 * immutable state snapshots the controller already publishes. Every event
 * carries the side it concerns (0 = the human player, 1 = the opponent)
 * and, where applicable, the card id.
 */
sealed class PocEvent {

    /** The turn passed to [side]. */
    data class TurnChanged(val side: Int) : PocEvent()

    /** A `mon` slot went null -> non-null on [side]. */
    data class MonsterSummoned(val side: Int, val cardId: Int) : PocEvent()

    /** A `mon` slot went non-null -> null on [side] while the duel is not over. */
    data class MonsterDestroyed(val side: Int, val cardId: Int) : PocEvent()

    /**
     * [side]'s lp strictly decreased by [amount]. `direct` is the
     * direct-attack merge: an lp drop with NO zone change anywhere can only
     * come from a direct attack (documented T7 heuristic).
     */
    data class Damage(val side: Int, val amount: Int, val direct: Boolean) : PocEvent()

    /** The phase became [to] (only main -> battle is emitted). */
    data class PhaseChanged(val to: String) : PocEvent()

    /** A trigger window opened ([owner]'s, of [kind]) — the trap prompt cue. */
    data class WindowOpen(val owner: Int, val kind: String) : PocEvent()

    /** The duel ended; [winner] is 0 (player won) or 1 (opponent won). */
    data class DuelWon(val winner: Int) : PocEvent()

    /** One card left [side]'s hand with no summon/set/window: a spell activation. */
    data class SpellActivated(val side: Int, val cardId: Int) : PocEvent()
}

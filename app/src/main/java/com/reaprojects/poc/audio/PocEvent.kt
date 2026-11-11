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

    /**
     * A `mon` slot went null -> non-null on [side].
     *
     * [special] distinguishes a special summon (ritual, fusion, revival, and
     * the specific card interactions the original animates) from an ordinary
     * one. T52: the original shows the summon effect ONLY for special summons
     * — a normal summon has no shine at all — so this flag gates the effect.
     *
     * T52: the engine now marks effect summons on the card instance
     * (`special_summoned` -> `"special"` in the state JSON), so the detector
     * forwards the real value. It stays false for normal/tribute/set
     * summons, which is why the shine no longer fires on every summon.
     */
    data class MonsterSummoned(
        val side: Int,
        val cardId: Int,
        val special: Boolean = false,
    ) : PocEvent()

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

    /**
 * S15.5/T78: a SPECIAL summon (fusion, Monster Reborn...) landed on [zone],
 * so the sp_summon effect knows where to play. [defense] selects the
 * sp_sum_d* layers over the sp_sum_a* ones.
 */
data class SpecialSummoned(
    val side: Int,
    val cardId: Int,
    val zone: Int,
    val defense: Boolean,
) : PocEvent()

/** A monster entered a zone FACE DOWN: the Normal Set, [zone] known. */
data class MonsterSet(val side: Int, val cardId: Int, val zone: Int) : PocEvent()

/** A spell/trap entered a zone FACE DOWN: the Set, [zone] known. */
data class SpellTrapSet(val side: Int, val cardId: Int, val zone: Int) : PocEvent()

/** One card left [side]'s hand with no summon/set/window: a spell activation. */
    data class SpellActivated(val side: Int, val cardId: Int) : PocEvent()

    /**
     * T74: a card activation reported by the native log (hand spell, set
     * trap, flip effect or GY self-trigger) for either seat.
     */
    data class CardActivated(val side: Int, val cardId: Int, val kind: String, val zone: Int) : PocEvent()

    /**
     * T123: a monster changed side ([from] and [to] are seats in the viewer's
     * frame). Replaces the summon + destroy the raw state diff would show.
     */
    data class ControlChanged(val from: Int, val to: Int, val cardId: Int) : PocEvent()
}

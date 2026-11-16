package com.reaprojects.poc.engine

/**
 * JVM-testable seam over the native duel engine (JNI surface
 * `Java_com_reaprojects_poc_engine_NativeEngine_*` in poc_jni.cpp).
 *
 * Every engine-facing piece of the app talks to this abstraction; JVM unit
 * tests substitute a scripted fake and never load the native library.
 *
 * Handle convention: functions returning `Long` hand out opaque handles
 * (0 = failure); the holder destroys them with the matching destroy* call.
 */
abstract class EngineBridge {

    abstract fun engineVersion(): String

    /**
     * Installs the id -> CardProps map used by [createDuel]. `props[i]` is
     * the raw u32 property word for `ids[i]` (documented bit layout:
     * attribute@29..31 | level@25..28 | type@20..24 | sub-type@18..19 |
     * ATK/10@9..17 | DEF/10@0..8); the app pre-encodes it from catalog.json
     * with PackRepository.encodePropWord.
     */
    abstract fun setCatalog(ids: IntArray, props: IntArray)

    /** Parses + starts a duel from two RAW .ydc images; 0 on failure. */
    abstract fun createDuel(
        playerDeckYdc: ByteArray,
        aiDeckYdc: ByteArray,
        aiLevel: Int,
        seed: Long,
        startingPlayer: Int = 0,
    ): Long

    /**
     * Starts a duel from a player deck given as a card-id list (the saved
     * deck path): the native side packs the ids into the synthetic .ydc
     * encoding its parser accepts and reuses the createDuel path. The AI
     * keeps its RAW .ydc bundle deck; 0 on failure.
     *
     * S19.7: [playerFusionIds] is the separate Fusion Deck (block 1). It
     * never counts toward the 40..60 main-deck rule; an empty array means
     * no Fusion Deck.
     */
    abstract fun createDuelFromIds(
        playerIds: IntArray,
        playerFusionIds: IntArray,
        aiDeckYdc: ByteArray,
        aiLevel: Int,
        seed: Long,
        startingPlayer: Int = 0,
        /**
         * S21.3: `false` keeps the deck in EXACT id order, so the opening
         * hand is the first five ids. It exists for deterministic device
         * verification (the `no_shuffle` extra) and is always `true` for a
         * real duel.
         */
        shuffle: Boolean = true,
    ): Long

    /** Full UI snapshot as JSON (schema documented on stateJson in poc_jni.cpp). */
    abstract fun stateJson(handle: Long): String

    /**
     * LAN peer snapshot (S18/T55): the same schema rendered from `seat`'s
     * point of view (row 0 = that seat, `current`/`winner`/`window.owner`
     * remapped) with `can_act` computed for it and the RIVAL's hidden
     * identities masked. Returns "{}" for an unknown handle or an
     * out-of-range seat. Used ONLY to feed a network peer - the local
     * single-player UI keeps [stateJson].
     */
    abstract fun stateJsonForSeat(handle: Long, seat: Int): String

    /** Parsed [stateJson]; overridable so tests hand-build DuelState objects. */
    open fun state(handle: Long): DuelState = DuelState.parse(stateJson(handle))

    /**
     * Starts a LAN duel (S18/T55) where BOTH seats are human: each deck is
     * a card-id list already validated by the lobby. The native handle is
     * built WITHOUT AI automations, so aiRunTurn/aiRespondWindow/aiStep
     * answer 0. Returns 0 on failure.
     */
    abstract fun createPvpDuel(
        seat0Ids: IntArray,
        seat1Ids: IntArray,
        seed: Long,
        startingPlayer: Int = 0,
    ): Long

    /**
     * Performs one player action. `kind` ∈ {summon, set_monster, set_st,
     * activate_spell, enter_battle, attack, change_pos, activate_trap,
     * resolve_window, end_turn, enter_main2}; `a`/`b` are kind-specific
     * (hand or zone index; for summon/set_monster `b` is a bitfield of
     * tribute zones; enter_main2 takes none - T4b-3 Battle -> Main
     * Phase 2, and change_pos now performs FLIP SUMMONS on face-down
     * monsters through the same kind).
     * Returns the ActionError ordinal (0 = None).
     */
    abstract fun action(handle: Long, kind: String, a: Int, b: Int): Int

    /**
     * S21.2/S21.5: every fusion the current player can perform RIGHT NOW,
     * packed as fixed 8-int records
     * `[result, materialCount, src0, i0, src1, i1, src2, i2]` (src 0 = hand,
     * 1 = monster zone; unused slots repeat 0). Empty when nothing is legal:
     * wrong phase, no Polymerization in hand, no matching hand/field
     * material, no zone for the result, or an empty Fusion Deck.
     *
     * The ENGINE owns the recipe table (55 recipes measured out of the
     * shipped executable), so the app never carries a copy of it: this query
     * is the only source of fusion options in the UI.
     */
    abstract fun fusionOptions(handle: Long): IntArray

    /**
     * S21.2/S21.5: performs the Polymerization special summon of [resultId]
     * with the materials [materialRefs], a flat `[src, index, ...]` array
     * (src 0 = hand slot, 1 = monster zone). The native side re-validates
     * everything (spell, recipe multiset, result in the Fusion Deck, a zone
     * after the field materials leave) and returns the ActionError ordinal
     * (0 = None); a rejected call consumes nothing.
     */
    abstract fun fusionSummon(handle: Long, resultId: Int, materialRefs: IntArray): Int

    /** S22.1: serialised action log for replay capture. */
    abstract fun replayLog(handle: Long): String

    /** Drives the seat-1 AI through one (re-entrant) turn; returns the AI error count delta. */
    abstract fun aiRunTurn(handle: Long): Int

    /**
     * Pacing: plays the same rival turn as [aiRunTurn] but returns one parsed [stateJson] snapshot per
     * engine action the AI applied (the last is the state the turn ended in), so the host can replay the
     * turn with the original's pauses. null when the engine cannot (fakes, PvP handles): use [aiRunTurn].
     */
    open fun aiRunTurnBeats(handle: Long): List<DuelState>? = null

    /** Lets the seat-1 AI answer an open trigger window it owns; returns the AI error count delta. */
    abstract fun aiRespondWindow(handle: Long): Int

    /**
     * ONE atomic demo step (T9a/S9): if a trigger window is open the
     * owning seat's AI answers it, otherwise the CURRENT seat's AI runs
     * one (re-entrant) turn — both seats carry a persistent AI in the
     * native duel handle, so this drives a complete AI-vs-AI duel.
     * Contract: `1` = one step performed, `0` = duel already over
     * (nothing done) or invalid handle, `<0` = negated AI error-count
     * delta (`-e` = e errors this step).
     */
    abstract fun aiStep(handle: Long): Int

    /**
     * Batched [aiStep]: performs up to `maxSteps` atomic steps, stopping
     * early at duel end. Returns the count of successful steps
     * performed; a negative return means an AI error occurred and is the
     * negated error-count delta of the failing step (the steps done
     * before the error are not reported — use [aiStep] when the exact
     * failing step matters).
     */
    abstract fun aiSteps(handle: Long, maxSteps: Int): Int

    abstract fun destroyDuel(handle: Long)

    /** Builds a CardPool from the bundle's pools.bin (u16 count + u16 id + u8 games mask). */
    abstract fun poolsFromBytes(poolsBin: ByteArray): Long

    /**
     * Draws `count` distinct reward ids from `gameOrdinal`'s active pool
     * (0=Yugi,1=Kaiba,2=Joey). `fullDeck` is the original Joey "Full
     * Deck" option: when true the draw widens to the union of ALL games'
     * ids in the pool data (core draw_rewards semantics, the S10 recorded
     * assumption — validated against the original before S9).
     */
    abstract fun drawRewards(
        pools: Long,
        gameOrdinal: Int,
        count: Int,
        seed: Long,
        fullDeck: Boolean,
    ): IntArray

    abstract fun destroyPools(handle: Long)

    abstract fun collectionCreate(): Long

    abstract fun collectionFromBytes(bytes: ByteArray): Long

    abstract fun collectionAdd(handle: Long, id: Int)

    abstract fun collectionToBytes(handle: Long): ByteArray

    abstract fun collectionDestroy(handle: Long)

    /**
     * Parses a raw .ydc; returns the packed form (u16 main-count + main ids
     * + u16 fusion-count + fusion ids, all LE) or an empty array on parse
     * failure. Used to filter loadable opponent decks.
     */
    abstract fun parseYdc(bytes: ByteArray): ByteArray
}

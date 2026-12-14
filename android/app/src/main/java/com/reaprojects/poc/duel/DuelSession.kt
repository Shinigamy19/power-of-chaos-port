package com.reaprojects.poc.duel

import com.reaprojects.poc.engine.DuelState

/**
 * What the duel screen needs from a duel, independently of who drives it:
 * the local AI duel ([DuelController]) or a two-phone LAN duel (S18/T55,
 * [com.reaprojects.poc.net.PvpHostSession] and
 * [com.reaprojects.poc.net.LanGuestSession]).
 *
 * The intent vocabulary is exactly the single-player one (kind + two ints,
 * see the action() table in poc_jni.cpp) so the 800x600 duel screen, its
 * contextual popups, its animations and its audio all run unchanged in
 * LAN mode: the screen only ever sees [Listener.onState] snapshots taken
 * from ITS OWN seat, which is why [com.reaprojects.poc.engine.EngineBridge
 * .stateJsonForSeat] exists.
 *
 * Implementations are not thread-safe by contract; they post every
 * callback through their own deliver lambda and serialize engine work on
 * one executor.
 */
interface DuelSession {

    interface Listener {
        /** A snapshot seen from this device's seat (row 0 = me). */
        fun onState(state: DuelState)

        /** The engine (or the peer) rejected an intent. */
        fun onIllegal(kind: String, error: Int)

        /** Single-player reward (S10). LAN duels grant none (user decision). */
        fun onReward(cards: IntArray) {}

        /** Unrecoverable failure: no duel, peer lost, protocol error. */
        fun onFatal(message: String)

        /** Demo harness events (T9a/S9); LAN sessions never emit them. */
        fun onDemoEvent(event: DemoEvent) {}

        /** LAN only: connection status for the duel overlay/hint line. */
        fun onPeerStatus(text: String) {}
    }

    fun start()

    fun shutdown()

    fun summonHand(handIndex: Int, tributeZones: IntArray)

    fun setMonster(handIndex: Int, tributeZones: IntArray)

    fun setSpellTrap(handIndex: Int)

    fun activateSpell(handIndex: Int, choice: Int = 0, option: Int = 0)

    fun enterBattle()

    fun enterMain2()

    /** `targetZone == -1` is a direct attack. */
    fun attack(myZone: Int, targetZone: Int)

    fun changePos(zone: Int)

    /** [choice]: the target pick of Reinforcements, Castle Walls and Two-Pronged Attack. */
    fun activateTrap(zone: Int, choice: Int = 0)

    fun resolveWindow()

    /** T120: activate the queued destroyed-card effect (Sangan, Witch). */
    fun activateSelf(choice: Int = 0)

    /** Flip a set continuous trap face-up in your own Main Phase. */
    fun activateSet(zone: Int, choice: Int = 0)

    /** Activate the field effect of the own monster in [zone]; [choice] = 1 + mask of the monsters offered. */
    fun activateMonster(zone: Int, choice: Int = 0)

    /** Answer a "flip" window: `1 + side * 5 + zone` (side 0 = own field), 0 = default. */
    fun chooseFlipTarget(choice: Int)

    fun endTurn()

    /** Gives the duel up: the rival wins. Default no-op for sessions that cannot forfeit. */
    fun surrender() {}

    /**
     * S21.2/S21.5: performs the Polymerization special summon of [resultId]
     * with the materials in [materialRefs], a flat `[src, index, ...]` array
     * (src 0 = hand slot, 1 = monster zone), as returned by the engine's
     * fusion query through `DuelState.fusionOptions`.
     *
     * Default = no-op so a session without fusion support (a LAN duel has no
     * Fusion Deck) simply does nothing instead of throwing; the engine
     * re-validates and reports through [Listener.onIllegal] anyway.
     */
    fun fusionSummon(resultId: Int, materialRefs: IntArray) = Unit
}

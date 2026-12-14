package com.reaprojects.poc.duel

import com.reaprojects.poc.data.GameText.tr
import com.reaprojects.poc.engine.ActionErrors
import com.reaprojects.poc.engine.DuelState
import com.reaprojects.poc.engine.EngineBridge
import com.reaprojects.poc.engine.FusionOptions
import java.util.concurrent.Executor
import java.util.concurrent.ExecutorService

/**
 * Orchestrates one duel against the AI on a single background executor.
 * Every engine call (player actions, AI turns, state reads) happens on that
 * executor; results are delivered to the listener through [deliver] (the UI
 * hands it a main-thread Handler::post; tests run everything inline).
 *
 * Rules encoded here:
 * - After every accepted player action the AI seat is pumped until control
 *   returns to the player (re-entrant around trigger windows: an AI-owned
 *   window is answered with aiRespondWindow, a player-owned window with
 *   candidate zones stops the pump and waits for the UI).
 * - A player-owned window with no candidates is auto-closed (nothing could
 *   ever activate), avoiding a deadlocked prompt.
 * - Engine rejections reach [Listener.onIllegal]; they never throw.
 * - On a player win exactly ONE reward of [DUEL_REWARD_CARDS] card is drawn
 *   from the active game pool (or the "Full Deck" union when [fullDeck]
 *   is set — the original Joey option, S10), added to the shared
 *   collection and persisted through [onPersistCollection].
 * - The player deck comes from the saved deck ids when one passed
 *   validation ([playerDeckIds]); otherwise the RAW .ydc fallback in
 *   [playerDeckYdc] (a random bundle deck) is used.
 * - Demo mode (T9a/S9, [demo]): after the duel is created (same deck
 *   plan path as the interactive flow) [DemoRunner] drives BOTH seats
 *   through [EngineBridge.aiStep] on this executor instead of the touch
 *   pump; [Listener.onDemoEvent] receives Started/Progress/Finished/
 *   Failed. A Finished duel still goes through the normal reward flow
 *   (grant + persist + onReward) exactly like an interactive win.
 */
class DuelController(
    private val engine: EngineBridge,
    playerDeckYdc: ByteArray,
    playerDeckIds: IntArray? = null,
    /** S19.7: the Fusion Deck that travels with [playerDeckIds]. */
    private val playerFusionIds: IntArray = IntArray(0),
    aiDeckYdc: ByteArray,
    private val aiLevel: Int,
    private val seed: Long,
    private val poolsHandle: Long,
    private val gameOrdinal: Int,
    fullDeck: Boolean = false,
    // T11b/S11.6: who opens the duel - the RPS winner. 0 (default, the
    // previous behavior) = the player starts, 1 = the AI starts.
    private val startingPlayer: Int = 0,
    /**
     * S21.3: `false` keeps the saved deck in id order (deterministic opening
     * hand). Verification-only; the `no_shuffle` extra is its only caller.
     */
    private val shuffleDeck: Boolean = true,
    private val collectionHandle: Long,
    private val onPersistCollection: (ByteArray) -> Unit,
    private val executor: Executor,
    private val deliver: (Runnable) -> Unit,
    private val listener: Listener,
    private val demo: Boolean = false,
    private val demoGame: String = "",
    private val demoStepCap: Int = DemoRunner.DEFAULT_STEP_CAP,
    /** Called once when a live duel ends: true when the player won (draws and losses are false). */
    private val onResult: (Boolean) -> Unit = {},
    /** Cards the finished duel pays; a match overrides it (only the match winner is paid). */
    private val rewardCount: (DuelState) -> Int = { if (it.winner == PLAYER) DUEL_REWARD_CARDS else 0 },
    /** Real-time pause between the rival's published turn steps; tests inject a recorder. */
    private val pause: (Long) -> Unit = RivalPacing::sleep,
    /** S1: hold the rival pump until the opening deal animation has finished. */
    private val waitBeforeRival: () -> Unit = {},
) : DuelSession {

    /**
     * Local single-player listener: the [DuelSession.Listener] contract
     * plus the demo events. Activities/tests keep implementing THIS type.
     */
    interface Listener : DuelSession.Listener

    private val playerDeckYdc = playerDeckYdc
    private val playerDeckIds = playerDeckIds
    private val aiDeckYdc = aiDeckYdc
    private val fullDeck = fullDeck

    @Volatile
    private var handle = 0L
    private var rewardGranted = false
    private var resultReported = false

    override fun start() = executor.execute {
        handle = if (playerDeckIds != null) {
            engine.createDuelFromIds(
                playerDeckIds, playerFusionIds, aiDeckYdc, aiLevel, seed, startingPlayer,
                shuffleDeck,
            )
        } else {
            engine.createDuel(playerDeckYdc, aiDeckYdc, aiLevel, seed, startingPlayer)
        }
        if (handle == 0L) {
            deliver { listener.onFatal(tr("No se pudo iniciar el duelo: los mazos no parsean.")) }
            return@execute
        }
        if (demo) {
            runDemo()
        } else {
            pump()
        }
    }

    // ------------------------------------------------------------ intents

    override fun summonHand(handIndex: Int, tributeZones: IntArray) =
        submit(KIND_SUMMON, handIndex, bitfield(tributeZones))

    override fun setMonster(handIndex: Int, tributeZones: IntArray) =
        submit(KIND_SET_MONSTER, handIndex, bitfield(tributeZones))

    override fun setSpellTrap(handIndex: Int) = submit(KIND_SET_ST, handIndex, 0)

    override fun activateSpell(handIndex: Int, choice: Int, option: Int) =
        submit(KIND_ACTIVATE_SPELL, handIndex, packActivateOption(choice, option))

    override fun enterBattle() = submit(KIND_ENTER_BATTLE, 0, 0)

    /**
     * Battle -> Main Phase 2 (T4b-3, era rule: legal from Battle even
     * with zero attacks). Rejections (WrongPhase outside Battle,
     * WindowOpen, DuelOver) reach the listener exactly like every other
     * intent, through [submit].
     */
    override fun enterMain2() = submit(KIND_ENTER_MAIN2, 0, 0)

    /** `targetZone == -1` is a direct attack. */
    override fun attack(myZone: Int, targetZone: Int) = submit(KIND_ATTACK, myZone, targetZone)

    override fun changePos(zone: Int) = submit(KIND_CHANGE_POS, zone, 0)

    override fun activateTrap(zone: Int, choice: Int) = submit(KIND_ACTIVATE_TRAP, zone, choice)

    override fun resolveWindow() = submit(KIND_RESOLVE_WINDOW, 0, 0)

    override fun activateSelf(choice: Int) = submit(KIND_ACTIVATE_SELF, 0, choice)

    /**
     * S23 (L188): answer the response window with the counter at hand slot
     * [counterIndex]. [discardIndex] is Magic Jammer's chosen discard (the
     * hand card that pays the cost; -1 = random, the engine-side AI pick);
     * Seven Tools ignores it and pays 1000 LP.
     *
     * Deliberately NOT on [DuelSession]: the LAN sessions carry no response
     * intent (their surfaces are out of S23 scope), so the duel screen casts
     * to this class and a LAN responder can still decline through Omitir.
     */
    fun activateResponse(counterIndex: Int, discardIndex: Int) =
        submit(KIND_ACTIVATE_RESPONSE, counterIndex, discardIndex)

    override fun activateSet(zone: Int, choice: Int) = submit(KIND_ACTIVATE_SET, zone, choice)

    override fun activateMonster(zone: Int, choice: Int) = submit(KIND_ACTIVATE_MONSTER, zone, choice)

    override fun chooseFlipTarget(choice: Int) = submit(KIND_FLIP_TARGET, choice, 0)

    override fun endTurn() = submit(KIND_END_TURN, 0, 0)

    override fun surrender() = submit(KIND_SURRENDER, 0, 0)

    /** S22.1: serialised action log for replay capture. */
    fun replayLog(): String = if (handle != 0L) engine.replayLog(handle) else ""

    /**
     * S21.2: the Polymerization special summon. It cannot ride [submit]
     * because the intent carries a variable-length material list, so it
     * calls the dedicated bridge entry and pumps exactly like every other
     * accepted action (a fusion opens the opponent's OnSummon window).
     */
    override fun fusionSummon(resultId: Int, materialRefs: IntArray) = executor.execute {
        if (handle == 0L) return@execute
        val result = engine.fusionSummon(handle, resultId, materialRefs)
        if (result != ActionErrors.NONE) {
            deliver { listener.onIllegal(KIND_FUSION, result) }
            return@execute
        }
        pump()
    }

    override fun shutdown() {
        executor.execute {
            if (handle != 0L) {
                engine.destroyDuel(handle)
                handle = 0L
            }
        }
        if (executor is ExecutorService) executor.shutdown()
    }

    // ---------------------------------------------------------- internals

    private fun submit(kind: String, a: Int, b: Int) = executor.execute {
        if (handle == 0L) return@execute
        val result = engine.action(handle, kind, a, b)
        if (result != ActionErrors.NONE) {
            deliver { listener.onIllegal(kind, result) }
            return@execute
        }
        pump()
    }

    /** True while the rival's current turn has already played its Draw/Standby/Main 1 opening. */
    private var rivalTurnOpened = false

    /** Drives the duel forward until it ends or waits for the player. */
    private fun pump() {
        repeat(MAX_PUMP_STEPS) {
            val state = engine.state(handle)
            when {
                state.over -> {
                    publish(state)
                    reportResult(state)
                    grantRewardIfNeeded(state)
                    return
                }
                state.window.open && state.window.owner == OPPONENT -> {
                    engine.aiRespondWindow(handle)
                }
                state.window.open && state.window.zones.isEmpty() &&
                    state.window.kind != KIND_SELF_WINDOW &&
                    state.window.kind != KIND_FLIP_WINDOW -> {
                    // Nothing could activate: auto-close instead of deadlocking.
                    // T120: a "self" window has no zones but IS answerable (the
                    // player activates or skips the destroyed-card effect).
                    engine.action(handle, KIND_RESOLVE_WINDOW, 0, 0)
                }
                state.window.open -> {
                    publish(state)  // player-owned window: wait for the UI answer
                    return
                }
                state.current == OPPONENT -> {
                    // The original waits for the whole opening deal before it
                    // starts the rival's first turn (draw after all cards land).
                    waitBeforeRival()
                    val beats = engine.aiRunTurnBeats(handle)
                    if (beats == null) {
                        publish(state)  // lets the UI show the opponent-turn overlay
                        engine.aiRunTurn(handle)
                    } else {
                        // The engine already played the turn; replay it action by action with the
                        // original's pauses (the final state is published by the next iteration).
                        val opening = !rivalTurnOpened
                        rivalTurnOpened = true
                        for (step in RivalPacing.plan(state, beats, opening)) {
                            publish(step.state)
                            pause(step.holdMs)
                        }
                    }
                }
                else -> {
                    rivalTurnOpened = false
                    publish(state)
                    return
                }
            }
        }
        deliver { listener.onFatal(tr("Bucle de duelo detenido por límite de seguridad.")) }
    }

    /**
     * Demo auto-play (T9a/S9): [DemoRunner] drives both AI seats through
     * [EngineBridge.aiStep] on this executor instead of the touch pump.
     * Progress states keep the field/audio rendering live; a Finished
     * duel goes through the SAME final publish + reward path as [pump]
     * (a cap stop or Failed emits no reward — the Activity overlays it).
     */
    private fun runDemo() {
        publish(engine.state(handle))
        val last = DemoRunner.run(
            game = demoGame,
            level = aiLevel,
            step = { engine.aiStep(handle) },
            readState = { engine.state(handle) },
            onEvent = { event ->
                deliver { listener.onDemoEvent(event) }
                if (event is DemoEvent.Progress) publish(engine.state(handle))
            },
            stepCap = demoStepCap,
        )
        if (last is DemoEvent.Finished) {
            val finalState = engine.state(handle)
            publish(finalState)
            grantRewardIfNeeded(finalState)
        }
    }

    private fun reportResult(state: DuelState) {
        if (resultReported || demo) return
        resultReported = true
        onResult(state.winner == PLAYER)
    }

    private fun grantRewardIfNeeded(state: DuelState) {
        if (rewardGranted) return
        rewardGranted = true
        val count = rewardCount(state)
        if (count == 0) return
        val cards = engine.drawRewards(
            poolsHandle, gameOrdinal, count, System.nanoTime(), fullDeck,
        )
        for (id in cards) engine.collectionAdd(collectionHandle, id)
        onPersistCollection(engine.collectionToBytes(collectionHandle))
        deliver { listener.onReward(cards) }
    }

    private fun publish(state: DuelState) = deliver { listener.onState(withFusionOptions(state)) }

    /**
     * S21.2: attaches the engine's legal fusions to the snapshot. The
     * recipe table lives in the engine, so the UI must never derive the
     * options itself; the engine answers `empty` outside Main1/Main2, with
     * a window open, without Polymerization, without a matching hand or
     * with no free zone.
     */
    private fun withFusionOptions(state: DuelState): DuelState {
        if (handle == 0L) return state
        return state.copy(fusionOptions = FusionOptions.decode(engine.fusionOptions(handle)))
    }

    private fun bitfield(zones: IntArray): Int {
        var bits = 0
        for (zone in zones) bits = bits or (1 shl zone)
        return bits
    }

    companion object {
        const val KIND_SUMMON = "summon"
        const val KIND_SET_MONSTER = "set_monster"
        const val KIND_SET_ST = "set_st"
        const val KIND_ACTIVATE_SPELL = "activate_spell"
        const val KIND_ENTER_BATTLE = "enter_battle"
        const val KIND_ENTER_MAIN2 = "enter_main2"  // T4b-3: Battle -> Main Phase 2
        const val KIND_ATTACK = "attack"
        const val KIND_CHANGE_POS = "change_pos"
        const val KIND_ACTIVATE_TRAP = "activate_trap"
        const val KIND_RESOLVE_WINDOW = "resolve_window"
        const val KIND_ACTIVATE_SELF = "activate_self"
        const val KIND_SELF_WINDOW = "self"
        /** S23: the response window kind and its answer intent (see activateResponse). */
        const val KIND_RESPONSE_WINDOW = "response"
        const val KIND_ACTIVATE_RESPONSE = "activate_response"
        const val KIND_ACTIVATE_SET = "activate_set"
        const val KIND_ACTIVATE_MONSTER = "activate_monster"
        const val KIND_FLIP_WINDOW = "flip"

        /** A question in the middle of an attack; `zones` holds the accepted answers. */
        const val KIND_BATTLE_WINDOW = "battle"
        const val KIND_FLIP_TARGET = "flip_target"
        const val KIND_END_TURN = "end_turn"
        const val KIND_SURRENDER = "surrender"
        // S21.2: not an `action()` kind - it labels the fusion rejection for
        // Listener.onIllegal (the summon uses EngineBridge.fusionSummon).
        const val KIND_FUSION = "fusion"

        const val PLAYER = 0
        const val OPPONENT = 1

        /** A won single duel awards 1 card (S10 rules verified in L12). */
        const val DUEL_REWARD_CARDS = 1

        /** Packs an activation option (1448/962) into the activate_spell `b` arg. */
        fun packActivateOption(choice: Int, option: Int): Int = choice or (option shl 16)

        private const val MAX_PUMP_STEPS = 10_000
    }
}

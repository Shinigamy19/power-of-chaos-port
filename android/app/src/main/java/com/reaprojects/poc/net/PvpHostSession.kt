package com.reaprojects.poc.net

import com.reaprojects.poc.duel.DuelController
import com.reaprojects.poc.duel.DuelSession
import com.reaprojects.poc.engine.ActionErrors
import com.reaprojects.poc.engine.DuelState
import com.reaprojects.poc.engine.EngineBridge
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * HOST side of a LAN duel (S18/T55): this device owns the native duel.
 *
 * Authority model: the host is the only writer of the duel. Its own taps
 * and the guest's `act` messages both go through the SAME funnel
 * ([applyIntent]) and the same legality gate ([mayAct]), so a buggy or
 * malicious guest can never act out of turn, answer the host's trigger
 * window, or replay an action: anything outside the guest's own turn or
 * its own open window is rejected with an `illegal` message and the duel
 * does not move.
 *
 * Rendering: the local UI receives seat-0 snapshots ([EngineBridge.state])
 * exactly like the single-player controller; the peer receives the seat-1
 * view ([EngineBridge.stateJsonForSeat]) with its own legality flags and
 * the host's hidden cards masked.
 *
 * No rewards: LAN duels do not grant collection cards (user decision,
 * L90) - neither side draws, adds or persists anything.
 */
class PvpHostSession(
    private val engine: EngineBridge,
    private val localDeckIds: IntArray,
    private val peerDeckIds: IntArray,
    private val seed: Long,
    private val startingPlayer: Int,
    private val channel: JsonLineChannel,
    private val deliver: (Runnable) -> Unit,
    private val listener: DuelSession.Listener,
) : DuelSession {

    private val executor: ExecutorService = Executors.newSingleThreadExecutor()
    private val stopped = AtomicBoolean(false)
    private val reader = Thread({ readLoop() }, "lan-host-reader").apply { isDaemon = true }

    private var handle = 0L
    private var lastState: DuelState? = null

    override fun start() = executor.execute {
        if (stopped.get()) return@execute
        handle = engine.createPvpDuel(localDeckIds, peerDeckIds, seed, startingPlayer)
        if (handle == 0L) {
            fatal("No se pudo iniciar el duelo en red: los mazos no son válidos.")
            return@execute
        }
        settleAndPublish()
        reader.start()
    }

    // ------------------------------------------------------------ intents

    override fun summonHand(handIndex: Int, tributeZones: IntArray) =
        localIntent(DuelController.KIND_SUMMON, handIndex, bitfield(tributeZones))

    override fun setMonster(handIndex: Int, tributeZones: IntArray) =
        localIntent(DuelController.KIND_SET_MONSTER, handIndex, bitfield(tributeZones))

    override fun setSpellTrap(handIndex: Int) =
        localIntent(DuelController.KIND_SET_ST, handIndex, 0)

    override fun activateSpell(handIndex: Int, choice: Int, option: Int) =
        localIntent(DuelController.KIND_ACTIVATE_SPELL, handIndex, DuelController.packActivateOption(choice, option))

    override fun enterBattle() = localIntent(DuelController.KIND_ENTER_BATTLE, 0, 0)

    override fun enterMain2() = localIntent(DuelController.KIND_ENTER_MAIN2, 0, 0)

    override fun attack(myZone: Int, targetZone: Int) =
        localIntent(DuelController.KIND_ATTACK, myZone, targetZone)

    override fun changePos(zone: Int) = localIntent(DuelController.KIND_CHANGE_POS, zone, 0)

    override fun activateTrap(zone: Int, choice: Int) =
        localIntent(DuelController.KIND_ACTIVATE_TRAP, zone, choice)

    override fun resolveWindow() = localIntent(DuelController.KIND_RESOLVE_WINDOW, 0, 0)

    override fun activateSelf(choice: Int) = localIntent(DuelController.KIND_ACTIVATE_SELF, 0, choice)

    override fun activateSet(zone: Int, choice: Int) = localIntent(DuelController.KIND_ACTIVATE_SET, zone, choice)

    override fun activateMonster(zone: Int, choice: Int) =
        localIntent(DuelController.KIND_ACTIVATE_MONSTER, zone, choice)

    override fun chooseFlipTarget(choice: Int) =
        localIntent(DuelController.KIND_FLIP_TARGET, choice, 0)

    override fun endTurn() = localIntent(DuelController.KIND_END_TURN, 0, 0)

    override fun shutdown() {
        if (!stopped.compareAndSet(false, true)) return
        sendSafely(LanMessage.Bye("el anfitrión cerró el duelo"))
        channel.close()
        executor.execute {
            if (handle != 0L) {
                engine.destroyDuel(handle)
                handle = 0L
            }
        }
        executor.shutdown()
    }

    // ---------------------------------------------------------- internals

    private fun localIntent(kind: String, a: Int, b: Int) = executor.execute {
        applyIntent(LOCAL_SEAT, kind, a, b)
    }

    /** Single funnel for BOTH seats; nothing touches the engine elsewhere. */
    private fun applyIntent(seat: Int, kind: String, a: Int, b: Int) {
        if (stopped.get() || handle == 0L) return
        val state = lastState
        if (state == null || !mayAct(state, seat)) {
            if (seat == PEER_SEAT) {
                sendSafely(LanMessage.Illegal(kind, ActionErrors.WRONG_PHASE))
            } else {
                deliver { listener.onIllegal(kind, ActionErrors.WRONG_PHASE) }
            }
            return
        }
        val error = engine.action(handle, kind, a, b)
        if (error != ActionErrors.NONE) {
            if (seat == PEER_SEAT) {
                sendSafely(LanMessage.Illegal(kind, error))
            } else {
                deliver { listener.onIllegal(kind, error) }
            }
            return
        }
        settleAndPublish()
    }

    /**
     * Publishes the state after draining windows that NOBODY could answer
     * (owner seat with zero candidate zones). The single-player controller
     * auto-closes those so the duel cannot deadlock; in PvP both sides can
     * own such a window, so the host drains them before every publish.
     */
    private fun settleAndPublish() {
        repeat(MAX_SETTLE_STEPS) {
            val state = engine.state(handle)
            if (state.window.open && state.window.zones.isEmpty() &&
                state.window.kind != DuelController.KIND_FLIP_WINDOW
            ) {
                engine.action(handle, DuelController.KIND_RESOLVE_WINDOW, 0, 0)
                return@repeat
            }
            publishState(state)
            return
        }
        publishState(engine.state(handle))
    }

    private fun publishState(state: DuelState) {
        lastState = state
        deliver { listener.onState(state) }
        val peerJson = engine.stateJsonForSeat(handle, PEER_SEAT)
        // Runtime invariant: the peer's view must parse with the SAME parser
        // the guest ships (DuelState.parse). A malformed seat view would brick
        // a real match without a single log line, so it is checked before the
        // bytes leave this device.
        val peerView = runCatching { DuelState.parse(peerJson) }.getOrElse {
            fatal("Este dispositivo no pudo construir la vista del rival.")
            return
        }
        if (peerView.lp.size != 2 || peerView.hand.size != 2 || peerView.mon.size != 2) {
            fatal("La vista del rival quedó incompleta.")
            return
        }
        sendSafely(LanMessage.State(peerJson))
    }

    private fun readLoop() {
        try {
            while (!stopped.get()) {
                val line = channel.readLine() ?: break
                when (val message = LanProtocol.decode(line)) {
                    is LanMessage.Act ->
                        executor.execute { applyIntent(PEER_SEAT, message.kind, message.a, message.b) }
                    is LanMessage.Bye -> {
                        fatal("El rival abandonó el duelo.")
                        return
                    }
                    else -> Unit  // the host ignores anything else from a guest
                }
            }
        } catch (e: LanProtocolException) {
            sendSafely(LanMessage.ErrorMsg("protocolo", e.message ?: "mensaje inválido"))
            fatal("El rival envió un mensaje inválido.")
            return
        } catch (e: Exception) {
            // Socket closed/EOF: the disconnect path below reports it once.
        }
        if (!stopped.get()) fatal("El rival se desconectó.")
    }

    private fun fatal(message: String) {
        if (!stopped.compareAndSet(false, true)) return
        deliver { listener.onFatal(message) }
        runCatching { channel.send(LanMessage.Bye("anfitrión: $message")) }
        channel.close()
        executor.execute {
            if (handle != 0L) {
                engine.destroyDuel(handle)
                handle = 0L
            }
        }
        executor.shutdown()
    }

    private fun sendSafely(message: LanMessage) {
        if (stopped.get()) return
        runCatching { channel.send(message) }
            .onFailure { fatal("Se perdió la conexión con el rival.") }
    }

    private fun mayAct(state: DuelState, seat: Int): Boolean {
        if (state.over) return false
        return if (state.window.open) state.window.owner == seat else state.current == seat
    }

    private fun bitfield(zones: IntArray): Int {
        var bits = 0
        for (zone in zones) bits = bits or (1 shl zone)
        return bits
    }

    companion object {
        const val LOCAL_SEAT = 0
        const val PEER_SEAT = 1
        private const val MAX_SETTLE_STEPS = 8
    }
}

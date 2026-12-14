package com.reaprojects.poc.net

import com.reaprojects.poc.duel.DuelController
import com.reaprojects.poc.duel.DuelSession
import com.reaprojects.poc.engine.DuelState
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * GUEST side of a LAN duel (S18/T55): no engine here at all.
 *
 * The host sends snapshots already rendered from this seat's point of view
 * (row 0 = the guest, `can_act` computed for it, the rival's hidden cards
 * masked), so the 800x600 duel screen runs the single-player code path
 * untouched: [listener] gets the same [DuelState] shape, the contextual
 * popups gate on the same flags, and the animations diff the same rows.
 *
 * Intents are forwarded verbatim. They are dropped locally when it is not
 * this seat's turn/window (avoids spamming the host with a stale tap) and
 * while a state is in flight (a double tap cannot become two actions).
 * The HOST is still the authority: a rejected intent comes back as
 * [LanMessage.Illegal] and surfaces as the usual toast.
 */
class LanGuestSession(
    private val channel: JsonLineChannel,
    private val deliver: (Runnable) -> Unit,
    private val listener: DuelSession.Listener,
) : DuelSession {

    private val writer: ExecutorService = Executors.newSingleThreadExecutor()
    private val stopped = AtomicBoolean(false)
    private val awaitingState = AtomicBoolean(false)
    private val reader = Thread({ readLoop() }, "lan-guest-reader").apply { isDaemon = true }

    @Volatile
    private var lastState: DuelState? = null

    override fun start() {
        reader.start()
    }

    // ------------------------------------------------------------ intents

    override fun summonHand(handIndex: Int, tributeZones: IntArray) =
        act(DuelController.KIND_SUMMON, handIndex, bitfield(tributeZones))

    override fun setMonster(handIndex: Int, tributeZones: IntArray) =
        act(DuelController.KIND_SET_MONSTER, handIndex, bitfield(tributeZones))

    override fun setSpellTrap(handIndex: Int) = act(DuelController.KIND_SET_ST, handIndex, 0)

    override fun activateSpell(handIndex: Int, choice: Int, option: Int) =
        act(DuelController.KIND_ACTIVATE_SPELL, handIndex, DuelController.packActivateOption(choice, option))

    override fun enterBattle() = act(DuelController.KIND_ENTER_BATTLE, 0, 0)

    override fun enterMain2() = act(DuelController.KIND_ENTER_MAIN2, 0, 0)

    override fun attack(myZone: Int, targetZone: Int) =
        act(DuelController.KIND_ATTACK, myZone, targetZone)

    override fun changePos(zone: Int) = act(DuelController.KIND_CHANGE_POS, zone, 0)

    override fun activateTrap(zone: Int, choice: Int) = act(DuelController.KIND_ACTIVATE_TRAP, zone, choice)

    override fun resolveWindow() = act(DuelController.KIND_RESOLVE_WINDOW, 0, 0)

    override fun activateSelf(choice: Int) = act(DuelController.KIND_ACTIVATE_SELF, 0, choice)

    override fun activateSet(zone: Int, choice: Int) = act(DuelController.KIND_ACTIVATE_SET, zone, choice)

    override fun activateMonster(zone: Int, choice: Int) =
        act(DuelController.KIND_ACTIVATE_MONSTER, zone, choice)

    override fun chooseFlipTarget(choice: Int) = act(DuelController.KIND_FLIP_TARGET, choice, 0)

    override fun endTurn() = act(DuelController.KIND_END_TURN, 0, 0)

    override fun shutdown() {
        if (!stopped.compareAndSet(false, true)) return
        runCatching { channel.send(LanMessage.Bye("el invitado cerró el duelo")) }
        channel.close()
        writer.shutdown()
    }

    // ---------------------------------------------------------- internals

    private fun act(kind: String, a: Int, b: Int) {
        if (stopped.get()) return
        val state = lastState ?: return
        if (!mayAct(state)) {
            // Stale tap after the turn flipped: the engine would reject it,
            // the host would report an illegal action; drop it silently.
            return
        }
        if (!awaitingState.compareAndSet(false, true)) return
        writer.execute {
            runCatching { channel.send(LanMessage.Act(kind, a, b)) }
                .onFailure { fatal("Se perdió la conexión con el anfitrión.") }
        }
    }

    private fun readLoop() {
        try {
            while (!stopped.get()) {
                val line = channel.readLine() ?: break
                when (val message = LanProtocol.decode(line)) {
                    is LanMessage.State -> {
                        awaitingState.set(false)
                        val state = DuelState.parse(message.json)
                        lastState = state
                        deliver { listener.onState(state) }
                    }
                    is LanMessage.Illegal -> {
                        awaitingState.set(false)
                        deliver { listener.onIllegal(message.kind, message.error) }
                    }
                    is LanMessage.ErrorMsg -> {
                        fatal(message.message)
                        return
                    }
                    is LanMessage.Bye -> {
                        fatal(message.reason)
                        return
                    }
                    else -> Unit  // welcome/hello are lobby concerns
                }
            }
        } catch (e: LanProtocolException) {
            fatal("El anfitrión envió un mensaje inválido.")
            return
        } catch (e: Exception) {
            // Socket closed/EOF: the disconnect path below reports it once.
        }
        if (!stopped.get()) fatal("Se perdió la conexión con el anfitrión.")
    }

    private fun fatal(message: String) {
        if (!stopped.compareAndSet(false, true)) return
        deliver { listener.onFatal(message) }
        channel.close()
        writer.shutdown()
    }

    private fun mayAct(state: DuelState): Boolean {
        if (state.over) return false
        return if (state.window.open) state.window.owner == 0 else state.current == 0
    }

    private fun bitfield(zones: IntArray): Int {
        var bits = 0
        for (zone in zones) bits = bits or (1 shl zone)
        return bits
    }
}

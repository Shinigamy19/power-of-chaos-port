package com.reaprojects.poc.fake

import com.reaprojects.poc.engine.ActionErrors
import com.reaprojects.poc.engine.CanAct
import com.reaprojects.poc.engine.DuelState
import com.reaprojects.poc.engine.EngineBridge
import com.reaprojects.poc.engine.MiniJson
import com.reaprojects.poc.engine.SetCard
import com.reaprojects.poc.engine.WindowInfo
import com.reaprojects.poc.engine.ZoneMonster

/**
 * Minimal in-memory PvP duel engine for the LAN tests (S18/T55).
 *
 * It reproduces the parts of the native contract the network sessions
 * depend on, and nothing else:
 * - [createPvpDuel] keeps both decks and deals five cards per seat;
 * - [action] applies to the CURRENT seat (like the native engine, which is
 *   why the host can funnel both seats through one call);
 * - [stateJson] is the seat-0 view with real ids, [stateJsonForSeat] is any
 *   seat's view with the rival's hidden ids masked and `can_act` computed
 *   for that seat - the two rules the real JNI serializer implements;
 * - ai* are intentionally unsupported: a PvP handle has no automation.
 */
class FakePvpEngine : EngineBridge() {

    var lastSeat0: IntArray? = null
        private set
    var lastSeat1: IntArray? = null
        private set
    var lastSeed = -1L
        private set
    var lastStartingPlayer = -1
        private set

    var lp = intArrayOf(8000, 8000)
    val hands = arrayOf(mutableListOf<Int>(), mutableListOf<Int>())
    val monsters = Array(2) { arrayOfNulls<Int>(5) }

    /** Face-down flags; a rival's face-down identity must be masked. */
    val faceDown = Array(2) { BooleanArray(5) }
    var current = 0
    var phase = "main1"
    var over = false
    var winner = -1
    var windowOpen = false
    var windowOwner = -1
    var windowZones: List<Int> = emptyList()
    var damageOnAttack = 1000

    /** One-shot ActionError the next action() returns (engine rejection). */
    var nextFailure = ActionErrors.NONE

    val actions = mutableListOf<Triple<String, Int, Int>>()
    var destroyedCount = 0
        private set

    private var nextHandle = 41L
    private var activeHandle = 0L
    var createdHandles = 0
        private set

    override fun engineVersion() = "fake-pvp"

    override fun setCatalog(ids: IntArray, props: IntArray) = Unit

    override fun createDuel(
        playerDeckYdc: ByteArray,
        aiDeckYdc: ByteArray,
        aiLevel: Int,
        seed: Long,
        startingPlayer: Int,
    ): Long = 0L

    override fun createDuelFromIds(
        playerIds: IntArray,
        playerFusionIds: IntArray,
        aiDeckYdc: ByteArray,
        aiLevel: Int,
        seed: Long,
        startingPlayer: Int,
        shuffle: Boolean,
    ): Long = 0L

    override fun createPvpDuel(
        seat0Ids: IntArray,
        seat1Ids: IntArray,
        seed: Long,
        startingPlayer: Int,
    ): Long {
        if (seat0Ids.isEmpty() || seat1Ids.isEmpty()) return 0L
        lastSeat0 = seat0Ids
        lastSeat1 = seat1Ids
        lastSeed = seed
        lastStartingPlayer = startingPlayer
        hands[0].clear()
        hands[0].addAll(seat0Ids.take(HAND_SIZE).toList())
        hands[1].clear()
        hands[1].addAll(seat1Ids.take(HAND_SIZE).toList())
        current = startingPlayer
        phase = "main1"
        createdHandles++
        activeHandle = nextHandle++
        return activeHandle
    }

    override fun stateJson(handle: Long): String = encode(viewFor(0))

    override fun stateJsonForSeat(handle: Long, seat: Int): String {
        if (seat != 0 && seat != 1) return "{}"
        return encode(viewFor(seat))
    }

    override fun action(handle: Long, kind: String, a: Int, b: Int): Int {
        if (handle != activeHandle) return ActionErrors.DUEL_OVER
        if (over) return ActionErrors.DUEL_OVER
        if (nextFailure != ActionErrors.NONE) {
            val failure = nextFailure
            nextFailure = ActionErrors.NONE
            return failure
        }
        actions += Triple(kind, a, b)
        return when (kind) {
            "end_turn" -> {
                current = 1 - current
                phase = "main1"
                ActionErrors.NONE
            }
            "enter_battle" -> {
                phase = "battle"
                ActionErrors.NONE
            }
            "summon" -> {
                if (a !in hands[current].indices) return ActionErrors.HAND_INDEX_OUT_OF_RANGE
                val slot = monsters[current].indexOfFirst { it == null }
                if (slot < 0) return ActionErrors.ZONE_FULL
                monsters[current][slot] = hands[current].removeAt(a)
                ActionErrors.NONE
            }
            "attack" -> {
                val target = 1 - current
                lp[target] -= damageOnAttack
                if (lp[target] <= 0) {
                    over = true
                    winner = current
                    destroyedCount++
                }
                ActionErrors.NONE
            }
            "resolve_window" -> {
                windowOpen = false
                windowOwner = -1
                windowZones = emptyList()
                ActionErrors.NONE
            }
            else -> ActionErrors.NONE
        }
    }

    /**
     * S21.2: a LAN duel has no Fusion Deck (createPvpDuel takes main ids
     * only), so the LAN seat never offers a fusion - the engine-side
     * contract is "nothing is legal" and a summon request is refused.
     */
    override fun fusionOptions(handle: Long): IntArray = IntArray(0)

    override fun fusionSummon(handle: Long, resultId: Int, materialRefs: IntArray): Int =
        ActionErrors.DUEL_OVER

    override fun replayLog(handle: Long): String = ""

    override fun aiRunTurn(handle: Long): Int =
        throw UnsupportedOperationException("PvP has no AI")

    override fun aiRespondWindow(handle: Long): Int =
        throw UnsupportedOperationException("PvP has no AI")

    override fun aiStep(handle: Long): Int =
        throw UnsupportedOperationException("PvP has no AI")

    override fun aiSteps(handle: Long, maxSteps: Int): Int =
        throw UnsupportedOperationException("PvP has no AI")

    override fun destroyDuel(handle: Long) = Unit

    override fun poolsFromBytes(poolsBin: ByteArray): Long = 0L

    override fun drawRewards(
        pools: Long,
        gameOrdinal: Int,
        count: Int,
        seed: Long,
        fullDeck: Boolean,
    ): IntArray = IntArray(0)

    override fun destroyPools(handle: Long) = Unit

    override fun collectionCreate(): Long = 0L

    override fun collectionFromBytes(bytes: ByteArray): Long = 0L

    override fun collectionAdd(handle: Long, id: Int) = Unit

    override fun collectionToBytes(handle: Long): ByteArray = ByteArray(0)

    override fun collectionDestroy(handle: Long) = Unit

    override fun parseYdc(bytes: ByteArray): ByteArray = ByteArray(0)

    // ------------------------------------------------------------ views

    /** Snapshot from [seat]'s point of view, rival hidden ids masked. */
    private fun viewFor(seat: Int): DuelState {
        val other = 1 - seat
        fun monsterRow(owner: Int): List<ZoneMonster?> = monsters[owner].indices.map { zone ->
            val id = monsters[owner][zone] ?: return@map null
            val down = faceDown[owner][zone]
            ZoneMonster(
                id = if (owner == other && down) 0 else id,
                pos = "atk",
                down = down,
                attacked = false,
                changed = false,
            )
        }

        fun handRow(owner: Int): List<Int> =
            hands[owner].map { if (owner == other) 0 else it }

        val canAct = if (!over && current == seat && !windowOpen) {
            CanAct(summon = true, setMonster = true, enterBattle = phase == "main1", endTurn = true)
        } else {
            CanAct.NONE
        }

        return DuelState(
            phase = phase,
            current = if (current == seat) 0 else 1,
            over = over,
            winner = when {
                winner < 0 -> -1
                winner == seat -> 0
                else -> 1
            },
            lp = listOf(lp[seat], lp[other]),
            deck = listOf(0, 0),
            hand = listOf(handRow(seat), handRow(other)),
            mon = listOf(monsterRow(seat), monsterRow(other)),
            st = listOf(List<SetCard?>(5) { null }, List<SetCard?>(5) { null }),
            gy = listOf(emptyList(), emptyList()),
            window = if (windowOpen) {
                WindowInfo(
                    open = true,
                    owner = if (windowOwner == seat) 0 else 1,
                    kind = "summon",
                    zones = windowZones,
                )
            } else {
                WindowInfo.CLOSED
            },
            canAct = canAct,
        )
    }

    companion object {
        const val HAND_SIZE = 5

        /** DuelState -> the native JSON schema (see poc_jni.cpp). */
        fun encode(state: DuelState): String = MiniJson.write(
            linkedMapOf(
                "phase" to state.phase,
                "current" to state.current,
                "over" to state.over,
                "winner" to state.winner,
                "lp" to state.lp,
                "deck" to state.deck,
                "hand" to state.hand,
                "mon" to state.mon.map { row ->
                    row.map { monster ->
                        monster?.let {
                            linkedMapOf(
                                "id" to it.id,
                                "pos" to it.pos,
                                "down" to it.down,
                                "attacked" to it.attacked,
                                "changed" to it.changed,
                            )
                        }
                    }
                },
                "st" to state.st.map { row ->
                    row.map { card -> card?.let { linkedMapOf("id" to it.id, "down" to it.down) } }
                },
                "gy" to state.gy,
                "window" to linkedMapOf(
                    "open" to state.window.open,
                    "owner" to state.window.owner,
                    "kind" to state.window.kind,
                    "zones" to state.window.zones,
                ),
                "can_act" to linkedMapOf(
                    "summon" to state.canAct.summon,
                    "set_monster" to state.canAct.setMonster,
                    "set_st" to state.canAct.setSt,
                    "activate_spell" to state.canAct.activateSpell,
                    "enter_battle" to state.canAct.enterBattle,
                    "attack" to state.canAct.attack,
                    "change_pos" to state.canAct.changePos,
                    "end_turn" to state.canAct.endTurn,
                ),
            ),
        )
    }
}

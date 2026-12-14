package com.reaprojects.poc.fake

import com.reaprojects.poc.engine.DuelState
import com.reaprojects.poc.engine.EngineBridge

/**
 * Scripted in-memory EngineBridge for JVM unit tests. Never touches the
 * native library.
 *
 * State scripting: every call to [state] consumes one entry of [states]
 * (a FIFO). Tests enqueue the exact sequence of states the controller
 * will observe. Calling [state] on an empty queue fails the test loudly.
 *
 * [parseYdc] implements the real .ydc layout (version byte 1 + 7 header
 * bytes + exactly three length-prefixed u16 blocks) so PackRepository can
 * be tested against synthetic bundles without the native library; it
 * mirrors the C++ parser's accept/reject behavior for the cases the
 * repository depends on.
 */
class FakeEngine : EngineBridge() {

    val states = ArrayDeque<DuelState>()
    val actions = mutableListOf<Triple<String, Int, Int>>()
    var aiRunTurnCalls = 0
    var aiRespondWindowCalls = 0
    var aiStepCalls = 0
    var aiStepsCalls = 0
    var lastAiStepsMax = -1
    /**
     * Scripted aiStep results (FIFO); when empty aiStep keeps returning
     * STEP_OK (1) so a demo run keeps stepping.
     */
    val aiStepResults = ArrayDeque<Int>()
    var createDuelCalls = 0
    var createDuelFromIdsCalls = 0
    /** Handle returned by createDuel/createDuelFromIds; 0 simulates a parse failure. */
    var createDuelResult = 42L
    var destroyDuelCalls = 0
    var lastPlayerDeck: ByteArray? = null
    /** Ids received by createDuelFromIds (the saved-deck path). */
    var lastPlayerIds: IntArray? = null
    /** Fusion Deck ids received by createDuelFromIds (S19.7). */
    var lastPlayerFusionIds: IntArray? = null
    var lastAiDeck: ByteArray? = null
    var lastAiLevel = -1
    var lastSeed = -1L
    /** startingPlayer of the last createDuel* call (T11b/S11.6 RPS winner). */
    var lastStartingPlayer = -1
    /** S21.3: the shuffle flag of the last createDuelFromIds call. */
    var lastShuffle = true
    /** Result returned by every action() call; tests flip it to simulate rejections. */
    var nextActionResult = 0

    // --- S21.2: fusion ---
    /** Packed 8-int records returned by [fusionOptions] (S21.5). */
    var fusionOptionsResult = IntArray(0)
    /** Fusion summons performed through the bridge: result id + material refs. */
    val fusionSummons = mutableListOf<Pair<Int, List<Int>>>()
    /** Result returned by [fusionSummon]; tests flip it to simulate rejections. */
    var nextFusionResult = 0

    // --- rewards / collection ---
    var rewardsToDraw = intArrayOf()
    var drawRewardsCalls = 0
    var lastDrawRewardsArgs: Triple<Int, Int, Int>? = null  // gameOrdinal, count, seed-low
    /** fullDeck flag of the last drawRewards call (S10 "Full Deck" option). */
    var lastFullDeck = false
    val collectionAdds = mutableListOf<Int>()
    var lastCollectionBytes: ByteArray? = null
    val collectionsFromBytes = mutableListOf<ByteArray>()

    // --- catalog ---
    var lastCatalogIds: IntArray? = null
    var lastCatalogProps: IntArray? = null

    override fun engineVersion() = "fake"

    override fun setCatalog(ids: IntArray, props: IntArray) {
        lastCatalogIds = ids
        lastCatalogProps = props
    }

    override fun createDuel(playerDeckYdc: ByteArray, aiDeckYdc: ByteArray, aiLevel: Int, seed: Long, startingPlayer: Int): Long {
        createDuelCalls++
        lastPlayerDeck = playerDeckYdc
        lastAiDeck = aiDeckYdc
        lastAiLevel = aiLevel
        lastSeed = seed
        lastStartingPlayer = startingPlayer
        return createDuelResult
    }

    override fun createDuelFromIds(playerIds: IntArray, playerFusionIds: IntArray, aiDeckYdc: ByteArray, aiLevel: Int, seed: Long, startingPlayer: Int, shuffle: Boolean): Long {
        createDuelFromIdsCalls++
        lastPlayerIds = playerIds
        lastPlayerFusionIds = playerFusionIds
        lastShuffle = shuffle
        lastAiDeck = aiDeckYdc
        lastAiLevel = aiLevel
        lastSeed = seed
        lastStartingPlayer = startingPlayer
        return createDuelResult
    }

    override fun stateJson(handle: Long): String =
        throw UnsupportedOperationException("FakeEngine tests use state() with hand-built states")

    override fun stateJsonForSeat(handle: Long, seat: Int): String =
        throw UnsupportedOperationException("LAN state views are covered by FakePvpEngine")

    override fun createPvpDuel(
        seat0Ids: IntArray,
        seat1Ids: IntArray,
        seed: Long,
        startingPlayer: Int,
    ): Long = throw UnsupportedOperationException("LAN duels are covered by FakePvpEngine")

    override fun state(handle: Long): DuelState =
        states.removeFirstOrNull()
            ?: throw AssertionError("FakeEngine: no scripted state left for state($handle)")

    override fun action(handle: Long, kind: String, a: Int, b: Int): Int {
        actions.add(Triple(kind, a, b))
        return nextActionResult
    }

    override fun fusionOptions(handle: Long): IntArray = fusionOptionsResult

    override fun fusionSummon(handle: Long, resultId: Int, materialRefs: IntArray): Int {
        fusionSummons.add(resultId to materialRefs.toList())
        return nextFusionResult
    }

    override fun replayLog(handle: Long): String = ""

    override fun aiRunTurn(handle: Long): Int {
        aiRunTurnCalls++
        return 0
    }

    /** Per-action snapshots the pacing path replays; null = the engine cannot (the plain path runs). */
    var beatsResult: List<DuelState>? = null
    var aiRunTurnBeatsCalls = 0

    override fun aiRunTurnBeats(handle: Long): List<DuelState>? {
        aiRunTurnBeatsCalls++
        return beatsResult
    }

    override fun aiRespondWindow(handle: Long): Int {
        aiRespondWindowCalls++
        return 0
    }

    override fun aiStep(handle: Long): Int {
        aiStepCalls++
        return aiStepResults.removeFirstOrNull() ?: 1
    }

    override fun aiSteps(handle: Long, maxSteps: Int): Int {
        aiStepsCalls++
        lastAiStepsMax = maxSteps
        return 0
    }

    override fun destroyDuel(handle: Long) {
        destroyDuelCalls++
    }

    override fun poolsFromBytes(poolsBin: ByteArray): Long = 7L

    override fun drawRewards(pools: Long, gameOrdinal: Int, count: Int, seed: Long, fullDeck: Boolean): IntArray {
        drawRewardsCalls++
        lastDrawRewardsArgs = Triple(gameOrdinal, count, seed.toInt())
        lastFullDeck = fullDeck
        return if (count <= rewardsToDraw.size) rewardsToDraw.copyOf(count) else rewardsToDraw.copyOf()
    }

    override fun destroyPools(handle: Long) = Unit

    override fun collectionCreate(): Long = 99L

    override fun collectionFromBytes(bytes: ByteArray): Long {
        collectionsFromBytes.add(bytes)
        return 99L
    }

    override fun collectionAdd(handle: Long, id: Int) {
        collectionAdds.add(id)
    }

    override fun collectionToBytes(handle: Long): ByteArray {
        // Real Collection persistence format (core/include/poc/duel/
        // collection.hpp): u8 version, u16 entry count, then per entry
        // u16 id + u8 copies, entries in ascending id order.
        val counts = LinkedHashMap<Int, Int>()
        for (id in collectionAdds) counts[id] = (counts[id] ?: 0) + 1
        val entries = counts.entries.sortedBy { it.key }
        val bytes = ByteArray(3 + 3 * entries.size)
        bytes[0] = 1
        bytes[1] = (entries.size and 0xFF).toByte()
        bytes[2] = ((entries.size shr 8) and 0xFF).toByte()
        entries.forEachIndexed { i, entry ->
            val pos = 3 + 3 * i
            bytes[pos] = (entry.key and 0xFF).toByte()
            bytes[pos + 1] = ((entry.key shr 8) and 0xFF).toByte()
            bytes[pos + 2] = (entry.value and 0xFF).toByte()
        }
        lastCollectionBytes = bytes
        return bytes
    }

    override fun collectionDestroy(handle: Long) = Unit

    override fun parseYdc(bytes: ByteArray): ByteArray {
        // Real .ydc layout (mirrors core/src/ydc.cpp accept/reject rules).
        if (bytes.size < 10 || bytes[0].toInt() != 1) {
            throw IllegalArgumentException("invalid ydc")
        }
        var pos = 8
        val blocks = ArrayList<List<Int>>(3)
        repeat(3) {
            if (pos + 2 > bytes.size) throw IllegalArgumentException("truncated ydc")
            val count = (bytes[pos].toInt() and 0xFF) or ((bytes[pos + 1].toInt() and 0xFF) shl 8)
            pos += 2
            if (pos + 2 * count > bytes.size) throw IllegalArgumentException("truncated ydc")
            val ids = ArrayList<Int>(count)
            repeat(count) { i ->
                ids.add((bytes[pos + 2 * i].toInt() and 0xFF) or
                        ((bytes[pos + 2 * i + 1].toInt() and 0xFF) shl 8))
            }
            pos += 2 * count
            blocks.add(ids)
        }
        if (pos != bytes.size) throw IllegalArgumentException("trailing bytes")
        val (main, fusion) = blocks[0] to blocks[1]
        val out = ByteArray(4 + 2 * (main.size + fusion.size))
        out[0] = (main.size and 0xFF).toByte()
        out[1] = ((main.size shr 8) and 0xFF).toByte()
        var p = 2
        for (id in main) {
            out[p++] = (id and 0xFF).toByte()
            out[p++] = ((id shr 8) and 0xFF).toByte()
        }
        out[p++] = (fusion.size and 0xFF).toByte()
        out[p++] = ((fusion.size shr 8) and 0xFF).toByte()
        for (id in fusion) {
            out[p++] = (id and 0xFF).toByte()
            out[p++] = ((id shr 8) and 0xFF).toByte()
        }
        return out
    }
}

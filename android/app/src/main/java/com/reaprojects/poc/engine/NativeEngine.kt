package com.reaprojects.poc.engine

/**
 * JNI-backed EngineBridge over the native `poc` shared library
 * (`app/src/main/cpp/poc_jni.cpp`, symbols
 * `Java_com_reaprojects_poc_engine_NativeEngine_*`).
 *
 * The library is loaded once when this object is first touched; UI code
 * calls [ensureLoaded] before any other engine interaction.
 */
object NativeEngine : EngineBridge() {

    init {
        System.loadLibrary("poc")
    }

    /** Touch point that triggers the one-time library load. */
    fun ensureLoaded() = Unit

    override fun engineVersion(): String = nativeVersion()

    external fun nativeVersion(): String

    external override fun setCatalog(ids: IntArray, props: IntArray)

    external override fun createDuel(
        playerDeckYdc: ByteArray,
        aiDeckYdc: ByteArray,
        aiLevel: Int,
        seed: Long,
        startingPlayer: Int,
    ): Long

    external override fun createDuelFromIds(
        playerIds: IntArray,
        playerFusionIds: IntArray,
        aiDeckYdc: ByteArray,
        aiLevel: Int,
        seed: Long,
        startingPlayer: Int,
        shuffle: Boolean,
    ): Long

    external override fun stateJson(handle: Long): String

    external override fun stateJsonForSeat(handle: Long, seat: Int): String

    external override fun createPvpDuel(
        seat0Ids: IntArray,
        seat1Ids: IntArray,
        seed: Long,
        startingPlayer: Int,
    ): Long

    external override fun action(handle: Long, kind: String, a: Int, b: Int): Int

    // S21.2: the fusion queries cross the bridge as packed ints/arrays; the
    // C++ side re-validates every request (fusionOptions is only a hint).
    external override fun fusionOptions(handle: Long): IntArray

    external override fun fusionSummon(handle: Long, resultId: Int, materialRefs: IntArray): Int

    external override fun replayLog(handle: Long): String

    external override fun aiRunTurn(handle: Long): Int

    external fun aiRunTurnBeatsNative(handle: Long): Array<String>?

    override fun aiRunTurnBeats(handle: Long): List<DuelState>? =
        aiRunTurnBeatsNative(handle)?.map { DuelState.parse(it) }

    external override fun aiRespondWindow(handle: Long): Int

    external override fun aiStep(handle: Long): Int

    external override fun aiSteps(handle: Long, maxSteps: Int): Int

    external override fun destroyDuel(handle: Long)

    external override fun poolsFromBytes(poolsBin: ByteArray): Long

    external override fun drawRewards(
        pools: Long,
        gameOrdinal: Int,
        count: Int,
        seed: Long,
        fullDeck: Boolean,
    ): IntArray

    external override fun destroyPools(handle: Long)

    external override fun collectionCreate(): Long

    external override fun collectionFromBytes(bytes: ByteArray): Long

    external override fun collectionAdd(handle: Long, id: Int)

    external override fun collectionToBytes(handle: Long): ByteArray

    external override fun collectionDestroy(handle: Long)

    external override fun parseYdc(bytes: ByteArray): ByteArray
}

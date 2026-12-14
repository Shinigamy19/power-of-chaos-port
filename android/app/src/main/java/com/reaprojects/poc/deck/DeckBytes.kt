package com.reaprojects.poc.deck

import com.reaprojects.poc.engine.EngineBridge

/**
 * Deck-id plumbing for LAN play (S18/T55).
 *
 * The single-player duel can start from a RAW .ydc image (the pack's
 * starter or a random bundle deck), but a LAN duel needs BOTH decks as id
 * lists (`createPvpDuel`). This object turns either source into the ids the
 * duplicate/legality rules can be applied to, so the lobby can validate and
 * hand over ONE authoritative deck per side.
 */
object DeckBytes {

    /**
     * Encodes [mainIds] and [fusionIds] into the packed .ydc layout the
     * engine's parseYdc reads (`u16 main-count + main ids + u16 fusion-count
     * + fusion ids`). Used by the deck editor's Export action.
     */
    fun encode(mainIds: IntArray, fusionIds: IntArray): ByteArray {
        val out = ArrayList<Byte>()
        out.add(1)
        repeat(7) { out.add(0) }
        for (block in listOf(mainIds.toList(), fusionIds.toList(), emptyList())) {
            out.add((block.size and 0xFF).toByte())
            out.add(((block.size shr 8) and 0xFF).toByte())
            for (id in block) {
                out.add((id and 0xFF).toByte())
                out.add(((id shr 8) and 0xFF).toByte())
            }
        }
        return out.toByteArray()
    }

    /**
     * Main-deck ids of a raw .ydc, read through the engine parser (the same
     * accept/reject rules the duel itself uses). Null when the image does
     * not parse.
     */
    fun mainIds(engine: EngineBridge, raw: ByteArray): IntArray? =
        decode(engine, raw)?.first?.takeIf { it.isNotEmpty() }

    /**
     * Both decks of a raw .ydc image (S19.3): the main ids and the Fusion
     * Deck ids, decoded from the packed `parseYdc` layout
     * (`u16 main-count + main ids + u16 fusion-count + fusion ids`,
     * poc_jni.cpp). Null when the image does not parse.
     */
    fun decode(engine: EngineBridge, raw: ByteArray): Pair<IntArray, IntArray>? {
        val packed = runCatching { engine.parseYdc(raw) }.getOrNull() ?: return null
        if (packed.size < 2) return null
        var at = 0
        val main = readBlock(packed, at) ?: return null
        at += 2 + 2 * main.size
        val fusion = readBlock(packed, at) ?: IntArray(0)
        return main to fusion
    }

    private fun readBlock(packed: ByteArray, at: Int): IntArray? {
        if (at + 2 > packed.size) return null
        val count = (packed[at].toInt() and 0xFF) or ((packed[at + 1].toInt() and 0xFF) shl 8)
        if (count < 0 || packed.size < at + 2 + 2 * count) return null
        return IntArray(count) { index ->
            val pos = at + 2 + 2 * index
            (packed[pos].toInt() and 0xFF) or ((packed[pos + 1].toInt() and 0xFF) shl 8)
        }
    }

    /**
     * Resolves the ids this device will bring to a LAN duel:
     * 1. a saved deck that validated ([PlayerDeckPlan.UseIds]),
     * 2. otherwise the pack's starter deck image ([starterYdc], T24),
     * 3. otherwise a random bundle deck ([randomYdc]).
     *
     * Null only when NOTHING parses (a broken install) - the caller shows
     * an honest error instead of hosting a duel with a phantom deck.
     */
    fun resolve(
        engine: EngineBridge,
        plan: PlayerDeckPlan,
        starterYdc: ByteArray?,
        randomYdc: () -> ByteArray,
    ): IntArray? {
        (plan as? PlayerDeckPlan.UseIds)?.let { return it.ids }
        starterYdc?.let { raw -> mainIds(engine, raw)?.let { return it } }
        return mainIds(engine, randomYdc())
    }
}

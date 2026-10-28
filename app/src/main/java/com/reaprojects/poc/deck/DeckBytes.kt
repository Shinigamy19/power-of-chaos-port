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
     * Main-deck ids of a raw .ydc, read through the engine parser (the same
     * accept/reject rules the duel itself uses). Null when the image does
     * not parse.
     */
    fun mainIds(engine: EngineBridge, raw: ByteArray): IntArray? {
        val packed = runCatching { engine.parseYdc(raw) }.getOrNull() ?: return null
        if (packed.size < 2) return null
        val count = (packed[0].toInt() and 0xFF) or ((packed[1].toInt() and 0xFF) shl 8)
        if (count <= 0 || packed.size < 2 + 2 * count) return null
        return IntArray(count) { index ->
            val at = 2 + 2 * index
            (packed[at].toInt() and 0xFF) or ((packed[at + 1].toInt() and 0xFF) shl 8)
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

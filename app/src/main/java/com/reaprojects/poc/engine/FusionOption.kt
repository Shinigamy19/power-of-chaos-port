package com.reaprojects.poc.engine

/**
 * S21.2: one fusion the player can perform right now, as reported by the
 * ENGINE (`EngineBridge.fusionOptions`, the only holder of the recipe
 * table: 55 recipes measured out of the shipped executable).
 *
 * [result] is the Fusion monster's card id (it must sit in the Fusion Deck)
 * and [materialIndices] are hand indices of the ingredients, in the recipe's
 * order - directly usable as `EngineBridge.fusionSummon(result, indices)`.
 */
data class FusionOption(val result: Int, val materialIndices: List<Int>)

/**
 * Decodes the packed `fusionOptions` array: fixed 5-int records
 * `[result, materialCount, i0, i1, i2]`.
 *
 * Tolerant by design: a trailing partial record is ignored rather than
 * throwing (a truncated array must not crash the duel screen), and a
 * `materialCount` outside 2..3 is discarded because those are the only
 * widths the measured data holds.
 */
object FusionOptions {

    const val RECORD_WIDTH = 5
    const val MIN_MATERIALS = 2
    const val MAX_MATERIALS = 3

    /**
     * Polymerization's id in the master catalog - the same constant the
     * engine uses (`kPolymerizationCardId` in duel.hpp). It is the card that
     * turns a recipe into the Special Summon, so the UI keys its fusion entry
     * point on it.
     */
    const val POLYMERIZATION_ID = 1003

    fun decode(flat: IntArray): List<FusionOption> {
        if (flat.size < RECORD_WIDTH) return emptyList()
        val options = mutableListOf<FusionOption>()
        var cursor = 0
        while (cursor + RECORD_WIDTH <= flat.size) {
            val result = flat[cursor]
            val count = flat[cursor + 1]
            if (count in MIN_MATERIALS..MAX_MATERIALS) {
                options += FusionOption(
                    result = result,
                    materialIndices = (0 until count).map { flat[cursor + 2 + it] },
                )
            }
            cursor += RECORD_WIDTH
        }
        return options
    }
}

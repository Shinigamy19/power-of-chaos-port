package com.reaprojects.poc.engine

/**
 * S21.2/S21.5: one fusion the player can perform right now, as reported by
 * the ENGINE (`EngineBridge.fusionOptions`, the only holder of the recipe
 * table: 55 recipes measured out of the shipped executable).
 *
 * [result] is the Fusion monster's card id (it must sit in the Fusion Deck)
 * and [materials] are the PHYSICAL cards that pay for it, in the recipe's
 * order - directly usable as `EngineBridge.fusionSummon(result, refs)`.
 */
data class FusionOption(val result: Int, val materials: List<FusionMaterial>)

/**
 * S21.5: one fusion ingredient. The original accepts materials from the hand
 * AND from the monster row (measured in the fusion recording: Steel Ogre
 * Grotto #1 on the field + Lesser Dragon in hand), and the user confirmed two
 * hand cards also work, so both sources share one address space with a flag.
 *
 * @property fromField false = [index] is a hand slot; true = a monster zone.
 */
data class FusionMaterial(val fromField: Boolean, val index: Int)

/**
 * Decodes the packed `fusionOptions` array: fixed 8-int records
 * `[result, materialCount, src0, i0, src1, i1, src2, i2]` where `src` is 0
 * for a hand material and 1 for a field material (S21.5).
 *
 * Tolerant by design: a trailing partial record is ignored rather than
 * throwing (a truncated array must not crash the duel screen), and a
 * `materialCount` outside 2..3 is discarded because those are the only
 * widths the measured data holds.
 */
object FusionOptions {

    const val RECORD_WIDTH = 8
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
                val materials = (0 until count).map { slot ->
                    val src = flat[cursor + 2 + 2 * slot]
                    val index = flat[cursor + 3 + 2 * slot]
                    FusionMaterial(fromField = src != 0, index = index)
                }
                // A negative index names no card: keep the option out rather
                // than sending a request the engine can only reject.
                if (materials.none { it.index < 0 }) {
                    options += FusionOption(result = result, materials = materials)
                }
            }
            cursor += RECORD_WIDTH
        }
        return options
    }

    /** Flat `[src, index, ...]` refs for `EngineBridge.fusionSummon`. */
    fun encodeRefs(materials: List<FusionMaterial>): IntArray {
        val out = IntArray(materials.size * 2)
        materials.forEachIndexed { slot, material ->
            out[2 * slot] = if (material.fromField) 1 else 0
            out[2 * slot + 1] = material.index
        }
        return out
    }
}

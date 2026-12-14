package com.reaprojects.poc.ui

import com.reaprojects.poc.data.GameText.tr
import com.reaprojects.poc.engine.FusionMaterial

/**
 * S21.6/T71: the MANUAL material step of the fusion flow, as pure data so the
 * JVM tests pin it without a device.
 *
 * Measured in the fusion recording (L101): after the player picks the fusion
 * RESULT, the original asks "Selecciona los 2 monstruos que deseas usar como
 * material" and the player taps the physical cards - one on the field and one
 * in the hand in the recording. The port starts the selection PRE-FILLED with
 * the engine's suggestion (hand copies first), so accepting it is one tap and
 * any tap on another own card swaps the set.
 *
 * Rules:
 * - at most [needed] materials, no repeated physical card (same source and index);
 * - toggling a picked card removes it;
 * - [refs] is the `[src, index, ...]` payload the engine expects.
 */
class FusionSelectionPresenter(
    val resultId: Int,
    val needed: Int,
    picks: List<FusionMaterial> = emptyList(),
) {

    private val chosen: MutableList<FusionMaterial> =
        picks.filter { it.index >= 0 }.distinct().take(needed.coerceAtLeast(0)).toMutableList()

    /** The currently picked materials, in pick order. */
    val materials: List<FusionMaterial> get() = chosen.toList()

    val count: Int get() = chosen.size

    /** True when the request can be sent: exactly [needed] materials. */
    val ready: Boolean get() = needed > 0 && chosen.size == needed

    /**
     * Adds or removes [material]. Returns a NEW presenter (the activity keeps
     * one immutable instance per state) so the flow stays testable.
     */
    fun toggle(material: FusionMaterial): FusionSelectionPresenter {
        if (material.index < 0 || needed <= 0) return this
        val next = chosen.toMutableList()
        if (!next.remove(material) && next.size < needed) next.add(material)
        return FusionSelectionPresenter(resultId, needed, next)
    }

    /** Hint-bar sentence for the current step. */
    fun hint(): String =
        tr("Elegí %s material(es): toca tus cartas en la mano o tus monstruos (%s/%s).", needed, count, needed)

    /** Flat `[src, index, ...]` refs for `EngineBridge.fusionSummon`. */
    fun refs(): IntArray {
        val out = IntArray(chosen.size * 2)
        chosen.forEachIndexed { slot, material ->
            out[2 * slot] = if (material.fromField) 1 else 0
            out[2 * slot + 1] = material.index
        }
        return out
    }
}

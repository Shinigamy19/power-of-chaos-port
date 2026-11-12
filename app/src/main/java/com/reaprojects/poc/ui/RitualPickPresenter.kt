package com.reaprojects.poc.ui

/**
 * Choosing the Tributes of a ritual spell. The monsters that can be offered
 * live on the field AND in the hand, so (unlike the field picks) they are
 * listed in a popup, one at a time, with the Level Stars gathered so far; the
 * ritual activates as soon as the total reaches the level.
 *
 * The choice travels to the engine as `1 + mask`: bit z = own monster zone z,
 * bit 5 + i = hand card i (see `Duel::activate_hand_spell`).
 */
object RitualPickPresenter {
    const val ACTION = "rit"

    /** A monster that can be offered; [index] is the zone (field) or the hand index. */
    data class Candidate(val fromField: Boolean, val index: Int, val level: Int, val name: String)

    fun key(candidate: Candidate): Pair<Boolean, Int> = candidate.fromField to candidate.index

    /** Rows for the candidates not picked yet. */
    fun rows(candidates: List<Candidate>, picked: Set<Pair<Boolean, Int>>): List<PopupItem> =
        candidates.filter { key(it) !in picked }.map {
            val where = if (it.fromField) "campo" else "mano"
            PopupItem(
                "$ACTION:${if (it.fromField) 0 else 1}:${it.index}",
                "${it.name} (Nv ${it.level}, $where)",
                true,
            )
        }

    /** `rit:<0 field|1 hand>:<index>` -> (fromField, index), or null for any other id. */
    fun parse(id: String): Pair<Boolean, Int>? {
        val parts = id.split(':')
        if (parts.size != 3 || parts[0] != ACTION) return null
        val index = parts[2].toIntOrNull() ?: return null
        return when (parts[1]) {
            "0" -> true to index
            "1" -> false to index
            else -> null
        }
    }

    fun total(candidates: List<Candidate>, picked: Set<Pair<Boolean, Int>>): Int =
        candidates.filter { key(it) in picked }.sumOf { it.level }

    /** The engine's `choice` for the picked monsters. */
    fun choice(picked: Set<Pair<Boolean, Int>>): Int =
        1 + picked.fold(0) { mask, (field, index) -> mask or (1 shl (if (field) index else 5 + index)) }
}

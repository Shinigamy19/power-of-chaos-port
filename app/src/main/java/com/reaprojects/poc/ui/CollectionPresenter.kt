package com.reaprojects.poc.ui

/**
 * One row of the collection screen (S10).
 *
 * Pool rows: [availableHere] true (owned or greyed-out/locked). Foreign
 * rows: owned but their mask lacks this game's bit — visible proof of
 * forward-only compatibility (unlocked elsewhere, unusable here).
 */
data class CollectionRow(
    val id: Int,
    val name: String,
    val copies: Int,
    val owned: Boolean,
    val availableHere: Boolean,
    /** Games whose bit the mask carries (empty when the id is unknown). */
    val usableGames: List<String>,
)

/** Pure list-building of the collection screen; the activity wires Views. */
object CollectionPresenter {

    const val FOREIGN_SECTION = "Cartas de otros juegos"

    /** Pool section: every card of the current game's pool in order. */
    fun rows(
        poolIds: List<Int>,
        owned: Map<Int, Int>,
        maskById: Map<Int, Int>,
        gameBit: Int,
        names: Map<Int, String>,
    ): List<CollectionRow> = poolIds.map { id ->
        val copies = owned[id] ?: 0
        val mask = maskById[id]
        CollectionRow(
            id = id,
            name = names[id] ?: "Carta #$id",
            copies = copies,
            owned = copies > 0,
            availableHere = mask != null && (mask and gameBit) != 0,
            usableGames = gameNames(mask ?: 0),
        )
    }

    /**
     * "Cartas de otros juegos": owned cards whose mask LACKS the game's
     * bit (ids unknown to every loaded pack count as lacking — they are
     * shown with an empty usable-games list rather than hidden).
     */
    fun foreignRows(
        owned: Map<Int, Int>,
        maskById: Map<Int, Int>,
        gameBit: Int,
        names: Map<Int, String>,
    ): List<CollectionRow> = owned.entries
        .sortedBy { it.key }
        .mapNotNull { (id, copies) ->
            val mask = maskById[id]
            if (mask != null && (mask and gameBit) != 0) return@mapNotNull null
            CollectionRow(
                id = id,
                name = names[id] ?: "Carta #$id",
                copies = copies,
                owned = true,
                availableHere = false,
                usableGames = gameNames(mask ?: 0),
            )
        }

    /** Header "Colección: NN/POOL". */
    fun headerText(poolSize: Int, ownedInPool: Int): String = "Colección: $ownedInPool/$poolSize"

    // ------------------------------------------------------ paging + counter (S11.5)

    /** Cards per page: the painted 9x5 list_bg grid (measured, S11Frame). */
    const val PAGE_SIZE = CollectionFrame.PAGE_SIZE

    /** Pages needed for [total] items at [pageSize] per page (1 for empty/degenerate). */
    fun pageCount(total: Int, pageSize: Int): Int =
        if (total <= 0 || pageSize <= 0) 1 else (total + pageSize - 1) / pageSize

    /** One page of [items] in order; out-of-range pages clamp into [0, pages). */
    fun <T> pageSlice(items: List<T>, page: Int, pageSize: Int): List<T> {
        val size = if (pageSize <= 0) 1 else pageSize
        val start = page.coerceIn(0, pageCount(items.size, size) - 1) * size
        return items.subList(start, minOf(start + size, items.size))
    }

    /** "NN / MMM" owned-over-pool counter rendered with the original digit strips. */
    fun counterText(ownedInPool: Int, poolTotal: Int): String = "$ownedInPool / $poolTotal"

    /** Full game names for the mask's set bits, in game order. */
    fun gameNames(mask: Int): List<String> =
        Games.ALL.filterIndexed { index, _ -> (mask and (1 shl index)) != 0 }.map { it.second }
}

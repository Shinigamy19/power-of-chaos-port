package com.reaprojects.poc.ui

import com.reaprojects.poc.deck.DeckValidator

/** One row of the deck editor's collection pane. */
data class DeckEditorRow(
    val id: Int,
    val name: String,
    val owned: Int,
    val inDeck: Int,
    /** Unowned pool cards stay VISIBLE (S10 progression display) but disabled. */
    val enabled: Boolean,
)

/** One row of the deck editor's deck pane ("name xN"). */
data class DeckCountRow(val id: Int, val name: String, val count: Int)

/** Outcome of tapping a card in the collection pane. */
sealed class AddResult {
    data class Added(val deckCounts: Map<Int, Int>) : AddResult()
    /** Rejected with the Spanish message the UI shows as a toast. */
    data class Rejected(val message: String) : AddResult()
}

/**
 * Pure list-building and tap rules of the deck editor (S6/S10);
 * [DeckEditorActivity] only wires these functions to Views.
 */
object DeckEditorPresenter {

    /**
     * Left pane rows: the current game's pool in the given order, filtered
     * by a case-insensitive name query and (optionally) owned-only.
     */
    fun rows(
        poolIds: List<Int>,
        names: Map<Int, String>,
        owned: Map<Int, Int>,
        deckCounts: Map<Int, Int>,
        query: String = "",
        ownedOnly: Boolean = false,
    ): List<DeckEditorRow> {
        val needle = query.trim()
        return poolIds.mapNotNull { id ->
            val ownedCopies = owned[id] ?: 0
            if (ownedOnly && ownedCopies == 0) return@mapNotNull null
            if (needle.isNotEmpty() &&
                !names[id].orEmpty().contains(needle, ignoreCase = true)
            ) {
                return@mapNotNull null
            }
            DeckEditorRow(
                id = id,
                name = names[id] ?: "Carta #$id",
                owned = ownedCopies,
                inDeck = deckCounts[id] ?: 0,
                enabled = ownedCopies > 0,
            )
        }
    }

    /**
     * Adds one copy of [id], enforcing the owned count and the 3-copy cap
     * (the community "limited" approximation, DeckValidator docs) with
     * Spanish messages for the toasts.
     */
    fun add(deckCounts: Map<Int, Int>, owned: Map<Int, Int>, id: Int): AddResult {
        val current = deckCounts[id] ?: 0
        val ownedCopies = owned[id] ?: 0
        return when {
            ownedCopies == 0 -> AddResult.Rejected("No posees esta carta.")
            current >= DeckValidator.MAX_COPIES ->
                AddResult.Rejected("Máximo ${DeckValidator.MAX_COPIES} copias de cada carta en el mazo.")
            current >= ownedCopies ->
                AddResult.Rejected("Solo posees $ownedCopies copia(s) de esta carta.")
            else -> AddResult.Added(deckCounts + (id to current + 1))
        }
    }

    /** Removes one copy; the count reaching zero drops the card. */
    fun remove(deckCounts: Map<Int, Int>, id: Int): Map<Int, Int> {
        val current = deckCounts[id] ?: return deckCounts
        return if (current <= 1) deckCounts - id else deckCounts + (id to current - 1)
    }

    /** Right pane rows in deck insertion order. */
    fun deckRows(names: Map<Int, String>, deckCounts: Map<Int, Int>): List<DeckCountRow> =
        deckCounts.map { (id, count) ->
            DeckCountRow(id, names[id] ?: "Carta #$id", count)
        }

    /** Header "NN/40-60 · válido" / "NN/40-60 · inválido: <motivo>". */
    fun headerText(cards: List<Int>, poolMaskById: Map<Int, Int>, gameBit: Int): String {
        val validation = DeckValidator.validate(cards, poolMaskById, gameBit)
        val state = if (validation.ok) "válido" else "inválido: ${validation.message}"
        return "${cards.size}/${DeckValidator.MIN_CARDS}-${DeckValidator.MAX_CARDS} · $state"
    }
}

package com.reaprojects.poc.ui

/**
 * S12: ids of cards won in this session that still wear the original's
 * "NUEVO" stamp in the card list and the deck editor. The collection format
 * has no "new" flag (CollectionStore.kt), so this is transient UI state in
 * memory, cleared when the player opens the card's detail. No timing is
 * invented: the badge art is the shipped `duel/get/card_new_s` (139x45),
 * measured in the original at 20.03-20.20 s of the victory sequence
 * (odd/tasks/power-of-chaos-android.md:666).
 */
object NewCardBadge {
    private val ids = mutableSetOf<Int>()

    fun mark(cards: IntArray) {
        ids.addAll(cards.asIterable())
    }

    fun has(id: Int): Boolean = ids.contains(id)

    fun seen(id: Int) {
        ids.remove(id)
    }

    fun clear() {
        ids.clear()
    }
}

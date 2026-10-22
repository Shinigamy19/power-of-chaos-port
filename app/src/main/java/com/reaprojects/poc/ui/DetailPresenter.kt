package com.reaprojects.poc.ui

import com.reaprojects.poc.data.CatalogCard

/**
 * T11c/S11.3 + S11.7: content of the left detail panel for the currently
 * inspected card - SPANISH `name` and `description` straight from the
 * bundle catalog (decoded from card_descspa.bin in T11a/L27), plus the
 * `ATK/ x DEF/ y` strip for monsters only (the reference frame shows the
 * strip floating under the description of a spell - treated as the
 * original's sticky leftover, not replicated). No selection keeps the
 * panel EMPTY exactly like the original.
 */
data class DetailContent(
    val show: Boolean,
    val name: String,
    val description: String,
    val statsLine: String?,
) {
    companion object {
        val EMPTY = DetailContent(show = false, name = "", description = "", statsLine = null)
    }
}

object DetailPresenter {

    fun present(card: CatalogCard?): DetailContent {
        card ?: return DetailContent.EMPTY
        val monster = PopupPresenter.isMonster(card)
        return DetailContent(
            show = true,
            name = card.name,
            description = card.description,
            statsLine = if (monster) "ATK/ ${card.atk} DEF/ ${card.def}" else null,
        )
    }
}

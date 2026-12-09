package com.reaprojects.poc.ui

import com.reaprojects.poc.data.GameText.tr
import com.reaprojects.poc.data.CatalogCard

/**
 * T11c/S11.3 + S11.7: content of the left detail panel for the currently
 * inspected card - SPANISH `name` and `description` straight from the
 * bundle catalog (decoded from card_descspa.bin in T11a/L27), plus the
 * `ATAQUE x DEFENSA y` strip for monsters only. T20 measurement of the
 * original captures (`s9/o_now.png`, `s9/orig_b.png`): the strip's first
 * word spans ~30 px (~6 glyphs) and the second ~29 px (~7 glyphs) at the
 * game's ~5 px/char face - ATAQUE/DEFENSA, not ATK/DEF. The reference
 * frame showing the strip under a SPELL's description is treated as the
 * original's sticky leftover, not replicated. No selection keeps the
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
            statsLine = if (monster) tr("ATAQUE %s DEFENSA %s", card.atk, card.def) else null,
        )
    }
}

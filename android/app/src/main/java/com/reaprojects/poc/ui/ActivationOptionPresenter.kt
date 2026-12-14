package com.reaprojects.poc.ui
import com.reaprojects.poc.data.GameText.tr

/**
 * Options for hand-spell activations that need an explicit player choice:
 * - 1448 Scroll of Bewitchment: rewritten attribute (1 Luz .. 6 Viento)
 * - 962 7 Completed: +700 stat (1 = ATK, 2 = DEF)
 *
 * The option rides the activate_spell action as the packed option value.
 */
object ActivationOptionPresenter {
    const val ACTION = "actopt"

    fun needsOption(cardId: Int): Boolean = cardId == 1448 || cardId == 962

    fun rows(cardId: Int): List<PopupItem> = when (cardId) {
        1448 -> listOf(
            PopupItem("$ACTION:$cardId:1", tr("Luz"), true),
            PopupItem("$ACTION:$cardId:2", tr("Oscuridad"), true),
            PopupItem("$ACTION:$cardId:3", tr("Agua"), true),
            PopupItem("$ACTION:$cardId:4", tr("Fuego"), true),
            PopupItem("$ACTION:$cardId:5", tr("Tierra"), true),
            PopupItem("$ACTION:$cardId:6", tr("Viento"), true),
        )
        962 -> listOf(
            PopupItem("$ACTION:$cardId:1", "ATK +700", true),
            PopupItem("$ACTION:$cardId:2", "DEF +700", true),
        )
        else -> emptyList()
    }

    /** `actopt:<cardId>:<option>` -> (cardId, option), or null. */
    fun parse(id: String): Pair<Int, Int>? {
        val parts = id.split(':')
        if (parts.size != 3 || parts[0] != ACTION) return null
        val cardId = parts[1].toIntOrNull() ?: return null
        val option = parts[2].toIntOrNull() ?: return null
        return cardId to option
    }
}
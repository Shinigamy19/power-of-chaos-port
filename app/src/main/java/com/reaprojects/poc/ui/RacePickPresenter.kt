package com.reaprojects.poc.ui

/**
 * DNA Surgery 1145 and The Regulation of Tribe 1146 ask the activator for a monster Type (1..20).
 * The popup shows them [PER_PAGE] at a time with a row to turn the page.
 */
object RacePickPresenter {
    const val ACTION = "actrace"
    const val PAGE = "actracepage"
    const val PER_PAGE = 7
    private const val RACE_COUNT = 20

    fun needsRace(cardId: Int): Boolean = cardId == 1145 || cardId == 1146

    fun pageCount(): Int = (RACE_COUNT + PER_PAGE - 1) / PER_PAGE

    /** The rows of [page] for the trap in [zone]: its Types plus a row to move to the next page. */
    fun rows(zone: Int, page: Int): List<PopupItem> {
        val safe = page.coerceIn(0, pageCount() - 1)
        val first = safe * PER_PAGE + 1
        val last = minOf(first + PER_PAGE - 1, RACE_COUNT)
        val items = (first..last).map { PopupItem("$ACTION:$zone:$it", DeckEditorPresenter.raceLabel(it), true) }
        return items + PopupItem("$PAGE:$zone:${(safe + 1) % pageCount()}", "…", true)
    }

    /** `actrace:<zone>:<race>` -> (zone, race), or null. */
    fun parse(id: String): Pair<Int, Int>? {
        val parts = id.split(':')
        if (parts.size != 3 || parts[0] != ACTION) return null
        return (parts[1].toIntOrNull() ?: return null) to (parts[2].toIntOrNull() ?: return null)
    }

    /** `actracepage:<zone>:<page>` -> (zone, page), or null. */
    fun parsePage(id: String): Pair<Int, Int>? {
        val parts = id.split(':')
        if (parts.size != 3 || parts[0] != PAGE) return null
        return (parts[1].toIntOrNull() ?: return null) to (parts[2].toIntOrNull() ?: return null)
    }
}

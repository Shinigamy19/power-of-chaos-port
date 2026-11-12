package com.reaprojects.poc.ui

/**
 * Choosing which monster a rescue monster (The Forgiving Maiden, Lady Panther,
 * Crimson Sentry) brings back, among those destroyed in battle this turn. The
 * original picks from a list (0x407580 over the 0x58d list); the engine's
 * `choice` is 1 + the index in that list.
 */
object RescuePickPresenter {
    const val ACTION = "resc"

    fun rows(zone: Int, pool: List<Int>, nameOf: (Int) -> String): List<PopupItem> =
        pool.mapIndexed { index, id -> PopupItem("$ACTION:$zone:$index", nameOf(id), true) }

    /** `resc:<zone>:<index>` -> (zone, index), or null for any other id. */
    fun parse(id: String): Pair<Int, Int>? {
        val parts = id.split(':')
        if (parts.size != 3 || parts[0] != ACTION) return null
        val zone = parts[1].toIntOrNull() ?: return null
        val index = parts[2].toIntOrNull() ?: return null
        return zone to index
    }

    fun choice(index: Int) = 1 + index
}

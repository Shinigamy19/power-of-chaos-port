package com.reaprojects.poc.ui

/**
 * The three content packs (S8) and their pool-mask bits (S10:
 * bit0 yugi, bit1 kaiba, bit2 joey — forward-only compatibility).
 */
object Games {

    val ALL: List<Pair<String, String>> = listOf(
        "yugi" to "Yugi the Destiny",
        "kaiba" to "Kaiba the Revenge",
        "joey" to "Joey the Passion",
    )

    fun label(game: String): String = ALL.firstOrNull { it.first == game }?.second ?: game

    /** Ordinal matching the core Game enum (0=Yugi, 1=Kaiba, 2=Joey). */
    fun ordinal(game: String): Int = ALL.indexOfFirst { it.first == game }.coerceAtLeast(0)

    /** Pool-mask bit of the game. */
    fun bit(game: String): Int = 1 shl ordinal(game)

    /**
     * Subfolder of the bundle's `chrome/` tree holding this game's
     * original title/janken art (S11/T11b): y/ (yugi), k/ (kaiba),
     * j/ (joey).
     */
    fun chromeDir(game: String): String = when (game) {
        "kaiba" -> "k"
        "joey" -> "j"
        else -> "y"
    }
}

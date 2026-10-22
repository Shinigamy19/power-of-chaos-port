package com.reaprojects.poc.ui

import android.content.Context

/** Options used when launching a duel from GameSelectActivity. */
data class GameLaunch(val game: String, val aiLevel: Int, val fullDeck: Boolean)

/**
 * Per-game duel options (S5 difficulty, S10 Joey "Full Deck"): AI
 * difficulty 1..9 (default 5) persisted per game, plus the original
 * "Full Deck (cartas de los 3 juegos)" toggle which exists for Joey only.
 *
 * The storage is injected as lambdas so the logic is JVM-testable;
 * GameSelectActivity supplies SharedPreferences-backed lambdas.
 */
class GameOptions(
    private val readInt: (String) -> Int?,
    private val writeInt: (String, Int) -> Unit,
    private val readBoolean: (String) -> Boolean?,
    private val writeBoolean: (String, Boolean) -> Unit,
) {

    fun level(game: String): Int =
        (readInt(levelKey(game)) ?: DEFAULT_LEVEL).coerceIn(MIN_LEVEL, MAX_LEVEL)

    fun setLevel(game: String, level: Int) =
        writeInt(levelKey(game), level.coerceIn(MIN_LEVEL, MAX_LEVEL))

    fun fullDeck(): Boolean = readBoolean(FULL_DECK_KEY) ?: false

    fun setFullDeck(enabled: Boolean) = writeBoolean(FULL_DECK_KEY, enabled)

    /** Launch options for [game]; "Full Deck" applies to Joey only. */
    fun launchFor(game: String): GameLaunch =
        GameLaunch(game, level(game), game == "joey" && fullDeck())

    private fun levelKey(game: String) = "ai_level_$game"

    companion object {
        const val PREFS_NAME = "poc_options"
        const val FULL_DECK_KEY = "full_deck"
        const val DEFAULT_LEVEL = 5
        const val MIN_LEVEL = 1
        const val MAX_LEVEL = 9
    }
}

/**
 * SharedPreferences-backed options for this context (shared by the
 * slimmed launcher and the title screen's Opciones dialog, T11b). The
 * storage lambdas mirror what GameSelectActivity used to inline.
 */
fun Context.gameOptions(): GameOptions {
    val prefs = getSharedPreferences(GameOptions.PREFS_NAME, Context.MODE_PRIVATE)
    return GameOptions(
        readInt = { key ->
            if (prefs.contains(key)) prefs.getInt(key, GameOptions.DEFAULT_LEVEL) else null
        },
        writeInt = { key, value -> prefs.edit().putInt(key, value).apply() },
        readBoolean = { key ->
            if (prefs.contains(key)) prefs.getBoolean(key, false) else null
        },
        writeBoolean = { key, value -> prefs.edit().putBoolean(key, value).apply() },
    )
}

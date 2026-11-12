package com.reaprojects.poc.ui

import android.content.Context

/** Options used when launching a duel from GameSelectActivity. */
data class GameLaunch(val game: String, val aiLevel: Int, val fullDeck: Boolean)

/**
 * Per-game duel options: the original Joey "Full Deck (cartas de los 3
 * juegos)" toggle, which exists for Joey only. The AI difficulty is NOT an
 * option: in the original the user never picks it, the opponent's deck
 * climbs with the player's streaks ([com.reaprojects.poc.duel.OpponentChooser]),
 * so every launch carries the same fixed engine level.
 *
 * The storage is injected as lambdas so the logic is JVM-testable;
 * the activities supply SharedPreferences-backed lambdas.
 */
class GameOptions(
    private val readInt: (String) -> Int?,
    private val writeInt: (String, Int) -> Unit,
    private val readBoolean: (String) -> Boolean?,
    private val writeBoolean: (String, Boolean) -> Unit,
) {

    fun fullDeck(): Boolean = readBoolean(FULL_DECK_KEY) ?: false

    fun setFullDeck(enabled: Boolean) = writeBoolean(FULL_DECK_KEY, enabled)

    /** Launch options for [game]; "Full Deck" applies to Joey only. */
    fun launchFor(game: String): GameLaunch =
        GameLaunch(game, AI_LEVEL, game == "joey" && fullDeck())

    companion object {
        const val PREFS_NAME = "poc_options"
        const val FULL_DECK_KEY = "full_deck"
        /** The one engine level every duel runs at (never chosen by the user). */
        const val AI_LEVEL = 5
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
            if (prefs.contains(key)) prefs.getInt(key, 0) else null
        },
        writeInt = { key, value -> prefs.edit().putInt(key, value).apply() },
        readBoolean = { key ->
            if (prefs.contains(key)) prefs.getBoolean(key, false) else null
        },
        writeBoolean = { key, value -> prefs.edit().putBoolean(key, value).apply() },
    )
}

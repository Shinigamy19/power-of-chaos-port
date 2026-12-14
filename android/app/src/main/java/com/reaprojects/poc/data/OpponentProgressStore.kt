package com.reaprojects.poc.data

import android.content.Context
import com.reaprojects.poc.duel.OpponentChooser

/**
 * The progress the original keeps between duels (see [OpponentChooser]):
 * last result, streak and Joey's stage, one record per game. The storage is
 * injected as lambdas so the logic is JVM-testable.
 */
class OpponentProgressStore(
    private val readInt: (String) -> Int?,
    private val writeInt: (String, Int) -> Unit,
) {

    fun load(game: String): OpponentChooser.Progress = OpponentChooser.Progress(
        last = (readInt("last_$game") ?: 0).coerceIn(0, 2),
        streak = (readInt("streak_$game") ?: 0).coerceIn(0, 255),
        stage = (readInt("stage_$game") ?: 1).coerceIn(1, 7),
    )

    /** Records one finished duel and returns the new progress. */
    fun record(game: String, won: Boolean, fullDeck: Boolean): OpponentChooser.Progress {
        val next = OpponentChooser.afterDuel(game, load(game), won, fullDeck)
        writeInt("last_$game", next.last)
        writeInt("streak_$game", next.streak)
        writeInt("stage_$game", next.stage)
        // Yugi and Kaiba share one last-result/streak pair (the original's end-of-duel code copies
        // it to the other game); Joey keeps its own.
        SHARED_STREAK[game]?.let { other ->
            writeInt("last_$other", next.last)
            writeInt("streak_$other", next.streak)
        }
        return next
    }

    companion object {
        const val PREFS_NAME = "poc_progress"

        private val SHARED_STREAK = mapOf("yugi" to "kaiba", "kaiba" to "yugi")

        fun forApp(context: Context): OpponentProgressStore {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            return OpponentProgressStore(
                readInt = { key -> if (prefs.contains(key)) prefs.getInt(key, 0) else null },
                writeInt = { key, value -> prefs.edit().putInt(key, value).apply() },
            )
        }
    }
}

package com.reaprojects.poc.deck

import com.reaprojects.poc.engine.MiniJson
import java.io.File

/**
 * One saved player deck (S6 deck editor, S10 cross-game rules):
 * `{"format":1,"game":"yugi","cards":[u16 ids...]}` persisted at
 * `<filesDir>/decks/<game>.json` — one deck per game.
 */
data class DeckModel(val format: Int, val game: String, val cards: List<Int>) {

    fun encode(): String =
        """{"format":$format,"game":"$game","cards":[${cards.joinToString(",")}]}"""

    companion object {
        const val FORMAT = 1

        /** Parses the deck JSON; any malformed or unknown-format payload throws. */
        fun parse(text: String): DeckModel {
            val obj = MiniJson.parse(text) as? Map<*, *>
                ?: throw IllegalArgumentException("deck: root is not an object")
            val format = (obj["format"] as? Number)?.toInt()
                ?: throw IllegalArgumentException("deck: missing numeric 'format'")
            if (format != FORMAT) {
                throw IllegalArgumentException("deck: unknown format $format")
            }
            val game = obj["game"] as? String
                ?: throw IllegalArgumentException("deck: missing string 'game'")
            val raw = obj["cards"] as? List<*>
                ?: throw IllegalArgumentException("deck: missing 'cards' array")
            val cards = raw.map { value ->
                val id = (value as? Number)?.toInt()
                    ?: throw IllegalArgumentException("deck: non-numeric card id")
                if (id < 0 || id > 0xFFFF) {
                    throw IllegalArgumentException("deck: card id out of u16 range: $id")
                }
                id
            }
            return DeckModel(format, game, cards)
        }
    }
}

/** Outcome of reading `<filesDir>/decks/<game>.json`. */
sealed class LoadResult {
    object Missing : LoadResult()
    object Corrupt : LoadResult()
    data class Loaded(val deck: DeckModel) : LoadResult()
}

/**
 * Reads/writes the per-game deck files. A file whose embedded `game`
 * field differs from the requested one is returned AS SAVED — never
 * silently dropped or rewritten: the caller surfaces the mismatch and
 * re-validates against the LOADING game's pool (S10: a deck from game A
 * is rejected by B when it carries cards outside B's pool, visibly).
 */
class DeckStore(private val dir: File) {

    fun fileFor(game: String): File = File(dir, "$game.json")

    fun load(game: String): LoadResult {
        val file = fileFor(game)
        if (!file.isFile) return LoadResult.Missing
        return try {
            LoadResult.Loaded(DeckModel.parse(file.readText(Charsets.UTF_8)))
        } catch (e: Exception) {
            LoadResult.Corrupt
        }
    }

    fun save(deck: DeckModel) {
        dir.mkdirs()
        fileFor(deck.game).writeText(deck.encode(), Charsets.UTF_8)
    }

    fun save(game: String, cards: List<Int>) = save(DeckModel(DeckModel.FORMAT, game, cards))

    companion object {
        /** The app-wide deck directory: `<filesDir>/decks`. */
        fun forApp(filesDir: File): DeckStore = DeckStore(File(filesDir, "decks"))
    }
}

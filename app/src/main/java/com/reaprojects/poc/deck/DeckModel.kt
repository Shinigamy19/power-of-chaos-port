package com.reaprojects.poc.deck

import com.reaprojects.poc.engine.MiniJson
import java.io.File

/**
 * One saved player deck (S6 deck editor, S10 cross-game rules, S19):
 * `{"format":2,"game":"yugi","cards":[u16 ids...],"fusion":[u16 ids...]}`
 * persisted at `<filesDir>/decks/<game>.json` — one deck per game.
 *
 * Format 2 (S19.4) adds the separate Fusion Deck the original game keeps
 * (`dlg_textspa.bin` #465 "las cartas de tu Fusion Deck no cuentan de cara
 * al requisito minimo de 40 cartas de tu Deck"). Format 1 files stay
 * readable and decode to an EMPTY fusion deck, so a deck saved before S19
 * keeps working and is upgraded on its next save.
 */
data class DeckModel(
    val format: Int,
    val game: String,
    val cards: List<Int>,
    val fusion: List<Int> = emptyList(),
    /** Side Deck (S11.4): 0..15 cards, any type, swap between duels. */
    val side: List<Int> = emptyList(),
) {

    fun encode(): String = buildString {
        append("""{"format":$format,"game":"$game","cards":""")
        append(ids(cards))
        if (format >= FORMAT) {
            append(""","fusion":""")
            append(ids(fusion))
            append(""","side":""")
            append(ids(side))
        }
        append('}')
    }

    private fun ids(values: List<Int>): String = values.joinToString(",", "[", "]")

    companion object {
        /** Current format: main deck + Fusion Deck. */
        const val FORMAT = 2

        /** Legacy format: main deck only, implicitly an empty Fusion Deck. */
        const val FORMAT_LEGACY = 1

        /** Parses the deck JSON; any malformed or unknown-format payload throws. */
        fun parse(text: String): DeckModel {
            val obj = MiniJson.parse(text) as? Map<*, *>
                ?: throw IllegalArgumentException("deck: root is not an object")
            val format = (obj["format"] as? Number)?.toInt()
                ?: throw IllegalArgumentException("deck: missing numeric 'format'")
            if (format != FORMAT && format != FORMAT_LEGACY) {
                throw IllegalArgumentException("deck: unknown format $format")
            }
            val game = obj["game"] as? String
                ?: throw IllegalArgumentException("deck: missing string 'game'")
            val cards = readIds(obj, "cards", required = true)
            // Format 1 has no fusion block; an explicit empty one is fine too.
            val fusion = readIds(obj, "fusion", required = false)
            val side = readIds(obj, "side", required = false)
            return DeckModel(format, game, cards, fusion, side)
        }

        private fun readIds(obj: Map<*, *>, key: String, required: Boolean): List<Int> {
            val raw = when {
                obj[key] != null -> obj[key] as? List<*>
                    ?: throw IllegalArgumentException("deck: '$key' is not an array")
                required -> throw IllegalArgumentException("deck: missing '$key' array")
                else -> return emptyList()
            }
            return raw.map { value ->
                val id = (value as? Number)?.toInt()
                    ?: throw IllegalArgumentException("deck: non-numeric card id in '$key'")
                if (id < 0 || id > 0xFFFF) {
                    throw IllegalArgumentException("deck: card id out of u16 range: $id")
                }
                id
            }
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

    fun save(game: String, cards: List<Int>, fusion: List<Int> = emptyList(), side: List<Int> = emptyList()) =
        save(DeckModel(DeckModel.FORMAT, game, cards, fusion, side))

    companion object {
        /** The app-wide deck directory: `<filesDir>/decks`. */
        fun forApp(filesDir: File): DeckStore = DeckStore(File(filesDir, "decks"))
    }
}

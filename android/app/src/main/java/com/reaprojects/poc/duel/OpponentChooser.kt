package com.reaprojects.poc.duel

/**
 * How the ORIGINAL raises the difficulty: the AI itself never changes, the
 * opponent's DECK does. The rule was read from the three shipped
 * executables (`Yugi_Pc.exe` 0x437c60, `Kaiba_Pc.exe` 0x438210,
 * `Joey_Pc.exe` 0x44bd1c / 0x446e40) and is reproduced here as data +
 * pure functions; the user never picks a level.
 *
 * State, saved per game after every duel:
 *  - [Progress.last]: 1 = the last duel was won, 2 = it was not (lost or
 *    drawn), 0 = no duel yet;
 *  - [Progress.streak]: how many duels in a row had that same result;
 *  - [Progress.stage]: Joey's stage 1..7 (it moves with the streaks).
 *
 * Yugi and Kaiba choose by the collection percentage (owned / pool, the
 * same figure the card list shows) plus the streak; Joey chooses by stage.
 */
object OpponentChooser {

    data class Progress(val last: Int = 0, val streak: Int = 0, val stage: Int = 1)

    /** A source of `rand() % n`, injectable so the tables are testable. */
    fun interface Dice {
        fun next(bound: Int): Int
    }

    /** What the game keeps after a duel (the original's end-of-duel code). */
    fun afterDuel(game: String, before: Progress, won: Boolean, fullDeck: Boolean): Progress {
        val last = if (won) 1 else 2
        val streak = if (before.last == last) (before.streak + 1).coerceAtMost(255) else 1
        val updated = before.copy(last = last, streak = streak)
        return if (game == "joey") joeyStage(updated, fullDeck) else updated
    }

    /**
     * Joey only: [stage] moves up after enough wins in a row and down after
     * enough losses in a row (thresholds per effective stage). Full Deck
     * shifts the effective stage by two (the original's `stage + 2*flag`).
     */
    private fun joeyStage(p: Progress, fullDeck: Boolean): Progress {
        val flag = if (fullDeck) 1 else 0
        val x = (p.stage + 2 * flag).coerceAtLeast(1)
        if (p.last == 1) {
            val limit = 9 - (if (fullDeck) 0 else 2)
            if (x >= limit) return p
            if (p.streak < JOEY_WIN_STREAK[x]) return p
            return p.copy(stage = x - 2 * flag + 1, streak = 0)
        }
        if (x <= 2 * flag + 1) return p
        if (p.streak < JOEY_LOSS_STREAK[x]) return p
        return p.copy(stage = x - 2 * flag - 1, streak = 0)
    }

    /**
     * File name (without extension, lower case) of the opponent deck.
     *
     * @param percent owned cards of the game's own pool, 0..100
     * @param importedOwned Kaiba: the player owns cards of an earlier game
     *   (selects the `yk_*` deck set)
     */
    fun deckName(
        game: String,
        percent: Int,
        progress: Progress,
        fullDeck: Boolean,
        importedOwned: Boolean,
        dice: Dice,
    ): String = when (game) {
        "kaiba" -> kaiba(percent, progress, importedOwned, dice)
        "joey" -> joey(progress, fullDeck, dice)
        else -> yugi(percent, progress, dice)
    }

    // ------------------------------------------------------------------ Yugi

    private fun yugi(pct: Int, p: Progress, dice: Dice): String {
        fun base() = "cpu0" + (1 + dice.next(4))
        fun kOrKk() = if (dice.next(2) == 0) "cpuk" else "cpukk"
        val last = p.last
        val s = p.streak
        when {
            pct < 45 -> {
                if (last == 2) {
                    if (s < 2) return base()
                    return if (dice.next(2) == 0) "cpujj" else base()
                }
                if (last == 1 && s >= 3) {
                    val n = if (s < 5) 4 else 3
                    return if (dice.next(n) == 0) "cpuk" else base()
                }
                return base()
            }
            pct < 60 -> {
                if (last == 2) {
                    if (s < 2) return base()
                    if (dice.next(3) == 0) return if (dice.next(2) == 0) "cpuj" else "cpujj"
                    return base()
                }
                if (last == 1 && s >= 3) {
                    val n = if (s < 5) 3 else 2
                    if (dice.next(n) == 0) return kOrKk()
                }
                return base()
            }
            pct < 90 -> {
                if (last == 2) {
                    if (s < 3) return base()
                    return if (dice.next(3) == 0) "cpuj" else base()
                }
                if (last == 1 && s >= 2) {
                    val n = if (s < 4) 3 else 2
                    if (dice.next(n) == 0) return kOrKk()
                }
                return base()
            }
            else -> return if (dice.next(3) == 0) kOrKk() else base()
        }
    }

    // ----------------------------------------------------------------- Kaiba

    /** `KAIBA_*` decks (the opponent set 0) in the original's table order. */
    private val KAIBA_SET = listOf(
        "kaiba_j", "kaiba_jj", "kaiba_gensaku", "kaiba_equip", "kaiba_hand", "kaiba_fusion",
        "kaiba_deck", "kaiba_blueeyes", "kaiba_inifu", "kaiba_dragon", "kaiba_k", "kaiba_kk",
        "kaiba_kkk",
    )

    /** `YK_*` decks (set 1, when the player owns earlier-game cards). */
    private val YK_SET = listOf(
        "kaiba_deck", "kaiba_inifu", "yk_bokori", "yk_kongo", "yk_counter", "kaiba_fusion",
        "kaiba_blueeyes", "kaiba_equip", "kaiba_kkk", "kaiba_kk", "yk_k", "yk_kk", "yk_kkk",
    )

    private fun kaiba(pct: Int, p: Progress, imported: Boolean, dice: Dice): String {
        val table = if (imported) YK_SET else KAIBA_SET
        fun at(k: Int) = table[k]
        // The fallback: one of eight decks, uniformly (k = 2..9).
        fun fallback() = at(2 + dice.next(8))
        val last = p.last
        val s = p.streak
        when {
            pct < 40 -> {
                if (last == 2) {
                    if (s < 2) return fallback()
                    return if (dice.next(2) == 0) at(1) else fallback()
                }
                if (last == 1) {
                    if (s >= 6 && dice.next(3) == 0) return at(10)
                    if (s >= 4 && dice.next(4) == 0) return at(10)
                }
                return fallback()
            }
            pct < 65 -> {
                if (last == 2) {
                    if (s < 3) return fallback()
                    return if (dice.next(3) == 0) at(dice.next(2)) else fallback()
                }
                if (last == 1) {
                    if (s >= 6 && dice.next(2) == 0) return at(11 + dice.next(2))
                    if (s >= 4 && dice.next(3) == 0) return at(10 + dice.next(2))
                }
                return fallback()
            }
            pct < 85 -> {
                if (last == 2) {
                    if (s < 3) return fallback()
                    return if (dice.next(3) == 0) at(1) else fallback()
                }
                if (last == 1) {
                    if (s >= 5 && dice.next(2) == 0) return at(11 + dice.next(2))
                    if (s >= 3 && dice.next(3) == 0) return at(11 + dice.next(2))
                }
                return fallback()
            }
            else -> return at(2 + dice.next(if (imported) 11 else 10))
        }
    }

    // ------------------------------------------------------------------ Joey

    /** Deck numbers per stage (1..7): five candidates each (`CPU_nnn`). */
    private val JOEY_CPU = mapOf(
        1 to intArrayOf(0, 1, 2, 3, 4),
        2 to intArrayOf(3, 4, 10, 11, 12),
        3 to intArrayOf(10, 11, 12, 13, 14),
        4 to intArrayOf(13, 14, 15, 20, 21),
        5 to intArrayOf(20, 21, 22, 23, 24),
        6 to intArrayOf(23, 24, 25, 26, 27),
        7 to intArrayOf(25, 26, 27, 28, 29),
    )

    /** Full Deck sets (`FUL_*`) by effective stage 3..9. */
    private val JOEY_FULL = mapOf(
        3 to listOf("0ge1", "0umi", "0val"),
        4 to listOf("1dec", "1red", "1too", "1ins", "1uij", "1umi", "1val"),
        5 to listOf("1fus", "1gam", "1ge1", "1ge2", "1hik", "1mix"),
        6 to listOf("2dec", "2val", "2too", "2ge1", "2hik", "2ins", "2uij"),
        7 to listOf("2fus", "2gam", "2ge2", "2mix", "2red", "2umi"),
        8 to listOf("3all", "3dec", "3yam", "3fus", "3too", "3hnd"),
        9 to listOf("3all", "3dec", "3exo", "3fus", "3grv", "3hnd"),
    )

    private fun joey(p: Progress, fullDeck: Boolean, dice: Dice): String {
        if (fullDeck) {
            val x = (p.stage + 2).coerceIn(3, 9)
            val set = JOEY_FULL.getValue(x)
            return "ful_" + set[dice.next(set.size)]
        }
        val row = JOEY_CPU.getValue(p.stage.coerceIn(1, 7))
        return "cpu_%03d".format(row[dice.next(5)])
    }

    /** Consecutive wins needed to climb, by effective stage (index 1..8). */
    private val JOEY_WIN_STREAK = intArrayOf(0, 3, 4, 5, 5, 5, 6, 6, 7, 0)

    /** Consecutive non-wins needed to drop, by effective stage (index 2..8). */
    private val JOEY_LOSS_STREAK = intArrayOf(0, 0, 3, 4, 4, 4, 4, 3, 2, 2)
}

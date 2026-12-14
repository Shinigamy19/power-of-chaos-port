package com.reaprojects.poc.data

/**
 * Tournament mode: a best-of-3 match, ported from the reference's `record_duel_result`
 * (original 0x437440). Results and [outcome]: 1 player, 2 rival, 3 draw, 0 undecided.
 *
 * Screens put [snapshot] in their saved state, so a match survives Android killing the process.
 */
object Match {
    var game: String? = null
        private set

    /** Current duel, 1..3. */
    var duel = 1
        private set
    val results = IntArray(3)
    var outcome = 0
        private set

    /** The rival keeps one deck for the whole match. */
    var rivalDeck: ByteArray? = null

    fun start(game: String) {
        clear()
        this.game = game
    }

    fun clear() {
        game = null
        duel = 1
        results.fill(0)
        outcome = 0
        rivalDeck = null
    }

    fun isFor(game: String) = this.game == game

    fun snapshot() = intArrayOf(duel, outcome, results[0], results[1], results[2])

    fun restore(game: String, state: IntArray, deck: ByteArray?) {
        if (state.size != 5 || state[0] !in 1..3) return
        start(game)
        duel = state[0]
        outcome = state[1]
        state.copyInto(results, 0, 2, 5)
        rivalDeck = deck
    }

    /** Result of the duel before this one, 0 in the first. */
    val previous: Int get() = if (duel > 1) results[duel - 2] else 0

    /** [winner] as the engine reports it: 0 player, 1 rival, anything else a draw. Repeat calls are ignored. */
    @Synchronized
    fun record(winner: Int) {
        if (results[duel - 1] != 0) return
        results[duel - 1] = when (winner) {
            0 -> 1
            1 -> 2
            else -> 3
        }
        val played = results.take(duel)
        val lead = played.count { it == 1 } - played.count { it == 2 }
        outcome = when {
            lead >= 2 -> 1
            lead <= -2 -> 2
            duel < 3 -> 0
            lead > 0 -> 1
            lead < 0 -> 2
            else -> 3
        }
    }

    fun next() {
        if (outcome == 0 && duel < 3) duel++
    }
}

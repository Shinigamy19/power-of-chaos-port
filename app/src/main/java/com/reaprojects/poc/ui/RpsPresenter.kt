package com.reaprojects.poc.ui

import java.util.Random

/**
 * Rock-paper-scissors first-player flow (S11.6/T11b, T19): the player
 * picks a hand and the AI hand comes from the INJECTED [Random]
 * (JVM-testable).
 *
 * T19 corrected the rule: the RPS WINNER CHOOSES whether to start. The
 * old port hardcoded "winner goes first", so a player win always opened
 * the duel and the original's "1st / 2nd" screen never appeared. [play]
 * therefore only reports WHO won plus the AI's hand (needed for the
 * reveal art); [startingPlayer] maps the winner's choice to the duel
 * parameter. A tie decides nothing and the screen re-prompts.
 */
class RpsPresenter(private val random: Random = Random()) {

    enum class Hand { ROCK, PAPER, SCISSORS }

    sealed class Outcome {
        /**
         * The throw resolved; [playerWon] says who won the RPS, [aiHand]
         * is the opponent's hand for the reveal art.
         */
        data class Decided(val playerWon: Boolean, val aiHand: Hand) : Outcome()

        /** Nobody won this throw: the player re-picks, nothing is decided. */
        object Tie : Outcome()
    }

    /** One throw: draws the AI hand and resolves who won. */
    fun play(player: Hand): Outcome {
        val ai = aiHand()
        if (player == ai) return Outcome.Tie
        return Outcome.Decided(winnerOf(player, ai) == player, ai)
    }

    /**
     * The RPS winner chooses the turn order: first player = 0, second
     * player = 1. The choice belongs to the winner, so a player win lets
     * the screen ask and a loss lets the AI decide.
     */
    fun startingPlayer(chooseFirst: Boolean): Int = if (chooseFirst) 0 else 1

    /** The AI's throw (the only consumer of the injected [Random]). */
    fun aiHand(): Hand = Hand.values()[random.nextInt(Hand.values().size)]

    /** One hand of the pre-RPS intro (T51): gesture + which cut-out frame. */
    data class IntroThrow(val hand: Hand, val frame: Int)

    /**
     * T51 (S19/assumption): the original opens the janken scene with ONE
     * random hand before the three-choice row appears ("la intro sigue
     * mostrando las tres... originalmente se muestra una sola de manera
     * aleatoria", L84/L78). The measured mode-6 branch of the original's
     * janken scene (`+0xac = 6`) fixes the geometry - one hand at x=400,
     * projection scale 7.0 against the row's 5.0 - and a RANDOM bit
     * (`+0xe4 = FUN_00531140() & 1`) choosing between the two throw frames;
     * the gesture itself is random too.
     *
     * What the binary record does NOT fix is how long the intro stays: the
     * duration is adopted from `j_bm.wav` (the janken clip, 6.757 s) per the
     * "audio is the clock" rule (L84/L85). This is an ASSUMPTION, recorded
     * in odd/tasks/janken-intro.md; the screen lets a tap skip it, so a
     * wrong duration never blocks the flow.
     */
    fun intro(): IntroThrow = IntroThrow(
        hand = Hand.values()[random.nextInt(Hand.values().size)],
        frame = 4 + random.nextInt(2),
    )

    private fun winnerOf(a: Hand, b: Hand): Hand = when {
        a == Hand.ROCK && b == Hand.SCISSORS -> a
        a == Hand.SCISSORS && b == Hand.PAPER -> a
        a == Hand.PAPER && b == Hand.ROCK -> a
        else -> b
    }
}

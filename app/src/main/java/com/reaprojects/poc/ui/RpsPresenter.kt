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

    private fun winnerOf(a: Hand, b: Hand): Hand = when {
        a == Hand.ROCK && b == Hand.SCISSORS -> a
        a == Hand.SCISSORS && b == Hand.PAPER -> a
        a == Hand.PAPER && b == Hand.ROCK -> a
        else -> b
    }
}

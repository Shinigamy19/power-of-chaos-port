package com.reaprojects.poc.ui

import java.util.Random

/**
 * Rock-paper-scissors first-player flow (S11.6/T11b): the player picks a
 * hand, the AI hand comes from the INJECTED [Random] (JVM-testable), and
 * the RPS WINNER GOES FIRST - a player win maps to startingPlayer 0 (the
 * player opens the duel), a loss to startingPlayer 1 (the AI opens). A
 * tie decides nothing: the screen keeps asking until a hand wins
 * ("Empate - elige de nuevo", no result screen).
 */
class RpsPresenter(private val random: Random = Random()) {

    enum class Hand { ROCK, PAPER, SCISSORS }

    sealed class Outcome {
        /** The RPS finished; [startingPlayer] is who opens the duel (0/1). */
        data class Decided(val playerWon: Boolean, val startingPlayer: Int) : Outcome()

        /** Nobody won this throw: the player re-picks, nothing is decided. */
        object Tie : Outcome()
    }

    /** One throw: draws the AI hand and resolves the duel-start mapping. */
    fun play(player: Hand): Outcome {
        val ai = aiHand()
        if (player == ai) return Outcome.Tie
        val playerWon = winnerOf(player, ai) == player
        return Outcome.Decided(playerWon, if (playerWon) 0 else 1)
    }

    /** The AI's throw (the only consumer of the injected [Random]). */
    fun aiHand(): Hand = Hand.values()[random.nextInt(Hand.values().size)]

    private fun winnerOf(a: Hand, b: Hand): Hand = when {
        a == Hand.ROCK && b == Hand.SCISSORS -> a
        a == Hand.SCISSORS && b == Hand.PAPER -> a
        a == Hand.PAPER && b == Hand.ROCK -> a
        else -> b
    }
}

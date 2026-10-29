package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.ArrayDeque
import java.util.Random

/**
 * Rock-paper-scissors flow (S11.6/T11b, T19): the AI hand comes from the
 * INJECTED [Random] so every outcome is scriptable on the JVM.
 *
 * T19 corrected the rule. The RPS WINNER CHOOSES the turn order, it does
 * not start automatically: [RpsPresenter.play] only reports who won plus
 * the AI's hand (the reveal art needs it), and
 * [RpsPresenter.startingPlayer] maps the winner's first/second choice to
 * the duel parameter. A tie decides nothing and asks for a re-pick.
 */
class RpsPresenterTest {

    /** Scripted AI: nextInt(bound) pops the given picks (0=rock..2=scissors). */
    private fun scripted(vararg picks: Int) = RpsPresenter(object : Random() {
        val queue = ArrayDeque(picks.toList())
        override fun nextInt(bound: Int): Int = queue.removeFirst()
    })

    @Test
    fun `rock beats scissors - the player wins and reports the AI hand`() {
        val presenter = scripted(2)  // AI: scissors
        val outcome = presenter.play(RpsPresenter.Hand.ROCK)
        assertTrue(outcome is RpsPresenter.Outcome.Decided)
        outcome as RpsPresenter.Outcome.Decided
        assertTrue(outcome.playerWon)
        assertEquals("the reveal art needs the AI's throw", RpsPresenter.Hand.SCISSORS, outcome.aiHand)
    }

    @Test
    fun `paper beats rock - the player wins`() {
        val outcome = scripted(0).play(RpsPresenter.Hand.PAPER) as RpsPresenter.Outcome.Decided
        assertTrue(outcome.playerWon)
        assertEquals(RpsPresenter.Hand.ROCK, outcome.aiHand)
    }

    @Test
    fun `scissors beats paper - the player wins`() {
        val outcome = scripted(1).play(RpsPresenter.Hand.SCISSORS) as RpsPresenter.Outcome.Decided
        assertTrue(outcome.playerWon)
        assertEquals(RpsPresenter.Hand.PAPER, outcome.aiHand)
    }

    @Test
    fun `every losing pairing reports the AI hand that beat the player`() {
        // rock loses to paper, paper loses to scissors, scissors loses to rock.
        val losses = listOf(
            Triple(RpsPresenter.Hand.ROCK, 1, RpsPresenter.Hand.PAPER),
            Triple(RpsPresenter.Hand.PAPER, 2, RpsPresenter.Hand.SCISSORS),
            Triple(RpsPresenter.Hand.SCISSORS, 0, RpsPresenter.Hand.ROCK),
        )
        for ((player, aiPick, aiHand) in losses) {
            val outcome = scripted(aiPick).play(player) as RpsPresenter.Outcome.Decided
            assertFalse("loss must not be reported as a win", outcome.playerWon)
            assertEquals("the reveal must show the AI's actual hand", aiHand, outcome.aiHand)
        }
    }

    @Test
    fun `a tie decides nothing and asks for a re-pick`() {
        for (pick in 0..2) {
            val outcome = scripted(pick).play(RpsPresenter.Hand.values()[pick])
            assertTrue("tie pairing $pick must be a Tie", outcome is RpsPresenter.Outcome.Tie)
        }
    }

    @Test
    fun `the winner's choice maps to the duel starting player`() {
        // T19: choosing "primero" opens the duel, "segundo" gives the turn
        // to the opponent. Both winners use the same mapping - the AI's
        // choice on a player loss is the same call with chooseFirst = true.
        val presenter = scripted()
        assertEquals("choosing first starts the duel", 0, presenter.startingPlayer(chooseFirst = true))
        assertEquals("choosing second lets the opponent open", 1, presenter.startingPlayer(chooseFirst = false))
    }

    @Test
    fun `play reports the winner and the AI hand, never the turn order`() {
        // The pre-T19 bug: a win hardcoded startingPlayer 0 and skipped the
        // original's first/second screen entirely. The decided outcome only
        // carries who won plus the AI's hand for the reveal art; the turn
        // order is the winner's separate choice above.
        val win = scripted(2).play(RpsPresenter.Hand.ROCK) as RpsPresenter.Outcome.Decided
        assertTrue(win.playerWon)
        assertEquals(RpsPresenter.Hand.SCISSORS, win.aiHand)
        val loss = scripted(1).play(RpsPresenter.Hand.ROCK) as RpsPresenter.Outcome.Decided
        assertFalse(loss.playerWon)
        assertEquals(RpsPresenter.Hand.PAPER, loss.aiHand)
    }

    @Test
    fun `scripted sequence tie then loss then win resolves three throws`() {
        val presenter = scripted(0, 1, 1)  // AI: rock, paper, paper
        // 1) rock vs rock -> tie (re-pick, nothing decided).
        assertTrue(presenter.play(RpsPresenter.Hand.ROCK) is RpsPresenter.Outcome.Tie)
        // 2) rock vs paper -> loss: the AI won the RPS, so the AI chooses.
        val loss = presenter.play(RpsPresenter.Hand.ROCK) as RpsPresenter.Outcome.Decided
        assertFalse(loss.playerWon)
        assertEquals(RpsPresenter.Hand.PAPER, loss.aiHand)
        // 3) scissors vs paper -> win: the player chooses.
        val win = presenter.play(RpsPresenter.Hand.SCISSORS) as RpsPresenter.Outcome.Decided
        assertTrue(win.playerWon)
        assertEquals(RpsPresenter.Hand.PAPER, win.aiHand)
    }

    @Test
    fun `the intro throws one random hand with one of the two throw frames`() {
        // T51: the intro consumes exactly two draws - the gesture, then the
        // throw frame (4 or 5, the original's random bit).
        assertEquals(
            RpsPresenter.IntroThrow(RpsPresenter.Hand.PAPER, 4),
            scripted(1, 0).intro(),
        )
        assertEquals(
            RpsPresenter.IntroThrow(RpsPresenter.Hand.SCISSORS, 5),
            scripted(2, 1).intro(),
        )
    }

    @Test
    fun `the intro does not steal the AI throw from play`() {
        val presenter = scripted(0, 1, 2)
        val intro = presenter.intro()
        assertEquals(RpsPresenter.Hand.ROCK, intro.hand)
        assertEquals(5, intro.frame)
        val outcome = presenter.play(RpsPresenter.Hand.ROCK) as RpsPresenter.Outcome.Decided
        assertEquals(RpsPresenter.Hand.SCISSORS, outcome.aiHand)
    }

    @Test
    fun `the default presenter consumes the injected-seed sequence deterministically`() {
        val a = RpsPresenter(Random(42))
        val b = RpsPresenter(Random(42))
        val handsA = List(20) { a.aiHand() }
        val handsB = List(20) { b.aiHand() }
        assertEquals("same seed must reproduce the same AI hands", handsA, handsB)
    }
}

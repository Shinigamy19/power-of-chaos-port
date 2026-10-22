package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.ArrayDeque
import java.util.Random

/**
 * Rock-paper-scissors flow (S11.6/T11b): the AI hand comes from the
 * INJECTED [Random] so every outcome is scriptable on the JVM. The winner
 * of the RPS goes FIRST: a player win maps to startingPlayer 0, a loss to
 * startingPlayer 1, a tie decides nothing and asks for a re-pick.
 */
class RpsPresenterTest {

    /** Scripted AI: nextInt(bound) pops the given picks (0=rock..2=scissors). */
    private fun scripted(vararg picks: Int) = RpsPresenter(object : Random() {
        val queue = ArrayDeque(picks.toList())
        override fun nextInt(bound: Int): Int = queue.removeFirst()
    })

    @Test
    fun `rock beats scissors - the player wins and starts first`() {
        val presenter = scripted(2)  // AI: scissors
        val outcome = presenter.play(RpsPresenter.Hand.ROCK)
        assertTrue(outcome is RpsPresenter.Outcome.Decided)
        outcome as RpsPresenter.Outcome.Decided
        assertTrue(outcome.playerWon)
        assertEquals("the RPS winner goes first", 0, outcome.startingPlayer)
    }

    @Test
    fun `paper beats rock - the player wins and starts first`() {
        val presenter = scripted(0)  // AI: rock
        val outcome = presenter.play(RpsPresenter.Hand.PAPER) as RpsPresenter.Outcome.Decided
        assertTrue(outcome.playerWon)
        assertEquals(0, outcome.startingPlayer)
    }

    @Test
    fun `scissors beats paper - the player wins and starts first`() {
        val presenter = scripted(1)  // AI: paper
        val outcome = presenter.play(RpsPresenter.Hand.SCISSORS) as RpsPresenter.Outcome.Decided
        assertTrue(outcome.playerWon)
        assertEquals(0, outcome.startingPlayer)
    }

    @Test
    fun `every losing pairing gives the start to the opponent`() {
        // rock loses to paper, paper loses to scissors, scissors loses to rock.
        val losses = listOf(
            Triple(RpsPresenter.Hand.ROCK, 1, RpsPresenter.Hand.PAPER),
            Triple(RpsPresenter.Hand.PAPER, 2, RpsPresenter.Hand.SCISSORS),
            Triple(RpsPresenter.Hand.SCISSORS, 0, RpsPresenter.Hand.ROCK),
        )
        for ((player, aiPick, _) in losses) {
            val outcome = scripted(aiPick).play(player) as RpsPresenter.Outcome.Decided
            assertEquals("loss must not be reported as a win", false, outcome.playerWon)
            assertEquals("the AI (RPS loser) starts second of the duel", 1, outcome.startingPlayer)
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
    fun `scripted sequence tie then win then loss decides 0 then 1`() {
        val presenter = scripted(0, 1, 1)  // AI: rock, paper, paper
        // 1) rock vs rock -> tie (re-pick, nothing decided).
        assertTrue(presenter.play(RpsPresenter.Hand.ROCK) is RpsPresenter.Outcome.Tie)
        // 2) rock vs paper -> loss: the AI starts the duel.
        val loss = presenter.play(RpsPresenter.Hand.ROCK) as RpsPresenter.Outcome.Decided
        assertEquals(false, loss.playerWon)
        assertEquals(1, loss.startingPlayer)
        // 3) scissors vs paper -> win: the player starts the duel.
        val win = presenter.play(RpsPresenter.Hand.SCISSORS) as RpsPresenter.Outcome.Decided
        assertTrue(win.playerWon)
        assertEquals(0, win.startingPlayer)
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

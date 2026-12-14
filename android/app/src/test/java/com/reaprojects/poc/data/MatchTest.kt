package com.reaprojects.poc.data

import org.junit.Assert.assertEquals
import org.junit.Test

class MatchTest {

    private fun play(vararg winners: Int): Int {
        Match.start("yugi")
        for (winner in winners) {
            Match.record(winner)
            Match.next()
        }
        return Match.outcome
    }

    @Test
    fun twoWinsDecideTheMatchAtOnce() {
        assertEquals(1, play(0, 0))
        assertEquals(2, play(1, 1))
        assertEquals(2, Match.duel)
    }

    @Test
    fun aSplitGoesToTheThirdDuel() {
        assertEquals(0, play(0, 1))
        assertEquals(3, Match.duel)
        assertEquals(2, Match.previous)
        assertEquals(1, play(0, 1, 0))
    }

    @Test
    fun theThirdDuelDecidesByTheLeadAndCanDraw() {
        assertEquals(1, play(0, 2, 2))
        assertEquals(2, play(2, 1, 2))
        assertEquals(3, play(0, 1, 2))
    }

    @Test
    fun aSnapshotRestoresTheMatch() {
        play(0, 1)
        val saved = Match.snapshot()
        Match.clear()
        Match.restore("yugi", saved, byteArrayOf(7))
        assertEquals(3, Match.duel)
        assertEquals(2, Match.previous)
        assertEquals(0, Match.outcome)
    }

    @Test
    fun aRepeatedReportOfTheSameDuelIsIgnored() {
        Match.start("yugi")
        Match.record(0)
        Match.record(1)
        assertEquals(1, Match.results[0])
        assertEquals(0, Match.outcome)
    }
}

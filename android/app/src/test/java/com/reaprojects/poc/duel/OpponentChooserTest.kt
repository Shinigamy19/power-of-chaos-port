package com.reaprojects.poc.duel

import com.reaprojects.poc.duel.OpponentChooser.Progress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The rules read from the three original executables: the opponent's deck
 * climbs with streaks and collection percentage, never with a user level.
 */
class OpponentChooserTest {

    /** Dice that always answer [value] (clamped into the bound) - to pin one branch. */
    private fun fixed(value: Int) = OpponentChooser.Dice { bound -> value.coerceIn(0, bound - 1) }

    private fun yugi(pct: Int, p: Progress, dice: OpponentChooser.Dice) =
        OpponentChooser.deckName("yugi", pct, p, false, false, dice)

    private fun everyDeck(pct: Int, p: Progress, game: String = "yugi", imported: Boolean = false): Set<String> {
        val seen = mutableSetOf<String>()
        // Walk the dice through every combination of its first few answers.
        for (a in 0 until 12) for (b in 0 until 12) {
            var call = 0
            seen += OpponentChooser.deckName(game, pct, p, false, imported) { bound ->
                val v = if (call++ == 0) a else b
                v % bound
            }
        }
        return seen
    }

    // ------------------------------------------------------------- Yugi

    @Test
    fun `a new player only meets the four base decks`() {
        assertEquals(setOf("cpu01", "cpu02", "cpu03", "cpu04"), everyDeck(10, Progress()))
    }

    @Test
    fun `losing twice in a row at a low percentage can bring the jj deck`() {
        val p = Progress(last = 2, streak = 2)
        assertEquals("cpujj", yugi(10, p, fixed(0)))
        assertEquals("cpu02", yugi(10, p, fixed(1)))
        assertEquals("one loss is not enough", setOf("cpu01", "cpu02", "cpu03", "cpu04"),
            everyDeck(10, Progress(last = 2, streak = 1)))
    }

    @Test
    fun `a win streak of three brings Kaiba's deck at a low percentage`() {
        assertEquals("cpuk", yugi(10, Progress(last = 1, streak = 3), fixed(0)))
        assertTrue("two wins do not", everyDeck(10, Progress(last = 1, streak = 2)).none { it == "cpuk" })
    }

    @Test
    fun `a high percentage meets the strong decks without any streak`() {
        val seen = everyDeck(95, Progress())
        assertTrue("cpuk" in seen && "cpukk" in seen)
        assertEquals("cpuk", yugi(95, Progress(), fixed(0)))
        assertEquals("cpukk", OpponentChooser.deckName("yugi", 95, Progress(), false, false, object : OpponentChooser.Dice {
            var n = 0
            override fun next(bound: Int) = if (n++ == 0) 0 else 1
        }))
    }

    @Test
    fun `the percentage tiers change at 45 60 and 90`() {
        val streak = Progress(last = 1, streak = 3)
        assertEquals("cpuk", yugi(44, streak, fixed(0)))
        assertEquals("cpuk", yugi(45, streak, fixed(0)))
        assertEquals("the 60 tier keeps Kaiba reachable", "cpuk", yugi(60, streak, fixed(0)))
    }

    // ------------------------------------------------------------ progress

    @Test
    fun `the streak counts duels with the same result and restarts when it changes`() {
        var p = Progress()
        p = OpponentChooser.afterDuel("yugi", p, won = true, fullDeck = false)
        assertEquals(Progress(last = 1, streak = 1), p)
        p = OpponentChooser.afterDuel("yugi", p, won = true, fullDeck = false)
        assertEquals(2, p.streak)
        p = OpponentChooser.afterDuel("yugi", p, won = false, fullDeck = false)
        assertEquals(Progress(last = 2, streak = 1), p)
        p = OpponentChooser.afterDuel("yugi", p, won = false, fullDeck = false)
        assertEquals(2, p.streak)
    }

    @Test
    fun `the streak stops at 255`() {
        val p = OpponentChooser.afterDuel("yugi", Progress(last = 1, streak = 255), true, false)
        assertEquals(255, p.streak)
    }

    // ------------------------------------------------------------- Kaiba

    @Test
    fun `kaiba has two deck sets and picks the yk set only with imported cards`() {
        val own = everyDeck(10, Progress(), "kaiba", imported = false)
        val imported = everyDeck(10, Progress(), "kaiba", imported = true)
        assertTrue(own.all { it.startsWith("kaiba_") })
        assertTrue(imported.any { it.startsWith("yk_") })
    }

    @Test
    fun `kaiba at a high percentage can reach every deck of its set`() {
        val seen = mutableSetOf<String>()
        for (k in 0 until 10) seen += OpponentChooser.deckName("kaiba", 90, Progress(), false, false, fixed(k))
        assertEquals(10, seen.size)
        assertTrue("kaiba_kk" in seen)
    }

    @Test
    fun `kaiba after a long win streak can bring the k deck`() {
        assertEquals("kaiba_k", OpponentChooser.deckName("kaiba", 10, Progress(last = 1, streak = 6), false, false, fixed(0)))
    }

    // -------------------------------------------------------------- Joey

    @Test
    fun `joey starts on stage 1 with the five easiest decks`() {
        val seen = (0 until 5).map { OpponentChooser.deckName("joey", 0, Progress(), false, false, fixed(it)) }.toSet()
        assertEquals(setOf("cpu_000", "cpu_001", "cpu_002", "cpu_003", "cpu_004"), seen)
    }

    @Test
    fun `joey climbs after three wins in a row on stage 1`() {
        var p = Progress()
        repeat(2) { p = OpponentChooser.afterDuel("joey", p, true, false) }
        assertEquals(1, p.stage)
        p = OpponentChooser.afterDuel("joey", p, true, false)
        assertEquals(Progress(last = 1, streak = 0, stage = 2), p)
    }

    @Test
    fun `joey drops after enough losses but never below stage 1`() {
        var p = Progress(last = 2, streak = 0, stage = 2)
        repeat(3) { p = OpponentChooser.afterDuel("joey", p, false, false) }
        assertEquals(1, p.stage)
        repeat(10) { p = OpponentChooser.afterDuel("joey", p, false, false) }
        assertEquals(1, p.stage)
    }

    @Test
    fun `joey stops at stage 7`() {
        var p = Progress(stage = 7)
        repeat(20) { p = OpponentChooser.afterDuel("joey", p, true, false) }
        assertEquals(7, p.stage)
    }

    @Test
    fun `joey stage seven draws from the hardest cpu decks`() {
        val seen = (0 until 5).map { OpponentChooser.deckName("joey", 0, Progress(stage = 7), false, false, fixed(it)) }.toSet()
        assertEquals(setOf("cpu_025", "cpu_026", "cpu_027", "cpu_028", "cpu_029"), seen)
    }

    @Test
    fun `joey full deck uses the ful decks shifted by two stages`() {
        val first = OpponentChooser.deckName("joey", 0, Progress(stage = 1), true, false, fixed(0))
        assertEquals("stage 1 + 2 = effective stage 3", "ful_0ge1", first)
        assertEquals("ful_3all", OpponentChooser.deckName("joey", 0, Progress(stage = 6), true, false, fixed(0)))
    }
}

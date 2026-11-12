package com.reaprojects.poc.data

import com.reaprojects.poc.duel.OpponentChooser.Progress
import org.junit.Assert.assertEquals
import org.junit.Test

class OpponentProgressStoreTest {

    private val ints = mutableMapOf<String, Int>()
    private val store = OpponentProgressStore({ ints[it] }, { k, v -> ints[k] = v })

    @Test
    fun `a fresh game starts with no history on stage 1`() {
        assertEquals(Progress(0, 0, 1), store.load("yugi"))
    }

    @Test
    fun `recording duels accumulates the streak and persists it per game`() {
        store.record("yugi", won = true, fullDeck = false)
        store.record("yugi", won = true, fullDeck = false)
        assertEquals(Progress(1, 2, 1), store.load("yugi"))
        assertEquals("other games are untouched", Progress(0, 0, 1), store.load("kaiba"))
    }

    @Test
    fun `joey's stage is saved when it moves`() {
        repeat(3) { store.record("joey", won = true, fullDeck = false) }
        assertEquals(2, store.load("joey").stage)
    }

    @Test
    fun `hostile saved values are clamped`() {
        ints["last_yugi"] = 9
        ints["streak_yugi"] = 999
        ints["stage_yugi"] = 0
        assertEquals(Progress(2, 255, 1), store.load("yugi"))
    }
}

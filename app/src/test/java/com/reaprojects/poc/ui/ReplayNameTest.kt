package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class ReplayNameTest {

    @Test
    fun `keeps the name inside the replay_star pattern the list reads`() {
        assertEquals("replay_Exodia.txt", ReplayName.fileName("Exodia", "20260101_000000"))
        assertEquals("replay_Mi_duelo_1.txt", ReplayName.fileName("  Mi duelo 1 ", "x"))
    }

    @Test
    fun `strips characters a file name cannot hold and caps the length`() {
        assertEquals("replay_ab.txt", ReplayName.fileName("a/b" + '\\' + ":*?<>|", "x"))
        assertEquals(ReplayName.MAX_LENGTH, ReplayName.clean("x".repeat(80)).length)
    }

    @Test
    fun `a blank name falls back to the stamp`() {
        assertEquals("replay_20260101_000000.txt", ReplayName.fileName("   ", "20260101_000000"))
    }

    @Test
    fun `a taken name gets a numeric suffix and the label drops the pattern`() {
        val taken = setOf("replay_Exodia.txt", "replay_Exodia_2.txt")
        assertEquals("replay_Exodia_3.txt", ReplayName.unique(taken, "replay_Exodia.txt"))
        assertEquals("replay_Otro.txt", ReplayName.unique(taken, "replay_Otro.txt"))
        assertEquals("Mi duelo", ReplayName.label("replay_Mi_duelo.txt"))
    }
}

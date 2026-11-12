package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class VictoryArtTest {

    @Test
    fun `a win shows the win screen with one of the CPU's lose lines`() {
        assertEquals("bust_up/win/win04#", VictoryArt.background(0))
        assertEquals("bust_up/win/win03s", VictoryArt.letter(0))
        assertEquals("bust_up/win/lose_f02#s", VictoryArt.bubble(0, 2))
    }

    @Test
    fun `a loss shows the lose screen with one of the CPU's win lines`() {
        assertEquals("bust_up/win/lose04#", VictoryArt.background(1))
        assertEquals("bust_up/win/lose03s", VictoryArt.letter(1))
        assertEquals("bust_up/win/win_f00#s", VictoryArt.bubble(1, 0))
        assertEquals(3, VictoryArt.bubbleCount(1))
    }

    @Test
    fun `a draw has a single line and picks are clamped`() {
        assertEquals("bust_up/win/draw04#", VictoryArt.background(-1))
        assertEquals(1, VictoryArt.bubbleCount(-1))
        assertEquals("bust_up/win/draw_f00#s", VictoryArt.bubble(-1, 2))
        assertEquals("bust_up/win/lose_f02#s", VictoryArt.bubble(0, 9))
    }
}

package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * S21.9/T80: the janken audio mapping. The clips ship in the pack
 * (`audio/<game>/<lang>/stream/j_*.wav`); the port played none before, so
 * this pins which file each moment uses.
 */
class JankenSoundTest {

    @Test
    fun `the pick cue is the measured j_get clip`() {
        assertEquals("stream/j_get.wav", JankenSound.PICK)
    }

    @Test
    fun `the background loop is j_bm`() {
        assertEquals("stream/j_bm.wav", JankenSound.BGM)
    }

    @Test
    fun `the reveal picks the win or lose clip by outcome`() {
        assertEquals("stream/j_win.wav", JankenSound.outcome(won = true))
        assertEquals("stream/j_lose.wav", JankenSound.outcome(won = false))
    }
}

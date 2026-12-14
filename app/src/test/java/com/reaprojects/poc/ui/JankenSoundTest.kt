package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** The janken audio follows `janken_scene.gd`: a looping track, cursor on a pick, decide on the result. */
class JankenSoundTest {

    @Test
    fun `the pick asks for cursor and the result for decide`() {
        assertEquals("internal/cursor.wav", JankenSound.PICK)
        assertEquals("internal/decide.wav", JankenSound.DECIDE)
    }

    @Test
    fun `the background loop is install for Yugi and m_jyank for the others`() {
        assertEquals("stream/install.wav", JankenSound.bgm("yugi"))
        assertEquals("stream/m_jyank.wav", JankenSound.bgm("kaiba"))
        assertEquals("stream/m_jyank.wav", JankenSound.bgm("joey"))
    }
}

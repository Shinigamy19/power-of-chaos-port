package com.reaprojects.poc.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class SoundBankOggTest {
    private fun bank(vararg files: String): SoundBank {
        val root = Files.createTempDirectory("bank").toFile()
        for (name in files) File(root, "spanish/$name").apply { parentFile.mkdirs() }.writeText("x")
        return SoundBank(root, "kaiba")
    }

    @Test
    fun `a compacted pack resolves a wav cue to its ogg`() {
        val bank = bank("stream/m_duel1.ogg", "internal/ka05.wav")
        assertEquals("m_duel1.ogg", bank.cue("stream/m_duel1.wav")!!.name)
        assertEquals("ka05.wav", bank.cue("internal/ka05.wav")!!.name)
        assertNull(bank.cue("internal/missing.wav"))
    }

    @Test
    fun `an ogg line keeps the gain and the speaker queue of its wav name`() {
        val bank = bank("internal/ka05.ogg")
        val file = bank.cue("internal/ka05.wav")!!
        assertTrue(bank.isSpeech(file))
        assertEquals(bank.gain(File(file.parentFile, "ka05.wav")), bank.gain(file), 0f)
    }
}

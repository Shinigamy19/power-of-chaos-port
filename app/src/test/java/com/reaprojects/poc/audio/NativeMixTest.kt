package com.reaprojects.poc.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeMixTest {

    @Test
    fun anUnlistedSoundPlaysAtFullLevel() {
        assertEquals(1.0f, nativeGain("yugi", "damage.wav"), 0.0001f)
    }

    @Test
    fun theTableVolumeIsADirectSoundAttenuationPerGame() {
        // joey decide.wav = 116 -> -867 hundredths of dB
        assertEquals(0.3688f, nativeGain("joey", "decide.wav"), 0.001f)
        assertTrue(nativeGain("yugi", "decide.wav") > nativeGain("joey", "decide.wav"))
    }

    @Test
    fun onlyKaibaSpeechQueues() {
        assertTrue(isQueuedSpeech("kaiba", "ka07.wav"))
        assertFalse(isQueuedSpeech("yugi", "yugi_07.wav"))
        assertFalse(isQueuedSpeech("kaiba", "damage.wav"))
    }
}

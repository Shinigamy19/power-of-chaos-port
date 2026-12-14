package com.reaprojects.poc.audio

import kotlin.math.pow

/** Simultaneous sound effect buffers of the original. */
const val SFX_CHANNELS = 6

/**
 * The original's mixer (0x5841d0/0x584c20): a sound plays at its table volume (0..127),
 * converted to DirectSound hundredths of dB as v * 10000 / 127 - 10000.
 */
fun nativeGain(game: String, fileName: String): Float {
    val volume = NATIVE_VOLUMES[game]?.get(fileName.lowercase()) ?: 127
    return 10f.pow((volume * 10000 / 127 - 10000) / 2000f)
}

/** Kaiba's lines (`ka01.wav`..) share one speaker: they queue instead of overlapping. */
fun isQueuedSpeech(game: String, fileName: String): Boolean =
    game == "kaiba" && Regex("ka\\d\\d\\.wav").matches(fileName.lowercase())

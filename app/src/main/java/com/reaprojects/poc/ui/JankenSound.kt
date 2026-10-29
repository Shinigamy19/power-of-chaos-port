package com.reaprojects.poc.ui

/**
 * S21.9/T80: the janken screen's audio. The clips ship in the pack under
 * `audio/<game>/<lang>/stream/` (measured: `j_bm.wav` background, `j_get.wav`
 * on the pick, `j_win.wav`/`j_lose.wav` on the reveal). The port played NO
 * janken audio before this.
 *
 * Paths are mapping-relative so [com.reaprojects.poc.audio.SoundBank] resolves
 * them inside the loaded language directory.
 */
object JankenSound {

    /** Background loop for the pick screen. */
    const val BGM = "stream/j_bm.wav"

    /** The hand-pick confirmation cue. */
    const val PICK = "stream/j_get.wav"

    /** The player won the janken. */
    const val WIN = "stream/j_win.wav"

    /** The player lost the janken. */
    const val LOSE = "stream/j_lose.wav"

    /** The reveal cue for [won]. */
    fun outcome(won: Boolean): String = if (won) WIN else LOSE
}

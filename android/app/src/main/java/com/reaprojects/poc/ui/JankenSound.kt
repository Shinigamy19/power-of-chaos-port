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

    /** `janken_scene.gd`: Yugi plays `install`, Kaiba and Joey `m_jyank`. */
    fun bgm(game: String): String = if (game == "yugi") "stream/install.wav" else "stream/m_jyank.wav"

    /** Picking a hand asks for cursor.wav (0x10000000). */
    const val PICK = "internal/cursor.wav"

    /** Confirming the result asks for decide.wav (0x10000001). */
    const val DECIDE = "internal/decide.wav"
}

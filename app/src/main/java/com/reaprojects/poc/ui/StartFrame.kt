package com.reaprojects.poc.ui

/**
 * T25 (S12.3): geometry of the original's PRE-DUEL bust-up scene - the
 * opponent's speech shown before the rock-paper-scissors screen.
 *
 * Every rect comes VERBATIM from each game's own CP932 scene script
 * `<pack>/chrome/<y|k|j>/bust_up/start.txt`, whose header documents the
 * coordinate format (`座標値を3桁ずつ表記` = "coordinates in 3-digit
 * groups", XXXYYY) and whose comments name the layers
 * (`背景`=bg, `背景2`=bg2, `遊戯`=bust, `目中/目大`=eyes half/open,
 * `口中/口大`=mouth half/open, `セリフ`=serifu/dialogue line):
 *
 * - yugi:  bust `start_2#` @209040 (591x560, bottom-right frame anchored),
 *   eyes @277254 / @277238 (the open frame is taller and sits 16 px
 *   higher - the frame carries its own coords), mouth @325302 both,
 *   serifu rows WITHOUT coords -> the 521x264 bubble canvas itself is
 *   the position (0,0): bust right, bubble left.
 * - kaiba: bust `start_2#` @061041 (739x559, same anchoring), eyes
 *   @455170, mouth @492222, serifu without coords (same rule), ready
 *   font `start_font` @000474; its bg2 slot maps to `dummy#.bmp` = the
 *   game's own placeholder, skipped like `null.bmp`.
 * - joey:  shadow `kage` @000047, bust `reaction16` @000000 (672x600 on
 *   the LEFT), mouth @206208, serifu @320022 (480x283 -> x320..800:
 *   bubble on the RIGHT because Joey's bust is left); joey's script
 *   maps the eye slots to `null.bmp` -> no eye frames.
 *
 * L67: eye/mouth coords are offsets FROM THE BUST ORIGIN, not absolute
 * frame position (measured on both arts; device showed them floating on
 * the bubble otherwise). Joey's bust sits at (0,0), so its offsets are
 * numerically identical to absolute coords - that is why the early
 * absolute reading looked right for joey.
 *
 * Language: the scripts' `#?` / `_?` wildcards resolve to the Spanish
 * build (`#s` / `_s`), the same rule the RPS header follows (L43).
 *
 * Layer order = script order: bg, bg2, bust, eyes, mouth, serifu
 * (+ kaiba's ready font last). Measured matte keys (PIL): busts and
 * bubbles are chroma green - exact `#00FF00` for yugi/kaiba and every
 * bubble, palette green `(0,255,6)` for Joey's bust; the face parts are
 * baked on their own background (no key).
 *
 * Pure Kotlin on purpose: JVM-tested, no Android deps.
 */
object StartFrame {

    /** One scene layer: pack-relative, EXTENSION-LESS chrome path + frame rect. */
    data class Layer(val path: String, val rect: FrameRect)

    /** Dialogue lines per scene (start_3a/b/c - stato_01/02/03). */
    const val LINE_COUNT = 3

    /** Speak-to-next line index, or null when the scene must hand off to the RPS. */
    fun nextLine(current: Int): Int? =
        if (current + 1 < LINE_COUNT) current + 1 else null

    private fun layer(path: String, x: Float, y: Float, w: Float, h: Float) =
        Layer(path, FrameRect(x, y, x + w, y + h))

    fun bg(game: String): Layer = when (game) {
        "kaiba" -> layer("bust_up/kaiba_bu/start_0#", 0f, 0f, 800f, 600f)
        "joey" -> layer("bust_up/start/statobg_s", 0f, 0f, 800f, 600f)
        else -> layer("bust_up/yugi_bu/start_0#", 0f, 0f, 800f, 600f)
    }

    /** Second background layer; null when the script maps a placeholder (kaiba `dummy#`). */
    fun bg2(game: String): Layer? = when (game) {
        "yugi" -> layer("bust_up/yugi_bu/start_1", 0f, 0f, 800f, 600f)
        "joey" -> layer("bust_up/start/kage", 4f, 7f, 684f, 553f)
        else -> null
    }

    fun bust(game: String): Layer = when (game) {
        "kaiba" -> layer("bust_up/kaiba_bu/start_2#", 61f, 41f, 739f, 559f)
        "joey" -> layer("bust_up/start/reaction16", 0f, 0f, 672f, 600f)
        else -> layer("bust_up/yugi_bu/start_2#", 209f, 40f, 591f, 560f)
    }

    /** Measured matte key of [bust]: exact `#00FF00` except Joey's palette green. */
    fun bustKey(game: String): Int =
        if (game == "joey") 0x00FF06 else 0x00FF00

    /** Cycled talking-eye frames (empty for joey: the script maps `null.bmp`). */
    /** Cycled talking-eye frames (empty for joey: the script maps `null.bmp`). */
    fun eyes(game: String): List<Layer> = when (game) {
        "yugi" -> bustRelative("yugi",
            layer("bust_up/yugi_bu/kaisi_00_1", 277f, 254f, 136f, 32f),
            layer("bust_up/yugi_bu/kaisi_00_2", 277f, 238f, 144f, 48f),
        )
        "kaiba" -> bustRelative("kaiba",
            layer("bust_up/kaiba_bu/start_me01", 455f, 170f, 114f, 32f),
            layer("bust_up/kaiba_bu/start_me02", 455f, 170f, 114f, 32f),
        )
        else -> emptyList()
    }

    /** Cycled talking-mouth frames (every game ships two). */
    fun mouth(game: String): List<Layer> = when (game) {
        "yugi" -> bustRelative("yugi",
            layer("bust_up/yugi_bu/kaisi_00_4", 325f, 302f, 40f, 32f),
            layer("bust_up/yugi_bu/kaisi_00_5", 325f, 302f, 40f, 40f),
        )
        "kaiba" -> bustRelative("kaiba",
            layer("bust_up/kaiba_bu/start_kuchi01", 492f, 222f, 42f, 27f),
            layer("bust_up/kaiba_bu/start_kuchi02", 492f, 222f, 42f, 27f),
        )
        else -> listOf(
            layer("bust_up/start/reaction16_kuti1", 206f, 208f, 94f, 92f),
            layer("bust_up/start/reaction16_kuti2", 206f, 208f, 94f, 92f),
        )
    }

    /** Dialogue bubble [line] (0-based); green-keyed speech on a matte. */
    fun bubble(game: String, line: Int): Layer {
        val i = line.coerceIn(0, LINE_COUNT - 1)
        val slot = ('a' + i).toChar()
        return when (game) {
            "kaiba" -> layer("bust_up/kaiba_bu/start_3$slot#s", 0f, 0f, 521f, 264f)
            "joey" -> layer("bust_up/start/stato_s_0${i + 1}", 320f, 22f, 480f, 283f)
            else -> layer("bust_up/yugi_bu/start_3$slot#s", 0f, 0f, 521f, 264f)
        }
    }

    /**
     * L67: the eye/mouth coords in the scripts are offsets FROM THE BUST
     * layer's origin, NOT absolute frame position - drawing them
     * absolute floats the reaction pieces over the bubble (device
     * regression, user L66 report "los ojos flotaban"). Measured in art
     * space: yugi's closed-eye lash line in `start_2#.bmp` sits at local
     * (280..403, ~272..284); the open-eye strip placed at bust+(277,254)
     * covers local (277..421, 254..302) exactly; kaiba's blue eyes sit at
     * local (450..565, 178..195) and (455,170)+bust covers local
     * (455..569, 170..202). Joey's bust is placed at (0,0), which is why
     * its piece already aligned before this correction.
     */
    private fun bustRelative(game: String, vararg frames: Layer): List<Layer> {
        val b = bust(game)
        return frames.map { frame ->
            val r = frame.rect
            Layer(
                frame.path,
                FrameRect(
                    b.rect.left + r.left,
                    b.rect.top + r.top,
                    b.rect.left + r.right,
                    b.rect.top + r.bottom,
                ),
            )
        }
    }

    /** Kaiba's ready banner (`準備完了`, @000474); null for the other games. */
    fun ready(game: String): Layer? =
        if (game == "kaiba") layer("bust_up/kaiba_bu/start_font", 0f, 474f, 360f, 126f) else null
}

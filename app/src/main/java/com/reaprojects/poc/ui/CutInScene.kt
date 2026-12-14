package com.reaprojects.poc.ui

/**
 * T33 (S13.2): layered cut-in composition, ported from the ORIGINAL
 * scene scripts (`chrome/<c>/bust_up/` scene `.txt` files, CP932,
 * coordinate format `XXXYYY` = 3-digit x + 3-digit y in 800x600 frame
 * pixels).
 *
 * The original renders a cut-in as an ordered stack of positioned
 * bitmap layers (band/body/text/eyes/mouth/sparkles), not a single
 * bust. The port's pre-T33 overlay slid ONE bitmap in from the right
 * (and, for yugi's summon, that bitmap was `shoukan_1s` - the
 * "¡¡Convocar!!" TEXT layer, not a character bust).
 *
 * Layer transparency keys were sampled from the shipped files:
 * - [Key.GREEN]: pure `#00FF00` matte (yugi summon overlays),
 * - [Key.FLOOD]: border-connected near-black matte (reaction mains -
 *   their corners sit at <= 30 per channel with slight dithering, so an
 *   exact-match key fails and the flood key separates them cleanly),
 * - [Key.PLAIN]: no key. Summon's blue band and the "¡¡Convocar!!" PNG
 *   (real alpha), and the reaction overlay frames (mouth/eye/sparkle),
 *   which are era-style dirty-rect replacement crops: opaque pixels
 *   that overwrite the base art at their exact coordinates.
 */
data class CutInLayer(
    /** Path under `chrome/<c>/` (the caller's loader resolves packs). */
    val artPath: String,
    /** Blink partner (mouth/eyes alternate frames); null = static. */
    val altPath: String? = null,
    /** Native frame-x of the layer's top-left (measured, 800x600). */
    val x: Int,
    /** Native frame-y of the layer's top-left (measured, 800x600). */
    val y: Int,
    val keyed: Key = Key.PLAIN,
    /** Script animation (reference `animation_index`); the overlay drives it per 30 Hz tick. */
    val anim: PortraitAnimation.Group? = null,
) {
    enum class Key { GREEN, FLOOD, PLAIN }
}

/** One composed cut-in: an identity key plus its ordered layer stack. */
data class CutInScene(
    val key: String,
    val primaryPath: String,
    val layers: List<CutInLayer>,
)

/**
 * T33: scene builders per game, transcribed from the scene scripts.
 *
 * yugi ships the full composition set (verified against the demo
 * captures `q005/s107` (d2/o3 faces), `s031/k011` (o1 eyes band),
 * `k141` (o4 center burst), `s095..s098` (summon stack)). kaiba and
 * joey ship many reaction scenes too, but their overlay frames are
 * card-specific crops that are not yet composed per scene; they keep
 * the T11f single-bust path (documented fallback, scene = null).
 */
object CutInScenes {

    /**
     * yugi summon stack (summon.txt coords). [speechPath] is the one
     * speech line shown for this summon (see [summonSpeech]).
     */
    fun summon(game: String, speechPath: String = SUMMON_GENERIC_LINES[0]): CutInScene? = when (game) {
        "yugi" -> CutInScene(
            key = "yugi/shoukan",
            primaryPath = "bust_up/shoukan/shoukan_o1#",
            layers = listOf(
                CutInLayer("bust_up/shoukan/shoukan_0#", null, 0, 206, CutInLayer.Key.PLAIN),
                CutInLayer("bust_up/shoukan/shoukan_o1#", null, 56, 42, CutInLayer.Key.GREEN),
                CutInLayer("bust_up/shoukan/shoukan_1s", null, 53, 246, CutInLayer.Key.PLAIN),
                CutInLayer("bust_up/shoukan/shoukan_o2", "bust_up/shoukan/shoukan_o3", 120, 198, CutInLayer.Key.GREEN),
                CutInLayer("bust_up/shoukan/shoukan_o4", "bust_up/shoukan/shoukan_o5", 160, 248, CutInLayer.Key.GREEN),
                CutInLayer(speechPath, null, 354, 30, CutInLayer.Key.GREEN),
            ),
        )
        else -> null
    }

    /**
     * T118: summon.txt lists five separate speech lines (each tagged
     * セリフ), not a blink pair: 6a1..6a3 are generic ("Por suerte, tengo
     * esta carta.", "¡Sí! ¡Esta es la carta que estaba esperando!", "Con
     * esta carta, ¡no puedo perder!"), 6b1 says two monsters are offered
     * as tribute and 6b2 says one. The tribute lines follow the tribute
     * count; the generic ones cycle by [genericIndex] (the original's
     * pick rule is unobservable, documented inference like [reaction]).
     */
    fun summonSpeech(tributes: Int, genericIndex: Int): String = when {
        tributes >= 2 -> "bust_up/shoukan/shoukan_6b1#s"
        tributes == 1 -> "bust_up/shoukan/shoukan_6b2#s"
        else -> SUMMON_GENERIC_LINES[genericIndex % SUMMON_GENERIC_LINES.size]
    }

    private val SUMMON_GENERIC_LINES = listOf(
        "bust_up/shoukan/shoukan_6a1#s",
        "bust_up/shoukan/shoukan_6a2#s",
        "bust_up/shoukan/shoukan_6a3#s",
    )

    /**
     * Reaction scene for [side] (0 = the player's seat reacts), cycling
     * [index] through the side's pool. The original picks among its pool
     * by an unobservable rule; the port cycles deterministically so every
     * scene appears (documented inference).
     */
    fun reaction(game: String, side: Int, index: Int): CutInScene? = when (game) {
        "yugi" -> if (side == 0) dPool[index % dPool.size] else oPool[index % oPool.size]
        else -> null
    }

    /**
     * The `activate.txt` scene (`bust_up/gofu/`), raised by the rival's activation of card 347
     * (Swords of Revealing Light, exe handler 0x401ca0 -> ctor 0x40f500). Layers and positions are the
     * script's (background at 0,0; eyes 176,240 / 240,193; mouth 244,280; two plates 85,349 and
     * 213,474; speech bubble 372,0). The transparency key of each layer is NOT read from the exe:
     * the background is plain and the rest use the green key like the summon scene (assumption).
     */
    fun activate(game: String): CutInScene? = when (game) {
        "yugi" -> CutInScene(
            key = "yugi/gofu",
            primaryPath = "bust_up/gofu/gofu_#00",
            layers = listOf(
                CutInLayer("bust_up/gofu/gofu_#00", null, 0, 0, CutInLayer.Key.PLAIN),
                CutInLayer("bust_up/gofu/eye_l_0", "bust_up/gofu/eye_l_1", 176, 240, CutInLayer.Key.GREEN),
                CutInLayer("bust_up/gofu/eye_r_0", "bust_up/gofu/eye_r_1", 240, 193, CutInLayer.Key.GREEN),
                CutInLayer("bust_up/gofu/m_0", "bust_up/gofu/m_1", 244, 280, CutInLayer.Key.GREEN),
                CutInLayer("bust_up/gofu/gofu_#s01", null, 85, 349, CutInLayer.Key.GREEN),
                CutInLayer("bust_up/gofu/gofu_#s02", null, 213, 474, CutInLayer.Key.GREEN),
                CutInLayer("bust_up/gofu/fuki_1a#s", "bust_up/gofu/fuki_1b#s", 372, 0, CutInLayer.Key.GREEN),
            ),
        )
        else -> null
    }

    /** The o-series scene at [poolIndex] (0 = o1 ... 3 = o4): the rival's reactions to the human's plays. */
    fun opponentReactionAt(game: String, poolIndex: Int): CutInScene? = when (game) {
        "yugi" -> oPool[poolIndex.coerceIn(0, oPool.size - 1)]
        else -> null
    }

    /** The d-series scene at [poolIndex] (0 = d1, 1 = d2, 2 = d3), picked by the damage rules. */
    fun damageReactionAt(game: String, poolIndex: Int): CutInScene? = when (game) {
        "yugi" -> dPool[poolIndex.coerceIn(0, dPool.size - 1)]
        else -> null
    }

    // yugi reaction_d*.txt: the player's own damage reactions.
    private val dPool = listOf(
        CutInScene(
            key = "yugi/reaction_d1",
            primaryPath = "bust_up/reaction/yugi_d1_1",
            layers = listOf(
                CutInLayer("bust_up/reaction/yugi_d1_1", null, 0, 100, CutInLayer.Key.FLOOD),
                CutInLayer("bust_up/reaction/yugi_d1_l2", "bust_up/reaction/yugi_d1_l3", 372, 115),
                CutInLayer("bust_up/reaction/yugi_d1_r2", "bust_up/reaction/yugi_d1_r3", 534, 146),
            ),
        ),
        CutInScene(
            key = "yugi/reaction_d2",
            primaryPath = "bust_up/reaction/yugi_d2_1",
            layers = listOf(
                CutInLayer("bust_up/reaction/yugi_d2_1", null, 250, 0, CutInLayer.Key.FLOOD),
                CutInLayer("bust_up/reaction/yugi_d2_m2", "bust_up/reaction/yugi_d2_m3", 174, 211),
                CutInLayer("bust_up/reaction/yugi_d2_k2", "bust_up/reaction/yugi_d2_k3", 167, 323),
            ),
        ),
        CutInScene(
            key = "yugi/reaction_d3",
            primaryPath = "bust_up/reaction/yugi_d3_1",
            layers = listOf(
                CutInLayer("bust_up/reaction/yugi_d3_1", null, 600, 0, CutInLayer.Key.FLOOD),
                CutInLayer("bust_up/reaction/yugi_d3_m2", "bust_up/reaction/yugi_d3_m3", 51, 240),
            ),
        ),
    )

    // yugi reaction_o*.txt: the opponent's damage reactions.
    private val oPool = listOf(
        CutInScene(
            key = "yugi/reaction_o1",
            primaryPath = "bust_up/reaction/yugi_o1_1",
            layers = listOf(
                CutInLayer("bust_up/reaction/yugi_o1_1", null, 0, 100, CutInLayer.Key.FLOOD),
                CutInLayer("bust_up/reaction/yugi_o1_l2", "bust_up/reaction/yugi_o1_l3", 389, 117),
                CutInLayer("bust_up/reaction/yugi_o1_r2", "bust_up/reaction/yugi_o1_r3", 571, 91),
            ),
        ),
        CutInScene(
            key = "yugi/reaction_o2",
            primaryPath = "bust_up/reaction/yugi_o2_1",
            layers = listOf(
                CutInLayer("bust_up/reaction/yugi_o2_1", null, 400, 0, CutInLayer.Key.FLOOD),
                CutInLayer("bust_up/reaction/yugi_o2_m2", "bust_up/reaction/yugi_o2_m3", 31, 311),
            ),
        ),
        CutInScene(
            key = "yugi/reaction_o3",
            primaryPath = "bust_up/reaction/yugi_o3_1",
            layers = listOf(
                CutInLayer("bust_up/reaction/yugi_o3_1", null, 230, 0, CutInLayer.Key.FLOOD),
                CutInLayer("bust_up/reaction/yugi_o3_m2", "bust_up/reaction/yugi_o3_m3", 41, 189),
            ),
        ),
        CutInScene(
            key = "yugi/reaction_o4",
            primaryPath = "bust_up/reaction/yugi_o4_1",
            layers = listOf(
                CutInLayer("bust_up/reaction/yugi_o4_1", null, 0, 16, CutInLayer.Key.FLOOD),
                CutInLayer("bust_up/reaction/yugi_o4_m2", "bust_up/reaction/yugi_o4_m3", 294, 226),
                CutInLayer("bust_up/reaction/yugi_o4_k2", "bust_up/reaction/yugi_o4_k3", 365, 338),
            ),
        ),
    )
}

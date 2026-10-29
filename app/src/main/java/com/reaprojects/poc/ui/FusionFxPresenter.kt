package com.reaprojects.poc.ui

/**
 * S21.7 (L101/L103): the FUSION animation, as pure data so the JVM tests pin
 * every phase without a device.
 *
 * Measured on the fusion recording (`E:\Port\2026-10-29_04-17-25.mp4`,
 * 60 fps, re-extracted at the game's native 800x600):
 * - the two material cards travel to the middle of the field and sit at the
 *   vortex's sides, facing it (peak frame 240: card centres ~(315,300) and
 *   ~(495,300) around a vortex centred at (400,300) -> +-85 px, cards 50x68);
 * - the violet spiral (`duel/effect/fusion_uzu`, 274x274) is visible from
 *   t≈78.2 s to t≈81.2 s -> 3000 ms, peaking at a ~140 px spiral = 0.5 scale;
 * - the white ring (`fusion_cir`, 194x194) flashes at the end, t≈81.0..81.6
 *   -> 600 ms;
 * - the result card appears when the ring has faded (t≈81.5 s).
 *
 * The card flight is at least 1700 ms (the clip starts with the cards already
 * moving), so the port uses 1700 ms and the sum 1700+3000+600 = 5300 ms.
 * ASSUMPTION: the exact flight start is not in the clip; every phase is still
 * a measured duration or a measured geometry.
 *
 * The presenter is stateless in its output: [start] arms the timeline and
 * [frame] returns the state for `nowMs`, or null once the animation is done.
 */
class FusionFxPresenter {

    /** One material card travelling from its origin to the vortex's side. */
    data class FlyingCard(
        val cardId: Int,
        val rect: FrameRect,
        val alpha: Float,
    )

    /** One rendered frame of the effect; null means "nothing to draw". */
    data class Fx(
        val zone: Int,
        val centerX: Float,
        val centerY: Float,
        val cards: List<FlyingCard>,
        val uzuScale: Float,
        val uzuAlpha: Float,
        val circleScale: Float,
        val circleAlpha: Float,
        val sparkle: Int,
    )

    private var startMs = -1L
    private var zone = -1
    private var centerX = 0f
    private var centerY = 0f
    private var materials: List<Pair<Int, FrameRect>> = emptyList()

    val running: Boolean get() = startMs >= 0

    /**
     * Arms the timeline at [nowMs]. [materials] are the physical cards the
     * fusion consumed, with the rect they occupied when the summon was
     * requested (hand slot or monster zone); [centerX]/[centerY] is the
     * centre of the zone the result lands in.
     */
    fun start(
        nowMs: Long,
        zone: Int,
        centerX: Float,
        centerY: Float,
        materials: List<Pair<Int, FrameRect>>,
    ) {
        this.startMs = nowMs
        this.zone = zone
        this.centerX = centerX
        this.centerY = centerY
        this.materials = materials
    }

    fun cancel() {
        startMs = -1L
        zone = -1
        materials = emptyList()
    }

    fun frame(nowMs: Long): Fx? {
        if (startMs < 0) return null
        val elapsed = nowMs - startMs
        if (elapsed < 0) return null
        if (elapsed >= TOTAL_MS) {
            cancel()
            return null
        }

        // Phase 1: the material cards travel to the vortex's sides.
        val flight = (elapsed.toFloat() / FLIGHT_MS).coerceIn(0f, 1f)
        val side = CARD_SIDE_OFFSET
        val cards = materials.mapIndexed { index, (cardId, from) ->
            val targetX = centerX + if (index % 2 == 0) -side else side
            val targetY = centerY
            val fromCx = (from.left + from.right) / 2f
            val fromCy = (from.top + from.bottom) / 2f
            val cx = fromCx + (targetX - fromCx) * flight
            val cy = fromCy + (targetY - fromCy) * flight
            val w = from.width + (CARD_W - from.width) * flight
            val h = from.height + (CARD_H - from.height) * flight
            // The cards dissolve into the vortex during its last third.
            val fadeStart = FLIGHT_MS + VORTEX_MS * 0.66f
            val alpha = if (elapsed <= fadeStart) 1f else
                (1f - (elapsed - fadeStart) / (VORTEX_MS * 0.34f)).coerceIn(0f, 1f)
            FlyingCard(
                cardId = cardId,
                rect = FrameRect(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f),
                alpha = alpha,
            )
        }

        // Phase 2: the vortex, grown in 800 ms and faded out over its tail.
        var uzuScale = 0f
        var uzuAlpha = 0f
        if (elapsed >= FLIGHT_MS && elapsed < FLIGHT_MS + VORTEX_MS) {
            val v = elapsed - FLIGHT_MS
            val grow = (v / 800f).coerceIn(0f, 1f)
            val fadeIn = (v / 300f).coerceIn(0f, 1f)
            val fadeOut = (1f - ((v - (VORTEX_MS - 500f)) / 500f).coerceIn(0f, 1f))
            uzuScale = UZU_SCALE * grow
            uzuAlpha = (fadeIn * fadeOut).coerceIn(0f, 1f)
        }

        // Phase 3: the white ring, overlapping the vortex's tail (measured
        // t≈81.0..81.6, the vortex ends at 81.2).
        val circleStart = FLIGHT_MS + VORTEX_MS - 200f
        var circleScale = 0f
        var circleAlpha = 0f
        if (elapsed >= circleStart && elapsed < circleStart + CIRCLE_MS) {
            val c = (elapsed - circleStart) / CIRCLE_MS
            circleScale = CIRCLE_SCALE * (0.85f + 0.30f * c)
            circleAlpha = (1f - c).coerceIn(0f, 1f)
        }

        // Sparkles cycle the six measured `fu_kira_*` frames while the
        // vortex draws.
        val sparkle = if (uzuAlpha > 0f) {
            ((elapsed - FLIGHT_MS) / SPARKLE_MS % SPARKLE_FRAMES).toInt()
        } else {
            -1
        }

        return Fx(
            zone = zone,
            centerX = centerX,
            centerY = centerY,
            cards = cards,
            uzuScale = uzuScale,
            uzuAlpha = uzuAlpha,
            circleScale = circleScale,
            circleAlpha = circleAlpha,
            sparkle = sparkle,
        )
    }

    companion object {
        /** Card flight to the vortex's sides (clip starts mid-flight: >= 1700 ms). */
        const val FLIGHT_MS = 1700L

        /** Violet spiral, measured t≈78.2..81.2 s. */
        const val VORTEX_MS = 3000L

        /** White ring, measured t≈81.0..81.6 s. */
        const val CIRCLE_MS = 600L

        /** Whole effect: flight + vortex + ring. */
        const val TOTAL_MS = FLIGHT_MS + VORTEX_MS + CIRCLE_MS

        /** Measured card centres +-85 px from the vortex centre. */
        const val CARD_SIDE_OFFSET = 85f
        const val CARD_W = 50f
        const val CARD_H = 68f

        /** The spiral spans ~140 px over the 274 px asset. */
        const val UZU_SCALE = 0.5f

        /** The ring's measured flash size over the 194 px asset. */
        const val CIRCLE_SCALE = 0.6f

        /** `fu_kira_a1..a3` / `b1..b3`: six sparkle frames. */
        const val SPARKLE_FRAMES = 6
        const val SPARKLE_MS = 120L
    }
}

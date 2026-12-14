package com.reaprojects.poc.ui

/**
 * T35 (S13.4): layout of the original-style action bubble popup,
 * pure Kotlin (JVM-tested by [PopupBubblePresenterTest]).
 *
 * ## Ground truth (original interactive session, capture `hv201`/`m4`, L75)
 *
 * Hovering a hand monster with its normal summon available makes the
 * card RAISE ~38 px with celeste `#5CDCE8` corner brackets and shows a
 * white ELLIPSE speech bubble reading the primary action ("¡Convocar!",
 * measured ~58x19 for 10 glyphs = 5.4 px/glyph + padding, thin black
 * outline, bold black text). The bubble is CURSOR-ANCHORED: it floats
 * ~above-right of the pointer with a small THOUGHT-CHAIN of 2-3 white
 * ovals (12/8/5 px wide, shrinking) trailing down-left toward the
 * cursor. Left-click executes the primary action; the demo shows no
 * multi-option bubble (the original presents ONE action per card).
 *
 * ## Port adaptation (documented)
 *
 * S14.3/T40 (L77): the user asked for the bubbles
 * to be a bit bigger - geometry scaled ~1.35x from the measured
 * original (H 19->26, text 13->17, chain/pitch scaled with it).
 *
 * Touch has no cursor and the port's verified interaction keeps a
 * multi-item action list, so each item becomes its OWN bubble stacked
 * ABOVE the anchored card: item 0 (primary) sits closest to the card
 * (bubble overlapping the card's top edge, like m4) and each further
 * item stacks upward, its thought-chain trailing down to the bubble
 * below (the comic idiom the original's chain uses).
 */
object PopupBubblePresenter {

    /** One ellipse bubble + its descending thought-chain. */
    data class Bubble(
        val label: String,
        val enabled: Boolean,
        /** Bubble ellipse bounds (frame px). */
        val x: Float,
        val y: Float,
        val w: Float,
        val h: Float,
        /** Thought-chain ovals, top-first: x/y/w/h of each ellipse. */
        val chain: List<FrameRect>,
    ) {
        val cx: Float get() = x + w / 2f
    }

    /**
     * Lays out one bubble per [items] over [anchor] (the tapped card's
     * frame rect). Item 0 is the primary action and lands closest to
     * the card; later items stack upward. [textWidthOf] reports a
     * label's rendered width in frame px - the Activity passes a real
     * Paint measurer (the port's font is wider than the original's
     * condensed run, so the measured 5.4 px/glyph only defaults);
     * JVM tests keep the deterministic default formula.
     */
    fun layout(
        items: List<PopupItem>,
        anchor: FrameRect,
        textWidthOf: (String) -> Float = { it.length * GLYPH_W },
    ): List<Bubble> {
        val anchorCx = (anchor.left + anchor.right) / 2f
        return items.mapIndexed { i, item ->
            val w = (textWidthOf(item.label) + PADDING_X).coerceIn(MIN_W, MAX_W)
            // The primary bubble overlaps the card's top edge (m4: card
            // top +9 -> bubble top).
            val top = anchor.top + BUBBLE_OVERLAP - i * PITCH
            val chainTops = (0 until CHAIN_OVALS).map { step ->
                FrameRect(
                    anchorCx - CHAIN_DX - step * CHAIN_DRIFT - chainW(step) / 2f,
                    top + H + CHAIN_GAP + step * (CHAIN_STEP_H + 1f),
                    anchorCx - CHAIN_DX - step * CHAIN_DRIFT + chainW(step) / 2f,
                    top + H + CHAIN_GAP + step * (CHAIN_STEP_H + 1f) + chainH(step),
                )
            }
            Bubble(
                label = item.label,
                enabled = item.enabled,
                x = anchorCx - w / 2f,
                y = top,
                w = w,
                h = H,
                chain = chainTops,
            )
        }
    }

    private fun chainW(step: Int): Float = CHAIN_W[step]
    private fun chainH(step: Int): Float = CHAIN_H[step]

    /** Bubble ellipse height (measured m4/hv201: ~19 px). */
    const val H = 26f

    /** Measured text run: ~5.4 px per glyph at the original's bold. */
    const val GLYPH_W = 7.3f

    /** Measured: ¡Convocar! = 58 px wide for 10 glyphs -> 4 px padding. */
    const val PADDING_X = 8f
    const val MIN_W = 46f
    const val MAX_W = 280f

    /** The primary bubble overlaps the card top by this much (m4: +9). */
    const val BUBBLE_OVERLAP = 12f

    /** Vertical pitch between stacked bubbles (bubble + chain + gap). */
    const val PITCH = 47f

    /** Thought-chain geometry (measured 12/8/5 px ovals, shrinking). */
    const val CHAIN_OVALS = 3
    val CHAIN_W = floatArrayOf(16f, 11f, 7f)
    val CHAIN_H = floatArrayOf(7f, 5f, 4f)
    const val CHAIN_GAP = 3f
    const val CHAIN_STEP_H = 8f
    const val CHAIN_DX = 18f
    const val CHAIN_DRIFT = 4f
}

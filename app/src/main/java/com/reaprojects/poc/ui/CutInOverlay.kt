package com.reaprojects.poc.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView

/**
 * T11f/S11.3: full-bleed cut-in overlay INSIDE the 800x600 frame.
 *
 * The container spans the whole frame (0,0,800,600) and is NOT aspect
 * locked (it stretches per-axis like the backgrounds, L38); its two
 * children are aspect-locked by the Activity through [aspectViews] so
 * art and text keep their original proportions under the sx/sy scale.
 *
 * ## Anchor (documented inference, tuned to the user's reference)
 *
 * The bust is aspect-fit, CENTER-HORIZONTALLY and BOTTOM-anchored inside
 * the region x 300..800 / y 60..525 (frame px): center-right of the
 * field area, resting just above the hand row (HAND_TOP = 529). The
 * reference shows a large character bust entering from the right side
 * over the field, so each new bust slides IN from beyond the right edge
 * (translationX animation, [SLIDE_OFFSET]) - the original's scene
 * scripts place the same art at full-frame coordinates (e.g. yugi's
 * `reaction_d1.txt` puts `yugi_d1_1.bmp` at x=0,y=100); the right-side
 * anchor is the port's documented approximation of that look.
 *
 * The damage number is a red TextView with a white shadow layer
 * (outline look), centered over the field, scaling up slightly while
 * fading in.
 *
 * The overlay NEVER intercepts input: every child (and the container)
 * is non-clickable and non-focusable, taps fall through to the frame's
 * handlers, and the popup host sits ABOVE it in z-order (added later by
 * [DuelActivity.buildUi]).
 */
class CutInOverlay(
    context: Context,
    private val artOf: (String) -> Bitmap?,
) : FrameLayout(context) {

    private val bust = ImageView(context).apply {
        scaleType = ImageView.ScaleType.FIT_CENTER
        visibility = View.GONE
        isClickable = false
        isFocusable = false
    }

    /** Locked wrapper (aspect) holding the animatable number (unlocked child). */
    private val numberWrap = FrameLayout(context).apply {
        visibility = View.GONE
        isClickable = false
        isFocusable = false
    }

    private val number = TextView(context).apply {
        setTextColor(NUMBER_RED)
        setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, NUMBER_SIZE_PX)
        setTypeface(Typeface.DEFAULT_BOLD)
        // White shadow at zero offset = the red-on-white-outline look.
        setShadowLayer(6f, 0f, 0f, Color.WHITE)
        gravity = Gravity.CENTER
        isClickable = false
        isFocusable = false
    }

    /** Last art path handed to [show] (null = nothing on screen). */
    private var shownArtPath: String? = null

    init {
        isClickable = false
        isFocusable = false
        addView(
            bust,
            LayoutParams(1, 1).apply {  // re-sized per bitmap in show()
                leftMargin = REGION_X
                topMargin = REGION_Y
            },
        )
        numberWrap.addView(number, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(
            numberWrap,
            LayoutParams(N_NUMBER_BOX_W, N_NUMBER_BOX_H).apply {
                leftMargin = N_NUMBER_BOX_X
                topMargin = N_NUMBER_BOX_Y
            },
        )
    }

    /** Views the Activity must [DuelActivity.lockAspect]-register. */
    fun aspectViews(): List<View> = listOf(bust, numberWrap)

    /**
     * Applies one [CutInPresenter.CutInModel]:
     * - [CutInPresenter.CutInModel.artPath] != null: load (absence =
     *   keep the overlay empty, NO crash) and slide the bust in when it
     *   changes; the SAME path (number attached to an active summon
     *   bust) leaves the bust untouched - only the number updates.
     * - text null: the number of the previous cut-in is cleared (one
     *   cut-in at a time).
     */
    fun show(model: CutInPresenter.CutInModel) {
        bust.animate().cancel()
        number.animate().cancel()
        // A cancelled hide can leave the visible bust mid-fade; a new
        // cut-in showing the same path must restore it fully.
        if (bust.visibility == View.VISIBLE) bust.alpha = 1f

        val artPath = model.artPath
        if (artPath != null && artPath != shownArtPath) {
            shownArtPath = artPath
            val bitmap = artOf(artPath)
            if (bitmap != null) {
                layoutBust(bitmap)
                bust.setImageBitmap(bitmap)
                bust.alpha = 1f
                bust.visibility = View.VISIBLE
                bust.translationX = SLIDE_OFFSET
                bust.animate()
                    .translationX(0f)
                    .setDuration(SLIDE_MS)
                    .setInterpolator(INTERPOLATOR)
                    .start()
            } else {
                // Documented fallback: art absent from the bundle -> no
                // bust, the number/detail can still show.
                bust.visibility = View.GONE
            }
        }

        if (model.text != null) {
            number.text = model.text
            numberWrap.visibility = View.VISIBLE
            number.alpha = 0f
            number.scaleX = NUMBER_START_SCALE
            number.scaleY = NUMBER_START_SCALE
            number.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(NUMBER_MS)
                .setInterpolator(INTERPOLATOR)
                .start()
        } else {
            numberWrap.visibility = View.GONE
        }
    }

    /** Fades the cut-in out (called by the Activity's hide timer). */
    fun hideAnimated() {
        bust.animate().cancel()
        number.animate().cancel()
        val active = bust.visibility == View.VISIBLE
        val numberActive = numberWrap.visibility == View.VISIBLE
        if (active) {
            bust.animate().alpha(0f).setDuration(FADE_MS).withEndAction {
                bust.visibility = View.GONE
                bust.alpha = 1f
                bust.translationX = 0f
                shownArtPath = null
            }.start()
        } else {
            shownArtPath = null
        }
        if (numberActive) {
            number.animate().alpha(0f).setDuration(FADE_MS).withEndAction {
                numberWrap.visibility = View.GONE
                number.alpha = 1f
            }.start()
        }
    }

    /**
     * Sizes the ImageView to the bitmap's aspect inside the anchor
     * region: fit-scaled, horizontally centered, BOTTOM-anchored above
     * the hand (the frame container stretches the box proportionally).
     */
    private fun layoutBust(bitmap: Bitmap) {
        val scale = minOf(
            REGION_W / bitmap.width.toFloat(),
            REGION_H / bitmap.height.toFloat(),
        )
        val width = (bitmap.width * scale).toInt().coerceAtLeast(1)
        val height = (bitmap.height * scale).toInt().coerceAtLeast(1)
        bust.layoutParams = LayoutParams(width, height).apply {
            leftMargin = REGION_X + (REGION_W - width) / 2
            topMargin = REGION_Y + (REGION_H - height)  // bottom-anchored
        }
    }

    companion object {
        // Bust anchor region (frame px): center-right of the field,
        // bottom resting above the hand row (HAND_TOP = 529).
        private const val REGION_X = 300
        private const val REGION_Y = 60
        private const val REGION_W = 500
        private const val REGION_H = 465  // 60..525

        // Damage-number box: centered over the field (x 230..800).
        private const val N_NUMBER_BOX_X = 230
        private const val N_NUMBER_BOX_Y = 240
        private const val N_NUMBER_BOX_W = 570
        private const val N_NUMBER_BOX_H = 120

        private const val SLIDE_OFFSET = 520f  // fully past the right edge
        private const val SLIDE_MS = 300L
        private const val FADE_MS = 150L
        private const val NUMBER_MS = 220L
        private const val NUMBER_START_SCALE = 0.6f
        private const val NUMBER_SIZE_PX = 46f
        private val NUMBER_RED = Color.rgb(255, 48, 32)
        private val INTERPOLATOR = AccelerateDecelerateInterpolator()
    }
}

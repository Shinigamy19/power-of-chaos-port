package com.reaprojects.poc.ui

import com.reaprojects.poc.data.GameClock
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView

/**
 * T11f/S11.3 + T33 (S13.2): full-bleed cut-in overlay INSIDE the
 * 800x600 frame.
 *
 * The container spans the whole frame (0,0,800,600) and is NOT aspect
 * locked (it stretches per-axis like the backgrounds, L38); its
 * children are aspect-locked by the Activity through [aspectViews] so
 * art and text keep their original proportions under the sx/sy scale.
 *
 * ## Two presentation modes
 *
 * 1. **Layered scene** (T33, [CutInScene]): the original's composition
 *    stack - each layer drawn at its measured native (x,y) frame
 *    anchor, transparency per [CutInLayer.Key], full-width layers
 *    (eyes bands, the summon band) fading in while narrower layers
 *    slide in from the right edge (documented entrance inference; the
 *    captures show faces entering mid-slide), and mouth/eye/sparkle
 *    pairs blinking by swapping frames every [BLINK_MS].
 * 2. **Single bust** (legacy T11f path, scene == null): the bust
 *    aspect-fit into the right region, sliding in from the right -
 *    kaiba/joey reactions and every win/lose cut-in until U6.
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
    private val artOf: (String, CutInLayer.Key) -> Bitmap?,
) : FrameLayout(context) {

    private val mainHandler = Handler(Looper.getMainLooper())

    private val bust = ImageView(context).apply {
        scaleType = ImageView.ScaleType.FIT_CENTER
        visibility = View.GONE
        isClickable = false
        isFocusable = false
    }

    /**
     * T33: pre-created, aspect-registered layer slots for the layered
     * scene mode (registered once at build time through
     * [aspectViews]; unused slots stay GONE).
     */
    private val layerViews = List(MAX_LAYERS) {
        ImageView(context).apply {
            visibility = View.GONE
            isClickable = false
            isFocusable = false
        }
    }

    /** Scene currently rendered (null = legacy bust mode). */
    private var scene: CutInScene? = null

    /** Loaded primary/alt bitmap pairs per visible layer slot. */
    private val layerFrames = ArrayList<Pair<Bitmap, Bitmap?>>()

    private var blinkOn = false
    private val blinkRunnable = Runnable { toggleBlink() }

    /** One script animation: its bitmaps and the slot views that show its poses. */
    private class AnimGroup(val group: PortraitAnimation.Group, val bitmaps: List<Bitmap?>, val views: List<ImageView>)

    private val animGroups = ArrayList<AnimGroup>()
    private var animFrame = 0
    private val animRunnable = object : Runnable {
        override fun run() {
            animFrame++
            applyAnimations()
            mainHandler.postDelayed(this, GameClock.delay(TICK_MS))
        }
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

    /** Last art path handed to [show] in legacy mode (null = none). */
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
        for (view in layerViews) {
            addView(view, LayoutParams(1, 1))  // re-sized per layer in show()
        }
        numberWrap.addView(number, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(
            numberWrap,
            LayoutParams(N_NUMBER_BOX_W, N_NUMBER_BOX_H).apply {
                leftMargin = N_NUMBER_BOX_X
                topMargin = N_NUMBER_BOX_Y
            },
        )
    }

    /**
     * Views the Activity must [DuelActivity.lockAspect]-register: the
     * legacy bust and the number only. T33 scene layers are NOT
     * registered - the original composes them INTO the 800x600
     * framebuffer and the display stretches that buffer per-axis, so
     * the layers draw at native frame geometry and stretch with the
     * field exactly like the original's composition (T23 rule).
     */
    fun aspectViews(): List<View> = listOf(bust, numberWrap)

    /**
     * Applies one [CutInPresenter.CutInModel]:
     * - [CutInPresenter.CutInModel.scene] != null: the layered scene
     *   composition (T33); absent art layers are skipped, NO crash.
     * - otherwise the legacy single-bust path: [CutInModel.artPath] !=
     *   null loads and slides the bust in when it changes; the SAME
     *   path (number attached to an active summon bust) leaves the
     *   bust untouched - only the number updates.
     * - text null: the number of the previous cut-in is cleared (one
     *   cut-in at a time).
     */
    fun show(model: CutInPresenter.CutInModel) {
        bust.animate().cancel()
        number.animate().cancel()
        // A cancelled hide can leave the visible bust mid-fade; a new
        // cut-in showing the same path must restore it fully.
        if (bust.visibility == View.VISIBLE) bust.alpha = 1f

        val sceneModel = model.scene
        if (sceneModel != null && sceneModel.key != scene?.key) {
            shownArtPath = null
            renderScene(sceneModel)
        } else if (sceneModel == null) {
            clearScene()
            val artPath = model.artPath
            if (artPath != null && artPath != shownArtPath) {
                shownArtPath = artPath
                // Legacy busts (kaiba/joey reactions, win/lose) ship on
                // black mattes (corners sampled (0,0,0)) or as alpha
                // PNGs; the flood key removes the matte and leaves real
                // alpha untouched.
                val bitmap = artOf(artPath, CutInLayer.Key.FLOOD)
                if (bitmap != null) {
                    layoutBust(bitmap)
                    bust.setImageBitmap(bitmap)
                    bust.alpha = 1f
                    bust.visibility = View.VISIBLE
                    bust.translationX = SLIDE_OFFSET
                    bust.animate()
                        .translationX(0f)
                        .setDuration(GameClock.delay(SLIDE_MS))
                        .setInterpolator(INTERPOLATOR)
                        .start()
                } else {
                    // Documented fallback: art absent from the bundle -> no
                    // bust, the number/detail can still show.
                    bust.visibility = View.GONE
                }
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
                .setDuration(GameClock.delay(NUMBER_MS))
                .setInterpolator(INTERPOLATOR)
                .start()
        } else {
            numberWrap.visibility = View.GONE
        }
    }

    /**
     * T33: renders the layered composition - one pre-created slot per
     * layer at its measured native anchor. Full-width layers fade in;
     * narrower layers slide in from the right edge. A missing bitmap
     * skips only that layer (era art can be language-suffixed).
     */
    private fun renderScene(sceneModel: CutInScene) {
        clearScene()
        scene = sceneModel
        layerFrames.clear()
        blinkOn = false
        var slot = 0
        animGroups.clear()
        animFrame = 0
        for (layer in sceneModel.layers) {
            if (slot >= MAX_LAYERS) break
            val anim = layer.anim
            if (anim != null) {
                val needed = if (anim.code % 1000 == 5 || anim.code % 1000 == 10) 2 else 1
                if (slot + needed <= MAX_LAYERS) {
                    val views = layerViews.subList(slot, slot + needed)
                    animGroups += AnimGroup(anim, anim.frames.map { artOf(it.path, layer.keyed) }, views)
                    slot += needed
                }
                continue
            }
            val primary = artOf(layer.artPath, layer.keyed) ?: continue
            val alt = layer.altPath?.let { artOf(it, layer.keyed) }
            val view = layerViews[slot]
            view.setImageBitmap(primary)
            view.alpha = 0f
            view.visibility = View.VISIBLE
            view.layoutParams = LayoutParams(primary.width, primary.height).apply {
                leftMargin = layer.x
                topMargin = layer.y
            }
            val fullWidth = layer.x == 0 && primary.width >= FRAME_W - 1
            if (fullWidth) {
                view.animate().alpha(1f).setDuration(GameClock.delay(FADE_MS)).setInterpolator(INTERPOLATOR).start()
            } else {
                view.translationX = (FRAME_W - layer.x).toFloat()
                view.animate()
                    .translationX(0f)
                    .alpha(1f)
                    .setDuration(GameClock.delay(SLIDE_MS))
                    .setInterpolator(INTERPOLATOR)
                    .start()
            }
            layerFrames += primary to alt
            slot++
        }
        if (layerFrames.any { it.second != null }) {
            mainHandler.postDelayed(blinkRunnable, GameClock.delay(BLINK_MS))
        }
        if (animGroups.isNotEmpty()) {
            applyAnimations()
            mainHandler.postDelayed(animRunnable, GameClock.delay(TICK_MS))
        }
    }

    /** Draws this tick's poses of every script group over the base portrait. */
    private fun applyAnimations() {
        val base = layerViews.firstOrNull()
        val tick = (GameClock.now() / TICK_MS).toInt()
        for (entry in animGroups) {
            val poses = PortraitAnimation.poses(entry.group, animFrame, 0, tick)
            for ((i, view) in entry.views.withIndex()) {
                val pose = poses.getOrNull(i)
                val bitmap = pose?.let { entry.bitmaps.getOrNull(it.frame) }
                if (pose == null || bitmap == null) {
                    view.visibility = View.GONE
                    continue
                }
                val w = (bitmap.width * pose.scale).toInt().coerceAtLeast(1)
                val h = (bitmap.height * pose.scale).toInt().coerceAtLeast(1)
                view.setImageBitmap(bitmap)
                view.layoutParams = LayoutParams(w, h).apply {
                    leftMargin = if (pose.centered) pose.x - w / 2 else pose.x
                    topMargin = if (pose.centered) pose.y - h / 2 else pose.y
                }
                view.translationX = base?.translationX ?: 0f
                view.alpha = pose.alpha * (base?.alpha ?: 1f)
                view.visibility = View.VISIBLE
            }
        }
    }

    /** Mouth/eyes/sparkle frame swap (the original's 2-frame blink). */
    private fun toggleBlink() {
        blinkOn = !blinkOn
        for ((i, pair) in layerFrames.withIndex()) {
            val swap = if (blinkOn) pair.second else null
            if (swap != null) layerViews[i].setImageBitmap(swap)
            else layerViews[i].setImageBitmap(pair.first)
        }
        mainHandler.postDelayed(blinkRunnable, GameClock.delay(BLIDE_MS_TOTAL))
    }

    private fun clearScene() {
        mainHandler.removeCallbacks(blinkRunnable)
        mainHandler.removeCallbacks(animRunnable)
        animGroups.clear()
        scene = null
        layerFrames.clear()
        for (view in layerViews) {
            view.animate().cancel()
            view.visibility = View.GONE
            view.alpha = 1f
            view.translationX = 0f
        }
    }

    /** Fades the cut-in out (called by the Activity's hide timer). */
    fun hideAnimated() {
        bust.animate().cancel()
        number.animate().cancel()
        val active = bust.visibility == View.VISIBLE
        val numberActive = numberWrap.visibility == View.VISIBLE
        if (active) {
            bust.animate().alpha(0f).setDuration(GameClock.delay(FADE_MS)).withEndAction {
                bust.visibility = View.GONE
                bust.alpha = 1f
                bust.translationX = 0f
                shownArtPath = null
            }.start()
        } else {
            shownArtPath = null
        }
        val sceneActive = layerFrames.isNotEmpty()
        if (sceneActive) {
            mainHandler.removeCallbacks(blinkRunnable)
            mainHandler.removeCallbacks(animRunnable)
            for ((i, view) in layerViews.withIndex()) {
                if (view.visibility != View.VISIBLE) continue
                view.animate().alpha(0f).setDuration(GameClock.delay(FADE_MS)).withEndAction {
                    view.visibility = View.GONE
                    view.alpha = 1f
                    view.translationX = 0f
                    if (i == 0) {
                        scene = null
                        layerFrames.clear()
                    }
                }.start()
            }
        }
        if (numberActive) {
            number.animate().alpha(0f).setDuration(GameClock.delay(FADE_MS)).withEndAction {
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
        /** Frame native width/height (the measured scene anchors use it). */
        private const val FRAME_W = 800

        /** T33: enough slots for the largest shipped scene (summon = 6). */
        private const val MAX_LAYERS = 8

        /** 30 Hz game tick of the script animations. */
        private const val TICK_MS = 33L

        /** T33: mouth/eye/sparkle frame swap period. */
        private const val BLINK_MS = 170L

        /** One blink half-period (kept for readability of the re-post). */
        private const val BLIDE_MS_TOTAL = BLINK_MS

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

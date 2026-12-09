package com.reaprojects.poc.ui

import com.reaprojects.poc.data.GameClock
import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import android.view.ViewGroup
import android.view.animation.LinearInterpolator

/**
 * The scene the original plays when a hand completes Exodia the Forbidden
 * One (footage `2026-11-12_06-40-02.mp4`, 2 fps and 4 fps sheets; times in
 * ms from the moment the board starts to darken):
 *  - the board dims, the five pieces appear as glowing white cards (the
 *    head first, then one every 0.5 s);
 *  - the cards turn face-up with a top-down wipe and hold for a beat;
 *  - the golden Exodia fades in over them, holds, opens its arms while the
 *    orb swells until the whole screen is white;
 *  - the white closes like a slit and the "HAS PERDIDO"/"HAS GANADO"
 *    lettering takes over (that part is the regular end sequence).
 * Pure timing so the cadence is pinned by tests.
 */
object ExodiaTimeline {
    /**
     * The original's phase ladder (read from `Yugi_Pc.exe`, the Exodia
     * callback at 0x43bff0: a frame counter compared against cumulative
     * thresholds, 10 ms per unit): phases start at 0, 316, 444, 508, 572,
     * 644, 836, 1028 and the scene ends at 1060. Each `exodia_?` clip is
     * triggered on the first frame of its phase.
     */
    val CUES = arrayOf(
        0L to 'a', 3160L to 'b', 5080L to 'c', 5720L to 'd', 8360L to 'e',
    )

    /** Cue letters whose start lies in `(previousMs, ms]`. */
    fun cuesBetween(previousMs: Long, ms: Long): List<Char> =
        CUES.filter { (at, _) -> at > previousMs && at <= ms }.map { it.second }

    /** When each piece pops in: head, left arm, left leg, right leg, right arm. */
    val POP_AT = longArrayOf(400L, 1860L, 2360L, 2860L, 3360L)
    const val REVEAL_FROM = 4440L
    const val REVEAL_TO = 4960L
    const val CARDS_OUT_FROM = 5400L
    const val CARDS_OUT_TO = 5900L
    const val ART_IN_FROM = 5800L
    const val ART_IN_TO = 6600L
    const val OPEN_AT = 8360L
    const val BALL_GROW_TO = 8860L
    const val WHITE_HOLD_TO = 9400L
    const val SLIT_TO = 10280L
    const val TOTAL_MS = SLIT_TO
    const val MAX_DIM = 0.45f
    const val DIM_IN_TO = 600L
    const val MAX_BALL_SCALE = 14f

    /** Frame-space (800x600) centres of the five card slots, in [POP_AT] order. */
    val CARD_CENTRES = arrayOf(
        floatArrayOf(400f, 92f), floatArrayOf(212f, 237f), floatArrayOf(278f, 462f),
        floatArrayOf(512f, 462f), floatArrayOf(588f, 237f),
    )

    /**
     * Catalog ids of the pieces, in [POP_AT] order: head, screen-left arm,
     * screen-left leg, screen-right leg, screen-right arm. Matched against
     * the footage by image correlation: the character's RIGHT limbs (arm 18,
     * leg 16) sit on the screen's left, as with the art parts.
     */
    val PIECE_IDS = intArrayOf(20, 18, 16, 17, 19)

    private fun ramp(ms: Long, from: Long, to: Long): Float =
        ((ms - from).toFloat() / (to - from)).coerceIn(0f, 1f)

    fun dim(ms: Long): Float = MAX_DIM * ramp(ms, 0L, DIM_IN_TO)

    fun popped(ms: Long, piece: Int): Boolean = ms >= POP_AT[piece]

    /** 0 = still the white glowing card, 1 = fully face-up (top-down wipe). */
    fun reveal(ms: Long): Float = ramp(ms, REVEAL_FROM, REVEAL_TO)

    fun cardsAlpha(ms: Long): Float = 1f - ramp(ms, CARDS_OUT_FROM, CARDS_OUT_TO)

    fun artAlpha(ms: Long): Float = ramp(ms, ART_IN_FROM, ART_IN_TO)

    /** The open-arms pose (the third art state) starts as the orb swells. */
    fun armsOpen(ms: Long): Boolean = ms >= OPEN_AT

    /** Orb scale: 1 while held, then swelling to [MAX_BALL_SCALE]. */
    fun ballScale(ms: Long): Float {
        val t = ramp(ms, OPEN_AT, BALL_GROW_TO)
        return 1f + (MAX_BALL_SCALE - 1f) * t * t
    }

    /** Full-screen white: 0 before the swell ends, 1 until it closes. */
    fun whiteAlpha(ms: Long): Float = if (ms >= BALL_GROW_TO) 1f else 0f

    /** Fraction of the screen height still white once it starts closing (1 -> 0). */
    fun whiteBand(ms: Long): Float = 1f - ramp(ms, WHITE_HOLD_TO, SLIT_TO)
}

/** Dim + cards + golden Exodia + white flash over the board; swallows touches. */
object ExodiaScene {

    /** Where the art parts sit, from the original's `exodia.txt` (frame-space, top-centre origin). */
    private const val FACE_Y = 178f
    private const val ARM_DX_HELD = 167f
    private const val ARM_Y_HELD = 289f
    private const val ARM_DX_OPEN = 233f
    private const val ARM_Y_OPEN = 315f
    private const val BALL_Y = 409f

    fun play(
        activity: Activity,
        chrome: ChromeArt,
        cardArt: (Int) -> Bitmap?,
        onCue: (Char) -> Unit = {},
        onEnd: () -> Unit,
    ) {
        val decor = activity.window.decorView as? ViewGroup ?: run { onEnd(); return }
        val parts = Parts(
            glow = chrome.load("duel/exodia/card_hikari"),
            face1 = chrome.load("duel/exodia/exo_face1"),
            arm1 = chrome.load("duel/exodia/exo_arm1"),
            arml1 = chrome.load("duel/exodia/exo_arml1"),
            face3 = chrome.load("duel/exodia/exo_face3"),
            arm3 = chrome.load("duel/exodia/exo_arm3"),
            arml3 = chrome.load("duel/exodia/exo_arml3"),
            ball = chrome.load("duel/exodia/exo_ball"),
            cards = ExodiaTimeline.PIECE_IDS.map { cardArt(it) },
        )
        val view = SceneView(activity, parts)
        decor.addView(view, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        android.animation.ValueAnimator.ofInt(0, ExodiaTimeline.TOTAL_MS.toInt()).apply {
            duration = GameClock.delay(ExodiaTimeline.TOTAL_MS)
            interpolator = LinearInterpolator()
            var last = -1L
            addUpdateListener {
                val now = (it.animatedValue as Int).toLong()
                ExodiaTimeline.cuesBetween(last, now).forEach(onCue)
                last = now
                view.ms = now
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    decor.removeView(view)
                    onEnd()
                }
            })
            start()
        }
    }

    private class Parts(
        val glow: Bitmap?,
        val face1: Bitmap?, val arm1: Bitmap?, val arml1: Bitmap?,
        val face3: Bitmap?, val arm3: Bitmap?, val arml3: Bitmap?,
        val ball: Bitmap?,
        val cards: List<Bitmap?>,
    )

    private class SceneView(context: Context, private val parts: Parts) : View(context) {
        var ms = 0L
            set(value) {
                field = value
                invalidate()
            }

        private val paint = Paint(Paint.FILTER_BITMAP_FLAG)

        init {
            isClickable = true
            isFocusable = false
        }

        private fun sx() = width / 800f
        private fun sy() = height / 600f

        /** Draws [bitmap] centred on a frame-space point, [scale] times its native size. */
        private fun drawCentred(canvas: Canvas, bitmap: Bitmap?, cx: Float, cy: Float, scale: Float = 1f) {
            bitmap ?: return
            val w = bitmap.width * sx() * scale
            val h = bitmap.height * sy() * scale
            canvas.drawBitmap(bitmap, null, RectF(cx * sx() - w / 2, cy * sy() - h / 2, cx * sx() + w / 2, cy * sy() + h / 2), paint)
        }

        override fun onDraw(canvas: Canvas) {
            val dim = ExodiaTimeline.dim(ms)
            if (dim > 0f) canvas.drawColor(Color.argb((dim * 255).toInt(), 0, 0, 0))
            drawCards(canvas)
            drawArt(canvas)
            val white = ExodiaTimeline.whiteAlpha(ms)
            if (white > 0f) {
                val band = ExodiaTimeline.whiteBand(ms)
                val half = height * band / 2f
                paint.color = Color.WHITE
                canvas.drawRect(0f, height / 2f - half, width.toFloat(), height / 2f + half, paint)
                paint.color = Color.BLACK
            }
        }

        private fun drawCards(canvas: Canvas) {
            val alpha = ExodiaTimeline.cardsAlpha(ms)
            if (alpha <= 0f) return
            val reveal = ExodiaTimeline.reveal(ms)
            paint.alpha = (alpha * 255).toInt()
            for (piece in 0 until 5) {
                if (!ExodiaTimeline.popped(ms, piece)) continue
                val c = ExodiaTimeline.CARD_CENTRES[piece]
                val art = parts.cards[piece]
                if (art != null && reveal > 0f) {
                    // Face-up from the top down: clip the art to the revealed share.
                    val w = 100f * sx()
                    val h = 146f * sy()
                    val left = c[0] * sx() - w / 2
                    val top = c[1] * sy() - h / 2
                    canvas.save()
                    canvas.clipRect(left, top, left + w, top + h * reveal)
                    canvas.drawBitmap(art, null, RectF(left, top, left + w, top + h), paint)
                    canvas.restore()
                    if (reveal < 1f) {
                        canvas.save()
                        canvas.clipRect(left, top + h * reveal, left + w, top + h)
                        drawCentred(canvas, parts.glow, c[0], c[1])
                        canvas.restore()
                    }
                } else {
                    drawCentred(canvas, parts.glow, c[0], c[1])
                }
            }
            paint.alpha = 255
        }

        private fun drawArt(canvas: Canvas) {
            val alpha = ExodiaTimeline.artAlpha(ms)
            if (alpha <= 0f) return
            paint.alpha = (alpha * 255).toInt()
            val open = ExodiaTimeline.armsOpen(ms)
            val face = if (open) parts.face3 else parts.face1
            val right = if (open) parts.arm3 else parts.arm1
            val left = if (open) parts.arml3 else parts.arml1
            val dx = if (open) ARM_DX_OPEN else ARM_DX_HELD
            val ay = if (open) ARM_Y_OPEN else ARM_Y_HELD
            // The "right arm" art is the character's right: screen LEFT.
            drawCentred(canvas, right, 400f - dx, ay)
            drawCentred(canvas, left, 400f + dx, ay)
            drawCentred(canvas, face, 400f, FACE_Y)
            drawCentred(canvas, parts.ball, 400f, BALL_Y, ExodiaTimeline.ballScale(ms))
            paint.alpha = 255
        }
    }
}

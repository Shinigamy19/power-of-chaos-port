package com.reaprojects.poc.ui

import com.reaprojects.poc.data.GameClock
import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Region
import android.view.View
import android.view.ViewGroup
import android.view.animation.LinearInterpolator
import kotlin.random.Random

/**
 * The scene the original plays when a hand completes Exodia the Forbidden One, as the reference
 * draws it (duel_special_effects.gd `_exodia`, Yugi 43bff0): a counter that climbs 4 per native
 * tick (33 ms) from 0 to 1060, 267 ticks.
 *
 * - 0..316: five `card_hikari` glows pop in on a pentagon of radius 200 around (400, 300),
 *   one every 64 counter units, dropping into place;
 * - 316..444: the cards show face-up from the top down while sparkles are born on the scan line;
 * - 508..572: the cards grow and fade out;
 * - 572..1060: Exodia fades in over a held pose, the orb blinks, the arms open at 836 while
 *   the orb swells in hollow squares, and from 1028 the picture closes toward the centre.
 */
object ExodiaTimeline {
    const val TICK_MS = 33L
    const val TOTAL_TICKS = 267
    const val TOTAL_MS = TOTAL_TICKS * TICK_MS

    /**
     * Ticks at which each `exodia_?` clip starts (43bff0): `exodia_a` once per piece ('1'..'5',
     * Joey has one file per piece), then b..e.
     */
    val CUES = arrayOf(
        0 to '1', 16 to '2', 32 to '3', 48 to '4', 64 to '5',
        79 to 'b', 127 to 'c', 143 to 'd', 209 to 'e',
    )

    fun tick(ms: Long): Int = (ms / TICK_MS).toInt()
    fun counter(ms: Long): Int = 4 * tick(ms)

    /** Cue letters whose tick lies in `(previousMs, ms]`. */
    fun cuesBetween(previousMs: Long, ms: Long): List<Char> {
        val from = if (previousMs < 0) -1 else tick(previousMs)
        val to = tick(ms)
        return CUES.filter { (at, _) -> at > from && at <= to }.map { it.second }
    }

    /** Catalog ids of the pieces: head, then the limbs in the reference's order. */
    val PIECE_IDS = intArrayOf(20, 18, 16, 17, 19)

    /** Frame-space centre of the n-th card on the pentagon. */
    fun cardCentre(n: Int): Pair<Float, Float> {
        val angle = n * 512 / 5
        val c = TributeFxPresenter
        return (400 + c.cosFx(angle + 128) * 200 / 65536).toFloat() to (300 - c.cosFx(angle) * 200 / 65536).toFloat()
    }

    /** Alpha 0..255 of the n-th glow before counter 316. */
    fun glowAlpha(counter: Int, n: Int): Int = (counter * 16 - n * 1024).coerceIn(0, 255)

    /** Size factor and alpha (0..1) of the face-up cards; they leave from counter 508. */
    fun cardFactor(counter: Int): Float = if (counter >= 508) 1f + (counter - 508) / 128f else 1f
    fun cardAlpha(counter: Int): Float = if (counter >= 508) ((255 - (counter - 508) * 4) / 256f).coerceIn(0f, 1f) else 1f

    /** Pose 1 until 836, then pose 3; pose 2 is overlaid on alternate 8-unit steps from 644. */
    fun stage(counter: Int): Int = if (counter >= 836) 3 else 1
    fun showPose2(counter: Int): Boolean = counter in 644 until 836 && ((counter - 644) / 8) % 2 != 0

    fun faceAlpha(counter: Int): Int = ((counter - 572) * 4).coerceIn(0, 255)
    fun armAlpha(counter: Int): Int = ((counter - 572) * 4 - 32).coerceIn(0, 255)

    /** How far a part still has to fall: `(255 - alpha) / 4` while appearing, then 0. */
    fun drop(counter: Int, alpha: Int): Int = if (counter < 644) (255 - alpha) / 4 else 0

    /** The blinking orb: scale, alpha 0..1 and fall in pixels. */
    data class Ball(val scale: Float, val alpha: Float)

    fun ball(counter: Int): Ball {
        if (counter < 644) {
            val q = counter - 572
            val blink = (q / 8) and 1
            return Ball(((q - if (blink == 0) 4 else 0) * 2 + 112) / 256f, (q * 4 - 32).coerceIn(0, 255) / 256f)
        }
        if (counter < 836) return Ball(if (((counter - 644) / 8) and 1 == 0) 0.875f else 1f, 1f)
        return Ball((counter - 828) / 8f, 1f)
    }

    /** Half-size in pixels of the square hole cut from the orb copy born at [birth]. */
    fun holeRadius(birth: Int): Int = (birth - 836) * 15 / 4

    /** Half height of the picture that is still shown while it closes (0 at 1060). */
    fun wipeHalf(counter: Int): Int = when {
        counter < 1028 -> 300
        counter >= 1060 -> 0
        else -> 300 * ((1060 - counter) * 8) / 256
    }
}

/** Veil + cards + Exodia over the board; swallows touches. */
object ExodiaScene {

    private const val CARD_W = 100f
    private const val CARD_H = 145f
    private const val GLOW_H = 201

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
            sparks = chrome.loadAutoKeyed("duel/exodia/effe_hikari"),
            face = (1..3).map { chrome.load("duel/exodia/exo_face$it") },
            arm = (1..3).map { chrome.load("duel/exodia/exo_arm$it") },
            arml = (1..3).map { chrome.load("duel/exodia/exo_arml$it") },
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
        val sparks: Bitmap?,
        /** Index 0..2 = pose 1..3. */
        val face: List<Bitmap?>,
        val arm: List<Bitmap?>,
        val arml: List<Bitmap?>,
        val ball: Bitmap?,
        val cards: List<Bitmap?>,
    )

    private class Spark(val birth: Int, val x: Float, val y: Float)

    private class SceneView(context: Context, private val parts: Parts) : View(context) {
        private val random = Random(1)
        private val sparks = ArrayList<Spark>()
        private var spawnedTick = -1

        var ms = 0L
            set(value) {
                field = value
                val tick = ExodiaTimeline.tick(value)
                while (spawnedTick < tick) spawn(++spawnedTick)
                invalidate()
            }

        private val paint = Paint(Paint.FILTER_BITMAP_FLAG)

        init {
            isClickable = true
            isFocusable = false
        }

        private fun sx() = width / 800f
        private fun sy() = height / 600f

        /** Two sparks per piece on the scan line (43bff0, 43d168..43d245). */
        private fun spawn(tick: Int) {
            val counter = 4 * tick
            if (counter < 316 || counter >= 444) return
            val height = GLOW_H * ((counter - 316) * 2) / 256
            if (height <= 28 || height >= GLOW_H - 28) return
            for (n in 0 until 5) {
                val (cx, cy) = ExodiaTimeline.cardCentre(n)
                repeat(2) { sparks.add(Spark(tick, cx + random.nextInt(100) - 50, cy + height - 100)) }
            }
        }

        private fun drawAt(canvas: Canvas, bitmap: Bitmap?, cx: Float, cy: Float, scale: Float = 1f, alpha: Float = 1f) {
            bitmap ?: return
            paint.alpha = (alpha.coerceIn(0f, 1f) * 255).toInt()
            val w = bitmap.width * sx() * scale
            val h = bitmap.height * sy() * scale
            canvas.drawBitmap(bitmap, null, RectF(cx * sx() - w / 2, cy * sy() - h / 2, cx * sx() + w / 2, cy * sy() + h / 2), paint)
            paint.alpha = 255
        }

        override fun onDraw(canvas: Canvas) {
            val counter = ExodiaTimeline.counter(ms)
            if (counter >= 1060) {
                canvas.drawColor(Color.argb(128, 0, 0, 0))
                return
            }
            canvas.drawColor(Color.argb(128, 0, 0, 0))
            if (counter < 572) drawCards(canvas, counter) else drawExodia(canvas, counter)
        }

        private fun drawCards(canvas: Canvas, counter: Int) {
            for (n in 0 until 5) {
                val (cx, cy) = ExodiaTimeline.cardCentre(n)
                if (counter < 316) {
                    val alpha = ExodiaTimeline.glowAlpha(counter, n)
                    drawAt(canvas, parts.glow, cx, cy + (256 - alpha) / 4, 1f, alpha / 256f)
                    continue
                }
                val factor = ExodiaTimeline.cardFactor(counter)
                parts.cards[n]?.let { art ->
                    paint.alpha = (ExodiaTimeline.cardAlpha(counter) * 255).toInt()
                    val w = CARD_W * factor * sx()
                    val h = CARD_H * factor * sy()
                    canvas.drawBitmap(art, null, RectF(cx * sx() - w / 2, cy * sy() - h / 2, cx * sx() + w / 2, cy * sy() + h / 2), paint)
                    paint.alpha = 255
                }
                if (counter < 444) revealGlow(canvas, cx, cy, ((counter - 316) * 2))
            }
            val tick = ExodiaTimeline.tick(ms)
            val sheet = parts.sparks ?: return
            val cell = sheet.width / 6
            for (spark in sparks) {
                val age = tick - spark.birth
                if (age !in 0..5) continue
                val dst = RectF(
                    (spark.x - cell / 2f) * sx(), (spark.y - sheet.height / 2f) * sy(),
                    (spark.x + cell / 2f) * sx(), (spark.y + sheet.height / 2f) * sy(),
                )
                canvas.drawBitmap(sheet, Rect(age * cell, 0, (age + 1) * cell, sheet.height), dst, paint)
            }
        }

        /** The glow only stays below the scan line, so the card is uncovered from the top down. */
        private fun revealGlow(canvas: Canvas, cx: Float, cy: Float, scan: Int) {
            val glow = parts.glow ?: return
            val row = glow.height * scan / 256
            if (row >= glow.height) return
            val top = (cy - glow.height / 2f + row) * sy()
            val dst = RectF(
                (cx - glow.width / 2f) * sx(), top,
                (cx + glow.width / 2f) * sx(), top + (glow.height - row) * sy(),
            )
            canvas.drawBitmap(glow, Rect(0, row, glow.width, glow.height), dst, paint)
        }

        private fun drawPose(canvas: Canvas, stage: Int, counter: Int) {
            val i = stage - 1
            val faceX = 400f + if (stage == 2) 2 else 1
            val faceY = if (stage == 2) 271f else 178f
            val armX = when (stage) { 2 -> 101f; 3 -> 233f; else -> 167f }
            val armY = when (stage) { 2 -> 370f; 3 -> 315f; else -> 289f }
            val faceAlpha = ExodiaTimeline.faceAlpha(counter)
            val armAlpha = ExodiaTimeline.armAlpha(counter)
            val armDrop = ExodiaTimeline.drop(counter, armAlpha)
            drawAt(canvas, parts.arm[i], 400f - armX, armY + armDrop, 1f, armAlpha / 256f)
            drawAt(canvas, parts.arml[i], 400f + armX, armY + armDrop, 1f, armAlpha / 256f)
            drawAt(canvas, parts.face[i], faceX, faceY + ExodiaTimeline.drop(counter, faceAlpha), 1f, faceAlpha / 256f)
        }

        private fun drawExodia(canvas: Canvas, counter: Int) {
            val half = ExodiaTimeline.wipeHalf(counter)
            canvas.save()
            if (half < 300) canvas.clipRect(0f, (300 - half) * sy(), width.toFloat(), (300 + half) * sy())
            drawPose(canvas, ExodiaTimeline.stage(counter), counter)
            if (ExodiaTimeline.showPose2(counter)) drawPose(canvas, 2, counter)
            if (counter < 836) {
                val ball = ExodiaTimeline.ball(counter)
                val drop = if (counter < 644) (255 - (((counter - 572) * 4 - 32).coerceIn(0, 255))) / 4 else 0
                drawAt(canvas, parts.ball, 400f, 409f + drop, ball.scale, ball.alpha)
            } else {
                drawAt(canvas, parts.ball, 400f, 409f)
                // Each tick's enlarged orb keeps a growing square hole; the copies pile up.
                var birth = 836
                while (birth <= minOf(counter, 1024)) {
                    val radius = ExodiaTimeline.holeRadius(birth)
                    canvas.save()
                    @Suppress("DEPRECATION")
                    canvas.clipRect(
                        RectF((400f - radius) * sx(), (409f - radius) * sy(), (400f + radius) * sx(), (409f + radius) * sy()),
                        Region.Op.DIFFERENCE,
                    )
                    drawAt(canvas, parts.ball, 400f, 409f, ExodiaTimeline.ball(birth).scale)
                    canvas.restore()
                    birth += 4
                }
            }
            canvas.restore()
        }
    }
}

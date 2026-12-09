package com.reaprojects.poc.ui

import com.reaprojects.poc.data.GameClock
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.view.View
import kotlin.math.roundToInt

/**
 * T20: the original's life counter, split in the two pieces the game
 * actually draws over `detail.bmp`'s empty winged orb and empty canisters.
 *
 * [LifeDigitsView] paints `duel/life/lp_123.bmp` (220x30 = ten 22x30
 * glyphs on a pure #FF0000 matte) ONE GLYPH PER CANISTER, right-aligned on
 * the X=222 the game's own `lifepoint.txt` declares. The old port rendered
 * the total as a single white TextView laid across all five canisters, which
 * is why the user saw the digits sitting on top of the bird instead of
 * inside the capsules.
 *
 * [LifeOrbView] paints the liquid, then the glass: `lp_crystal.png` is 48x43
 * of gold ring plus a sphere whose interior is a HOLE in the alpha channel,
 * so the liquid must be drawn BEHIND it and clipped to that hole, rising from
 * the bottom with a level of lp/8000. `lp_water.bmp` (112x256) scrolls to
 * keep the surface alive.
 *
 * Neither view is aspect-locked: the canisters and the orb ring are painted
 * into `detail.bmp`, which the L38 full-bleed transform STRETCHES, so the
 * runtime art must stretch with it or it would no longer sit inside them.
 */

class LifeDigitsView(context: Context) : View(context) {

    /** Life total SHOWN; assigning it shows the value at once and stops any roll. */
    var lp: Int
        get() = shown
        set(value) {
            removeCallbacks(rollTick)
            applyShown(value)
        }

    private var shown = DuelFrame.LifeFrame.MAX_LP

    /** Told every time the shown value moves (the orb follows it). */
    var onShown: ((Int) -> Unit)? = null

    private var rollTarget = 0
    private var rollFrom = 0
    private var rollStartAt = 0L
    private val rollTick = object : Runnable {
        override fun run() {
            val now = GameClock.now()
            if (now >= rollStartAt) {
                val ticks = ((now - rollStartAt) / LpRoll.TICK_MS).toInt() + 1
                applyShown(rollTarget + LpRoll.remainingAfter(rollFrom - rollTarget, ticks))
            }
            if (shown != rollTarget) postDelayed(this, GameClock.delay(LpRoll.TICK_MS))
        }
    }

    private fun applyShown(value: Int) {
        if (shown == value) return
        shown = value
        invalidate()
        onShown?.invoke(value)
    }

    /**
     * Pays a life loss the way the original does: still for [delayMs], then
     * falling in [LpRoll] steps. A gain (or no change) is shown at once.
     */
    fun rollTo(target: Int, delayMs: Long) {
        if (target >= shown) {
            lp = target
            return
        }
        removeCallbacks(rollTick)
        rollFrom = shown
        rollTarget = target
        rollStartAt = GameClock.now() + delayMs
        post(rollTick)
    }

    private var strip: Bitmap? = null

    /** The game's digit placement (right edge, cell size); Yugi's until told otherwise. */
    var layout: DuelFrame.LifeFrame.DigitLayout = DuelFrame.LifeFrame.YUGI_DIGITS

    private val paint = Paint().apply {
        isFilterBitmap = false
        isAntiAlias = false
        isDither = false
    }
    private val src = Rect()
    private val dst = RectF()

    /** The ten-glyph `lp_123` strip, already red-keyed. */
    fun setStrip(bitmap: Bitmap?) {
        strip = bitmap
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val art = strip ?: return
        val cellW = art.width / GLYPH_COUNT
        if (cellW <= 0) return
        val originX = left.toFloat()
        for (digit in DuelFrame.LifeFrame.digits(lp, top.toFloat(), layout)) {
            src.set(digit.value * cellW, 0, digit.value * cellW + cellW, art.height)
            dst.set(
                digit.rect.left - originX, 0f,
                digit.rect.right - originX, height.toFloat(),
            )
            canvas.drawBitmap(art, src, dst, paint)
        }
    }

    private companion object {
        const val GLYPH_COUNT = 10
    }
}

class LifeOrbView(context: Context) : View(context) {

    /** Current life total; drives the liquid level. */
    var lp: Int = DuelFrame.LifeFrame.MAX_LP
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    private var crystal: Bitmap? = null
    private var water: Bitmap? = null
    private var interior: Path? = null
    private var scaledInterior: Path? = null
    private var scaledForWidth = -1
    private var scaledForHeight = -1

    /** Scroll phase of the water texture, advanced by the ticker. */
    private var phase = 0

    private val liquidPaint = Paint().apply {
        alpha = (DuelFrame.LifeFrame.LIQUID_ALPHA * 255).roundToInt()
        isFilterBitmap = true
        isAntiAlias = false
    }
    private val glassPaint = Paint().apply {
        isFilterBitmap = false
        isAntiAlias = false
    }
    private val scale = Matrix()
    private val src = Rect()
    private val dst = RectF()

    private val ticker = object : Runnable {
        override fun run() {
            phase = (phase + 1) % PHASE_STEPS
            invalidate()
            postDelayed(this, GameClock.delay(PHASE_PERIOD_MS))
        }
    }

    fun setArt(crystalArt: Bitmap?, waterArt: Bitmap?) {
        crystal = crystalArt
        water = waterArt
        interior = crystalArt?.let { interiorPath(it) }
        scaledInterior = null
        scaledForWidth = -1
        scaledForHeight = -1
        invalidate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        removeCallbacks(ticker)
        postDelayed(ticker, GameClock.delay(PHASE_PERIOD_MS))
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(ticker)
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val glass = crystal ?: return
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val tex = water
        val mask = scaledMask(glass, w, h, width, height)
        if (tex != null && mask != null) {
            val innerTop = h * INNER_TOP / glass.height
            val innerBottom = h * (INNER_TOP + INNER_HEIGHT) / glass.height
            val innerHeight = innerBottom - innerTop
            val frac = DuelFrame.LifeFrame.liquidFraction(lp)
            // The level line: the surface of the liquid, measured inside the
            // sphere. `lp_water.bmp` is four 64-row tiles, each a bright
            // surface band at row 16 that fades to black by row 64 - so the
            // fall-off comes from the ART and the runtime never draws a hard
            // horizontal cut (that seam is not in the original). The tile is
            // stretched over the visible column, which keeps the surface
            // band right at the level line at any LP.
            val surface = innerBottom - innerHeight * frac
            if (surface < h) {
                canvas.save()
                canvas.clipPath(mask)
                canvas.clipRect(0f, surface, w, h)
                val x0 = (phase * WATER_SCROLL_X) % tex.width
                src.set(x0, SURFACE_ROW, tex.width, SURFACE_ROW + TILE_HEIGHT)
                dst.set(0f, surface, w, h)
                canvas.drawBitmap(tex, src, dst, liquidPaint)
                canvas.restore()
            }
        }
        canvas.drawBitmap(glass, null, dst.apply { set(0f, 0f, w, h) }, glassPaint)
    }

    /**
     * The sphere's clip path scaled from the bitmap's own pixels to the
     * view's current size. The full-bleed transform is NOT uniform, so the
     * hole stretches with `detail.bmp`'s orb holder instead of keeping the
     * art's proportions.
     */
    private fun scaledMask(art: Bitmap, w: Float, h: Float, pw: Int, ph: Int): Path? {
        val base = interior ?: return null
        if (scaledInterior != null && scaledForWidth == pw && scaledForHeight == ph) {
            return scaledInterior
        }
        scale.setScale(w / art.width, h / art.height)
        val out = Path()
        base.transform(scale, out)
        scaledInterior = out
        scaledForWidth = pw
        scaledForHeight = ph
        return out
    }

    private companion object {
        /** Steps per water scroll cycle. */
        const val PHASE_STEPS = 24
        const val PHASE_PERIOD_MS = 110L
        const val WATER_SCROLL_X = 2

        /**
         * `lp_crystal.png`'s sphere interior: rows 2..37 of the 48x43 art,
         * the range where the alpha drops below opaque (the gold ring and
         * the rim sit at 255).
         */
        const val INNER_TOP = 2
        const val INNER_HEIGHT = 36

        /**
         * The surface row of one `lp_water.bmp` tile (64 rows). Everything
         * above it is empty/black, everything below fades out by row 64, so
         * the tile is drawn starting here at the liquid's level line.
         */
        const val SURFACE_ROW = 16

        /** One tile of `lp_water.bmp`: the surface band plus its fall-off. */
        const val TILE_HEIGHT = 64

        /**
         * The sphere interior of `lp_crystal.png`: every pixel whose alpha
         * is below opaque (the gold ring and the rim sit at 255). Built once
         * per bitmap as horizontal runs so the clip stays cheap.
         */
        fun interiorPath(art: Bitmap): Path {
            val w = art.width
            val h = art.height
            val pixels = IntArray(w * h)
            art.getPixels(pixels, 0, w, 0, 0, w, h)
            val path = Path()
            for (y in 0 until h) {
                var runStart = -1
                for (x in 0 until w) {
                    val translucent = (pixels[y * w + x] ushr 24) < 200
                    if (translucent && runStart < 0) runStart = x
                    if (!translucent && runStart >= 0) {
                        path.addRect(runStart.toFloat(), y.toFloat(), x.toFloat(), y + 1f, Path.Direction.CW)
                        runStart = -1
                    }
                }
                if (runStart >= 0) {
                    path.addRect(runStart.toFloat(), y.toFloat(), w.toFloat(), y + 1f, Path.Direction.CW)
                }
            }
            return path
        }
    }
}

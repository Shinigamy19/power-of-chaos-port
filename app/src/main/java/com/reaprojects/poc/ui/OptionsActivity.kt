package com.reaprojects.poc.ui

import com.reaprojects.poc.data.GameText.tr
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.media.AudioManager
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.FrameLayout
import android.widget.ImageView
import java.io.File

/**
 * S11.1/T82: the original's OPTIONS screen, composed with the shipped
 * `title/op_s_*.bmp` plates at the coordinates decoded from `option.txt`
 * ([OptionFrame]).
 *
 * Behaviour, reworked per the user's requests:
 *  - The WINDOW / FULLSCREEN plate pair became MODO TACTIL / MODO PC: touch
 *    (the default) or a cursor like the original's. The choice is stored in
 *    `poc_audio` as `pc_view` and every screen ([PortActivity]) reads it.
 *  - The BITCOUNT (16/24/32 bit) row is gone: the port always runs at the
 *    highest depth, there is nothing to choose. Immersive mode is always on.
 *  - The labels the original baked into the panel are wiped with the
 *    parchment around them ([wipedBase]) and drawn again as [PlateView]s.
 *  - There is no difficulty control: the original never lets the user pick
 *    it (the opponent's deck climbs with the streaks, see OpponentChooser).
 *  - A hint line lists the keyboard map ([PcInputPresenter]).
 *  - SOUND slider (`op_sound`, anchors decoded at x=222 and x=557, y=417):
 *    tapping OR dragging the track stores the volume in `poc_audio` (the knob
 *    reads it back) and pushes it onto STREAM_MUSIC, which both the SoundPool
 *    SFX (USAGE_GAME) and the BGM MediaPlayer follow; the knob follows.
 *  - `cartas prohibidas` (Joey only): tapping the baked stamp toggles the
 *    `op_limited` overlay and persists `limited` in `poc_options` -
 *    presentation only, no rule consumes the flag yet (the original's
 *    semantics are not pinned from the shipped assets).
 *  - BACK returns to the title.
 *
 * The AI-difficulty / full-deck controls the old dialog exposed remain
 * launch extras (`--ei ai_level`, `--ez full_deck`), which is how the device
 * harness drives them; they are not part of the original's options screen.
 */
class OptionsActivity : PortActivity() {

    private lateinit var game: String
    private lateinit var chrome: ChromeArt
    private lateinit var root: FrameLayout
    private lateinit var frameContainer: FrameLayout
    private lateinit var knobView: ImageView
    private lateinit var touchPlateView: PlateView
    private lateinit var pcPlateView: PlateView

    private var transformedForWidth = -1
    private var transformedForHeight = -1

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        game = intent.getStringExtra(EXTRA_GAME) ?: "yugi"
        chrome = ChromeArt(
            listOfNotNull(getExternalFilesDir(null), filesDir).map { File(it, game) },
            Games.chromeDir(game),
        )
        useScreenAudio(game, TITLE_TRACK[game] ?: "menu")
        buildUi()
        applyImmersive(true)
    }

    private fun buildUi() {
        val geo = OptionFrame.forGame(game)
        root = FrameLayout(this).apply {
            isClickable = true
            contentDescription = tr("Opciones")
        }
        // Background: the shipped title wall (restored — the old code only
        // painted a flat colour, which is why the options screen looked bare).
        val background = chrome.load(TITLE_BACKGROUND[game] ?: "")
        root.addView(ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            if (background != null) setImageBitmap(background) else setBackgroundColor(0xFF1A1410.toInt())
        })

        frameContainer = FrameLayout(this)
        root.addView(frameContainer, frameParams(0f, 0f, 800f, 600f))

        val base = chrome.load(geo.panel)
        frameContainer.addView(
            ImageView(this).apply {
                scaleType = ImageView.ScaleType.FIT_XY
                // The panel bakes its own value labels: Yugi/Kaiba wipe one
                // band with the parchment blend, Joey erases its baked rows
                // pixel-wise (see OptionGeometry.eraseRegions).
                if (base != null) {
                    setImageBitmap(applyRegions(base, geo))
                }
            },
            frameParams(geo.base),
        )

        // MODO TACTIL / MODO PC: the two plates of the original's pair.
        touchPlateView = PlateView(this, tr("MODO TÁCTIL")).apply {
            contentDescription = tr("Modo táctil")
            setOnClickListener { screenAudio?.ui("decide"); selectMode(pc = false) }
        }
        pcPlateView = PlateView(this, tr("MODO PC")).apply {
            contentDescription = tr("Modo PC")
            setOnClickListener { screenAudio?.ui("decide"); selectMode(pc = true) }
        }
        frameContainer.addView(touchPlateView, frameParams(geo.touchPlate))
        frameContainer.addView(pcPlateView, frameParams(geo.pcPlate))
        refreshPlates()

        frameContainer.addView(
            PlateView(this, PcInputPresenter.HINT).apply { flatColor = INK },
            frameParams(geo.hintRect),
        )

        // Sound slider: the knob position reflects the stored volume.
        // op_sound.bmp is a sheet: two arrow buttons and the thumb (15x21, the
        // third cell), normal on top and pressed below. Only the thumb moves.
        // joey's thumb sits on a green matte (its corners measure (6,255,11),
        // quantised to ~(0,255,8) by the RGB_565 decode), so the crop is keyed
        // with its own corner colour when that corner is matte - yugi/kaiba
        // thumbs are opaque art and stay untouched.
        val knob = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            chrome.load("title/op_sound")?.let { sheet ->
                val thumb = Bitmap.createBitmap(sheet, geo.thumbX, 0, geo.knobW.toInt(), geo.knobH.toInt())
                setImageBitmap(keyMatte(thumb))
            }
        }
        frameContainer.addView(knob, frameParams(geo.knob(volume())))
        knobView = knob

        val track = View(this).apply {
            isClickable = true
            contentDescription = tr("Volumen")
        }
        frameContainer.addView(
            track,
            frameParams(
                geo.sliderLeft,
                geo.sliderY - 30f,
                geo.sliderRight - geo.sliderLeft,
                60f,
            ),
        )
        val updateVolume: (Float) -> Unit = { localX ->
            // The touch arrives in frame units (the container's scale is
            // inverted during dispatch): track-left + local-x is the frame
            // position, so no further scaling applies here.
            setVolume(geo.volumeForTouch(track.left.toFloat(), localX))
            knobView.layoutParams = frameParams(geo.knob(volume()))
            knobView.requestLayout()
        }
        track.setOnTouchListener { _, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                    updateVolume(ev.x)
                    true
                }
                else -> false
            }
        }
        // Keep the knob itself non-blocking so drags reach the track.
        knob.isClickable = false

        // The original's Joey script ships no BACK art (it leaves with Esc), so
        // the plate is only added for the packs that have one.
        geo.back?.let { backRect ->
            addArt(backRect, "title/op_s_back").apply {
                isClickable = true
                contentDescription = tr("Volver")
                setOnClickListener {
                    screenAudio?.ui("return")
                    finish()
                }
            }
        }

        // Joey's Full Deck row: the original carries it on its `op_?_cardset0`
        // (FULL) plate at 432,381 (162x72); the port keeps its own label there
        // and only Joey's geometry defines the row (null elsewhere).
        val gameOptions = gameOptions()
        geo.fullDeck?.let { deckRect ->
            fun deckLabel() = tr("Full Deck: %s", if (gameOptions.fullDeck()) "SI" else "NO")
            val fullDeck = PlateView(this, deckLabel()).apply {
                flatColor = INK
                contentDescription = "Full Deck"
                setOnClickListener {
                    gameOptions.setFullDeck(!gameOptions.fullDeck())
                    label = deckLabel()
                }
            }
            frameContainer.addView(fullDeck, frameParams(deckRect))
        }

        // Joey's "cartas prohibidas" row: option.txt draws `op_limited`
        // (557514, 40x40) inside the baked stamp, so tapping the stamp marks
        // it and the overlay appears. Presentation only - what the original's
        // toggle changes is not pinned from the shipped assets, so nothing
        // else consumes the stored flag.
        val limitedRow = geo.limitedRow
        val limitedMark = geo.limitedMark
        if (limitedRow != null && limitedMark != null) {
            val prefs = getSharedPreferences(GameOptions.PREFS_NAME, MODE_PRIVATE)
            fun marked() = prefs.getBoolean(KEY_LIMITED, false)
            val mark = ImageView(this).apply {
                scaleType = ImageView.ScaleType.FIT_XY
                chrome.load("title/op_limited")?.let { setImageBitmap(keyMatte(it)) }
                visibility = if (marked()) View.VISIBLE else View.INVISIBLE
            }
            frameContainer.addView(mark, frameParams(limitedMark))
            val row = View(this).apply {
                isClickable = true
                contentDescription = tr("Cartas prohibidas")
                setOnClickListener {
                    prefs.edit().putBoolean(KEY_LIMITED, !marked()).apply()
                    mark.visibility = if (marked()) View.VISIBLE else View.INVISIBLE
                }
            }
            frameContainer.addView(row, frameParams(limitedRow))
        }

        setContentView(root)
        root.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
            if (v === root) applyFrameTransform(root)
        }
    }

    private fun selectMode(pc: Boolean) {
        CursorOverlay.setPcView(this, pc)
        refreshPlates()
    }

    private fun refreshPlates() {
        val pc = CursorOverlay.isPcViewEnabled(this)
        touchPlateView.selectedPlate = !pc
        pcPlateView.selectedPlate = pc
    }

    /**
     * Keys [src] with its own corner colour when that corner is joey's green
     * chroma matte - the art ships (6,255,11), quantised to ~(0,255,8) by the
     * RGB_565 decode, so one fixed key colour would miss it. Yugi/kaiba art is
     * opaque and passes through unchanged.
     */
    private fun keyMatte(src: Bitmap): Bitmap {
        val corner = src.getPixel(0, 0)
        return if (OptionFrame.isGreenMatte(corner)) ChromeArt.chromaKey(src, corner) else src
    }

    /** Applies the panel's baked-label removals in order (band blend, then text erase). */
    private fun applyRegions(src: Bitmap, geo: OptionGeometry): Bitmap {
        var out = src
        for (region in geo.clearRegions) out = wipedBase(out, region)
        for (region in geo.eraseRegions) out = eraseText(out, region)
        return out
    }

    /**
     * Erases the baked text of one region WITHOUT touching the parchment: each
     * row keeps its own lightest pixel (the parchment) and only the darker
     * pixels of that row are repainted with it, feathered at the region's
     * borders. The band blend of [wipedBase] cannot be used here - Joey's
     * values are free-standing text, so there is no clean column to sample.
     */
    private fun eraseText(src: Bitmap, region: FrameRect): Bitmap {
        val out = src.copy(Bitmap.Config.ARGB_8888, true)
        val left = region.left.toInt().coerceIn(0, out.width - 1)
        val right = region.right.toInt().coerceIn(left + 1, out.width)
        val top = region.top.toInt().coerceIn(0, out.height - 1)
        val bottom = region.bottom.toInt().coerceIn(top + 1, out.height)
        // The colour the labels sit on: the region's DOMINANT colour (a
        // 16-quantised histogram, averaged) - that is the parchment of the
        // panel section, not the brightest highlight of the row.
        val counts = HashMap<Int, Int>()
        val sums = HashMap<Int, IntArray>()
        for (y in top until bottom) {
            for (x in left until right) {
                val c = out.getPixel(x, y)
                val key = ((c shr 16) and 0xF0) or ((c shr 8) and 0xF0) or (c and 0xF0)
                counts[key] = (counts[key] ?: 0) + 1
                val s = sums.getOrPut(key) { IntArray(3) }
                s[0] += (c shr 16) and 0xFF
                s[1] += (c shr 8) and 0xFF
                s[2] += c and 0xFF
            }
        }
        var bestKey = -1
        var bestCount = 0
        for ((key, n) in counts) if (n > bestCount) {
            bestCount = n
            bestKey = key
        }
        if (bestKey < 0) return out
        val sum = sums[bestKey]!!
        val bgR = sum[0] / bestCount
        val bgG = sum[1] / bestCount
        val bgB = sum[2] / bestCount
        val bgLum = bgR + bgG + bgB
        val keep = bgLum - 45  // parchment texture variation stays
        val feather = 8f
        for (y in top until bottom) {
            for (x in left until right) {
                val old = out.getPixel(x, y)
                val lum = ((old shr 16) and 0xFF) + ((old shr 8) and 0xFF) + (old and 0xFF)
                if (lum >= keep) continue  // already background-like
                val edge = minOf(x - left, right - 1 - x, y - top, bottom - 1 - y).toFloat()
                val k = (edge / feather).coerceIn(0f, 1f)
                fun lerp(shift: Int, v: Int): Int =
                    (((old shr shift) and 0xFF) * (1f - k) + v * k).toInt().coerceIn(0, 255)
                out.setPixel(
                    x,
                    y,
                    (0xFF shl 24) or (lerp(16, bgR) shl 16) or (lerp(8, bgG) shl 8) or lerp(0, bgB),
                )
            }
        }
        return out
    }

    /**
     * The panel without the labels the original baked in (PANTALLA, the two
     * plates and the bit row): each row of that band is filled with a blend
     * of the parchment on its two sides. Everything else is untouched.
     */
    private fun wipedBase(src: Bitmap, region: FrameRect): Bitmap {
        val out = src.copy(Bitmap.Config.ARGB_8888, true)
        val left = region.left.toInt()
        val right = region.right.toInt().coerceAtMost(out.width - OptionFrame.CLEAR_EDGE)
        val span = (right - left).coerceAtLeast(1)
        val top = region.top.toInt()
        val bottom = region.bottom.toInt().coerceAtMost(out.height)
        val feather = 10f
        fun sample(x0: Int, y: Int): Int {
            var r = 0; var g = 0; var b = 0
            for (dx in 0 until 6) {
                val c = src.getPixel(x0 + dx, y)
                r += (c shr 16) and 0xFF; g += (c shr 8) and 0xFF; b += c and 0xFF
            }
            return (0xFF shl 24) or ((r / 6) shl 16) or ((g / 6) shl 8) or (b / 6)
        }
        for (y in top until bottom) {
            val a = sample(OptionFrame.CLEAR_EDGE - 6, y)
            val b = sample(out.width - OptionFrame.CLEAR_EDGE, y)
            for (x in left until right) {
                val t = (x - left).toFloat() / span
                fun mix(shift: Int): Int {
                    val ca = (a shr shift) and 0xFF
                    val cb = (b shr shift) and 0xFF
                    return (ca + (cb - ca) * t).toInt().coerceIn(0, 255)
                }
                // Fade into the untouched panel at the four borders.
                val edge = minOf(x - left, right - 1 - x, y - top, bottom - 1 - y).toFloat()
                val k = (edge / feather).coerceIn(0f, 1f)
                val old = src.getPixel(x, y)
                fun lerp(shift: Int, v: Int) = (((old shr shift) and 0xFF) * (1f - k) + v * k).toInt().coerceIn(0, 255)
                out.setPixel(
                    x, y,
                    (0xFF shl 24) or (lerp(16, mix(16)) shl 16) or (lerp(8, mix(8)) shl 8) or lerp(0, mix(0)),
                )
            }
        }
        return out
    }

    /** A drawn plate: bright outlined letters when selected, dim ones when not. */
    private class PlateView(context: Context, label: String) : View(context) {
        var label = label
            set(value) {
                field = value
                invalidate()
            }

        /** Plain ink: no selected/dim styling (labels and steppers). */
        var flatColor: Int? = null

        var selectedPlate = false
            set(value) {
                field = value
                invalidate()
            }

        private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        private val outline = Paint(fill).apply {
            style = Paint.Style.STROKE
            strokeJoin = Paint.Join.ROUND
        }

        init {
            isClickable = true
        }

        override fun onDraw(canvas: Canvas) {
            var size = height * 0.78f
            fill.textSize = size
            val fit = width * 0.96f / fill.measureText(label).coerceAtLeast(1f)
            if (fit < 1f) size *= fit
            fill.textSize = size
            outline.textSize = size
            outline.strokeWidth = size * 0.16f
            val y = height / 2f - (fill.descent() + fill.ascent()) / 2f
            val x = width / 2f
            val flat = flatColor
            if (flat != null) {
                fill.color = flat
            } else if (selectedPlate) {
                outline.color = 0xFF5A2A00.toInt()
                fill.color = 0xFFFFB000.toInt()
                canvas.drawText(label, x, y, outline)
            } else if (flat == null) {
                fill.color = 0xFF9C7A38.toInt()
            }
            canvas.drawText(label, x, y, fill)
        }
    }

    private fun addArt(rect: FrameRect, path: String): ImageView {
        val view = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            chrome.load(path)?.let(::setImageBitmap)
        }
        frameContainer.addView(view, frameParams(rect))
        return view
    }

    // ------------------------------------------------------------ prefs

    private fun volume(): Float =
        getSharedPreferences(PREFS_AUDIO, MODE_PRIVATE).getFloat(KEY_VOLUME, 0.8f)

    /**
     * Stores the volume (the knob reads it back) and applies it to the music
     * stream: the SoundPool SFX (USAGE_GAME) and the BGM MediaPlayer both
     * follow STREAM_MUSIC, so the slider is audible immediately.
     */
    private fun setVolume(value: Float) {
        val v = value.coerceIn(0f, 1f)
        getSharedPreferences(PREFS_AUDIO, MODE_PRIVATE).edit().putFloat(KEY_VOLUME, v).apply()
        val audio = getSystemService(AudioManager::class.java)
        audio.setStreamVolume(
            AudioManager.STREAM_MUSIC,
            OptionFrame.streamIndexFor(v, audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)),
            0,
        )
    }

    private fun applyImmersive(on: Boolean) {
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            val controller = window.insetsController ?: return
            if (on) {
                controller.hide(WindowInsets.Type.systemBars())
                controller.systemBarsBehavior =
                    WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            } else {
                controller.show(WindowInsets.Type.systemBars())
            }
        }
    }

    // ------------------------------------------------------- transform

    /** Full-bleed per-axis (L38): no aspect locks - the scene stretches. */
    private fun applyFrameTransform(root: FrameLayout) {
        val w = root.width
        val h = root.height
        if (w <= 0 || h <= 0) return
        if (w == transformedForWidth && h == transformedForHeight) return
        val t = FrameMapper.compute(w, h)
        frameContainer.pivotX = 0f
        frameContainer.pivotY = 0f
        frameContainer.scaleX = t.sx
        frameContainer.scaleY = t.sy
        frameContainer.translationX = 0f
        frameContainer.translationY = 0f
        transformedForWidth = w
        transformedForHeight = h
    }

    private fun frameParams(rect: FrameRect) = frameParams(rect.left, rect.top, rect.width, rect.height)

    private fun frameParams(left: Float, top: Float, width: Float, height: Float) =
        FrameLayout.LayoutParams(width.toInt().coerceAtLeast(1), height.toInt().coerceAtLeast(1)).apply {
            leftMargin = left.toInt()
            topMargin = top.toInt()
        }

    companion object {
        /** The title music the options screen keeps playing (`title_options.gd` MUSIC). */
        private val TITLE_TRACK = mapOf("yugi" to "menu", "kaiba" to "m_title", "joey" to "m_menu")

        const val EXTRA_GAME = "game"
        private const val INK = 0xFF4A2410.toInt()
        private const val PREFS_AUDIO = "poc_audio"
        private const val KEY_VOLUME = "volume"

        /** `poc_options` flag behind the "cartas prohibidas" stamp (Joey). */
        private const val KEY_LIMITED = "limited"

        fun start(context: Context, game: String) {
            context.startActivity(
                Intent(context, OptionsActivity::class.java).putExtra(EXTRA_GAME, game),
            )
        }

        /** Fullscreen title backgrounds, relative to chrome/<y|k|j>/ (see the class doc). */
        val TITLE_BACKGROUND = mapOf(
            "yugi" to "title/title2e",
            "kaiba" to "title/title_e",
            "joey" to "title/title_1_e",
        )
    }
}
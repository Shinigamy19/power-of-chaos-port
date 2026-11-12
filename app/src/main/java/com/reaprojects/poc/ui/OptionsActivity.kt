package com.reaprojects.poc.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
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
 *  - A hint line lists the keyboard map ([PcInputPresenter]).
 *  - SOUND slider (`op_sound`, anchors decoded at x=222 and x=557, y=417):
 *    tapping OR dragging the track stores the volume in the `poc_audio`
 *    preferences that the duel's audio director reads; the knob follows.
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
        buildUi()
        applyImmersive(true)
    }

    private fun buildUi() {
        root = FrameLayout(this).apply {
            isClickable = true
            contentDescription = "Opciones"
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

        val base = chrome.load("title/op_s_base")
        frameContainer.addView(
            ImageView(this).apply {
                scaleType = ImageView.ScaleType.FIT_XY
                if (base != null) setImageBitmap(wipedBase(base))
            },
            frameParams(OptionFrame.base),
        )

        // MODO TACTIL / MODO PC: the two plates of the original's pair.
        touchPlateView = PlateView(this, "MODO TÁCTIL").apply {
            contentDescription = "Modo táctil"
            setOnClickListener { selectMode(pc = false) }
        }
        pcPlateView = PlateView(this, "MODO PC").apply {
            contentDescription = "Modo PC"
            setOnClickListener { selectMode(pc = true) }
        }
        frameContainer.addView(touchPlateView, frameParams(OptionFrame.touchPlate))
        frameContainer.addView(pcPlateView, frameParams(OptionFrame.pcPlate))
        refreshPlates()

        frameContainer.addView(
            PlateView(this, PcInputPresenter.HINT).apply { flatColor = INK },
            frameParams(OptionFrame.hintRect),
        )

        // Sound slider: the knob position reflects the stored volume.
        // op_sound.bmp is a sheet: two arrow buttons and the thumb (15x21, the
        // third cell), normal on top and pressed below. Only the thumb moves.
        val knob = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            chrome.load("title/op_sound")?.let {
                setImageBitmap(Bitmap.createBitmap(it, OptionFrame.THUMB_X, 0, OptionFrame.KNOB_W.toInt(), OptionFrame.KNOB_H.toInt()))
            }
        }
        frameContainer.addView(knob, frameParams(OptionFrame.knob(volume())))
        knobView = knob

        val track = View(this).apply {
            isClickable = true
            contentDescription = "Volumen"
        }
        frameContainer.addView(
            track,
            frameParams(
                OptionFrame.sliderLeft,
                OptionFrame.sliderY - 30f,
                OptionFrame.sliderRight - OptionFrame.sliderLeft,
                60f,
            ),
        )
        val updateVolume: (Float) -> Unit = { frameX ->
            setVolume(OptionFrame.volumeAt(frameX))
            knobView.layoutParams = frameParams(OptionFrame.knob(volume()))
            knobView.requestLayout()
        }
        track.setOnTouchListener { v, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                    updateVolume(toFrameX(v, ev.x))
                    true
                }
                else -> false
            }
        }
        // Keep the knob itself non-blocking so drags reach the track.
        knob.isClickable = false

        addArt(OptionFrame.back, "title/op_s_back").apply {
            isClickable = true
            contentDescription = "Volver"
            setOnClickListener { finish() }
        }

        // S11.1/T82-followup: the port-only controls the old dialog owned
        // (AI difficulty 1..9 and Joey's Full Deck) are re-integrated as a
        // compact text row inside the plate.
        val gameOptions = gameOptions()
        val levelRow = PlateView(this, "IA: ${gameOptions.level(game)}").apply { flatColor = INK }
        frameContainer.addView(levelRow, frameParams(222f, 443f, 120f, 26f))
        fun refreshLevel() { levelRow.label = "IA: ${gameOptions.level(game)}" }
        fun stepper(text: String, description: String, left: Float, delta: Int) {
            val view = PlateView(this, text).apply {
                flatColor = INK
                contentDescription = description
                setOnClickListener {
                    gameOptions.setLevel(game, gameOptions.level(game) + delta)
                    refreshLevel()
                }
            }
            frameContainer.addView(view, frameParams(left, 443f, 34f, 26f))
        }
        stepper("-", "Bajar dificultad", 346f, -1)
        stepper("+", "Subir dificultad", 384f, 1)

        if (game == "joey") {
            fun deckLabel() = "Full Deck: ${if (gameOptions.fullDeck()) "SI" else "NO"}"
            val fullDeck = PlateView(this, deckLabel()).apply {
                flatColor = INK
                contentDescription = "Full Deck"
                setOnClickListener {
                    gameOptions.setFullDeck(!gameOptions.fullDeck())
                    label = deckLabel()
                }
            }
            frameContainer.addView(fullDeck, frameParams(430f, 443f, 190f, 26f))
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
     * The panel without the labels the original baked in (PANTALLA, the two
     * plates and the bit row): each row of that band is filled with a blend
     * of the parchment on its two sides. Everything else is untouched.
     */
    private fun wipedBase(src: Bitmap): Bitmap {
        val out = src.copy(Bitmap.Config.ARGB_8888, true)
        val region = OptionFrame.clearRegion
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

    /** Maps a view's local x to the 800x600 frame (the container is scaled). */
    private fun toFrameX(view: View, localX: Float): Float {
        val sx = if (frameContainer.scaleX > 0f) frameContainer.scaleX else 1f
        return view.left / sx + localX / sx
    }

    // ------------------------------------------------------------ prefs

    private fun volume(): Float =
        getSharedPreferences(PREFS_AUDIO, MODE_PRIVATE).getFloat(KEY_VOLUME, 0.8f)

    private fun setVolume(value: Float) {
        getSharedPreferences(PREFS_AUDIO, MODE_PRIVATE).edit()
            .putFloat(KEY_VOLUME, value.coerceIn(0f, 1f)).apply()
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
        const val EXTRA_GAME = "game"
        private const val INK = 0xFF4A2410.toInt()
        private const val PREFS_AUDIO = "poc_audio"
        private const val KEY_VOLUME = "volume"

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
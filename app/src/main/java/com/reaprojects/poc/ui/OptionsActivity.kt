package com.reaprojects.poc.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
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
 * Behaviour mapped to the original's settings, reworked per the user's
 * request so the screen matches the PC game's options layout:
 *  - MODALIDAD plate (replaces the old VENTANA/PANTALLA COMPLETA pair): a
 *    single toggle between "Vista mobile" (touch, default) and "Vista PC"
 *    (cursor-driven, like the shipped PC game). The choice is persisted in
 *    `poc_audio` as `pc_view` and the title screen reads it to decide whether
 *    to overlay a cursor.
 *  - The BITCOUNT (16/24/32 bit) row is gone: colour depth belongs to the
 *    platform and is not faked.
 *  - SOUND slider (`op_sound`, anchors decoded at x=222 and x=557, y=417):
 *    tapping OR dragging the track stores the volume in the `poc_audio`
 *    preferences that the duel's audio director reads; the knob follows.
 *  - BACK returns to the title.
 *
 * The AI-difficulty / full-deck controls the old dialog exposed remain
 * launch extras (`--ei ai_level`, `--ez full_deck`), which is how the device
 * harness drives them; they are not part of the original's options screen.
 */
class OptionsActivity : Activity() {

    private lateinit var game: String
    private lateinit var chrome: ChromeArt
    private lateinit var root: FrameLayout
    private lateinit var frameContainer: FrameLayout
    private lateinit var knobView: ImageView
    private lateinit var modalityView: android.widget.TextView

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
        applyImmersive(readFullscreen())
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

        addArt(OptionFrame.base, "title/op_s_base")
        // WINDOW/FULLSCREEN pair replaced by a single MODALIDAD toggle.
        addArt(OptionFrame.window, "title/op_s_window")
        addArt(OptionFrame.full, "title/op_s_full")

        // Modalidad label: shows the active view mode and toggles on tap.
        modalityView = android.widget.TextView(this).apply {
            setTextColor(0xFFE8D9A8.toInt())
            textSize = 13f
            gravity = android.view.Gravity.CENTER
            text = modalityLabel()
            isClickable = true
            contentDescription = "Modalidad"
            setOnClickListener {
                val next = !readPcView()
                writePcView(next)
                text = modalityLabel()
            }
        }
        frameContainer.addView(modalityView, frameParams(219f, 483f, 384f, 25f))

        // Sound slider: the knob position reflects the stored volume.
        val knob = addArt(OptionFrame.knob(volume()), "title/op_sound")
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
        val levelRow = android.widget.TextView(this).apply {
            setTextColor(0xFFE8D9A8.toInt())
            textSize = 12f
            gravity = android.view.Gravity.CENTER
            text = "IA: ${gameOptions.level(game)}"
        }
        frameContainer.addView(levelRow, frameParams(222f, 443f, 120f, 26f))
        fun refreshLevel() { levelRow.text = "IA: ${gameOptions.level(game)}" }
        val minus = android.widget.TextView(this).apply {
            text = " - "
            textSize = 16f
            setTextColor(0xFFE8D9A8.toInt())
            isClickable = true
            contentDescription = "Bajar dificultad"
            setOnClickListener {
                gameOptions.setLevel(game, gameOptions.level(game) - 1)
                refreshLevel()
            }
        }
        frameContainer.addView(minus, frameParams(346f, 443f, 34f, 26f))
        val plus = android.widget.TextView(this).apply {
            text = " + "
            textSize = 16f
            setTextColor(0xFFE8D9A8.toInt())
            isClickable = true
            contentDescription = "Subir dificultad"
            setOnClickListener {
                gameOptions.setLevel(game, gameOptions.level(game) + 1)
                refreshLevel()
            }
        }
        frameContainer.addView(plus, frameParams(384f, 443f, 34f, 26f))

        if (game == "joey") {
            val fullDeck = android.widget.TextView(this).apply {
                textSize = 12f
                setTextColor(0xFFE8D9A8.toInt())
                gravity = android.view.Gravity.CENTER
                text = "Full Deck: ${if (gameOptions.fullDeck()) "SI" else "NO"}"
                isClickable = true
                contentDescription = "Full Deck"
                setOnClickListener {
                    val now = gameOptions.fullDeck()
                    gameOptions.setFullDeck(!now)
                    text = "Full Deck: ${if (!now) "SI" else "NO"}"
                }
            }
            frameContainer.addView(fullDeck, frameParams(430f, 443f, 190f, 26f))
        }

        // Fullscreen toggle kept as a separate immersive control (not part of
        // the Modalidad pair, which is about view mode, not system bars).
        val full = addArt(OptionFrame.full, "title/op_s_full")
        full.isClickable = true
        full.contentDescription = "Pantalla completa"
        full.setOnClickListener {
            val next = !readFullscreen()
            writeFullscreen(next)
            applyImmersive(next)
        }

        // Cursor overlay for "Vista PC" mode: shown only when the user picked
        // PC view. It follows the finger so the rest of the UI keeps its
        // click handlers (the finger becomes the mouse).
        setContentView(root)
        root.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
            if (v === root) applyFrameTransform(root)
        }

        val cursorBitmap = chrome.load("title/cursor") // may be null -> fallback
        val cursor = CursorOverlay.attach(root, cursorBitmap)
        root.setOnTouchListener { _, ev ->
            if (CursorOverlay.isPcViewEnabled(this)) {
                CursorOverlay.move(cursor, ev.x, ev.y)
                CursorOverlay.setVisible(cursor, true)
            } else {
                CursorOverlay.setVisible(cursor, false)
            }
            false // let children handle the touch
        }
    }

    private fun modalityLabel(): String =
        if (readPcView()) "Modalidad: Vista PC" else "Modalidad: Vista mobile"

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

    private fun readFullscreen(): Boolean =
        getSharedPreferences(PREFS_AUDIO, MODE_PRIVATE).getBoolean(KEY_FULLSCREEN, true)

    private fun writeFullscreen(value: Boolean) {
        getSharedPreferences(PREFS_AUDIO, MODE_PRIVATE).edit()
            .putBoolean(KEY_FULLSCREEN, value).apply()
    }

    private fun readPcView(): Boolean =
        getSharedPreferences(PREFS_AUDIO, MODE_PRIVATE).getBoolean(KEY_PC_VIEW, false)

    private fun writePcView(value: Boolean) {
        getSharedPreferences(PREFS_AUDIO, MODE_PRIVATE).edit()
            .putBoolean(KEY_PC_VIEW, value).apply()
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
        private const val PREFS_AUDIO = "poc_audio"
        private const val KEY_VOLUME = "volume"
        private const val KEY_FULLSCREEN = "fullscreen"
        private const val KEY_PC_VIEW = "pc_view"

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
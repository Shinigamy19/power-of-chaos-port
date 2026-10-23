package com.reaprojects.poc.ui


import java.io.File
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.CheckBox
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import kotlin.math.roundToInt

/**
 * Per-game TITLE/MENU screen (S11.1/T11b, art fidelity T12): the
 * original chrome art from the content bundle (fullscreen landscape)
 * with the five original menu entries. Navigation mapping lives in
 * [TitlePresenter] (JVM-tested); this class renders and wires it.
 *
 * Chrome art used per game (verified against the bundle title folders):
 * - background: yugi `title/title2e.bmp` (the full English title screen:
 *   background + logo baked in, per title.txt "jump" entry), kaiba
 *   `title/title_e.bmp`, joey `title/title_1_e.bmp` (all 800x600 24bpp,
 *   stretched to fill - documented simplification of the original 4:3
 *   fullscreen).
 * - logo overlay (top-center, layered over the background): kaiba
 *   `title/titlelogo_e.png` (RGBA alpha) and joey `title/joey_logo.bmp`
 *   (24bpp green-screen, `#00FF00` keyed out through
 *   [ChromeArt.loadColorKey]); yugi needs no overlay because its logo is
 *   already part of `title2e.bmp`.
 * - menu (T12): ONE original block image `title/menu_s_ani0` with all
 *   five Spanish labels baked in (yugi/kaiba 347x240, joey 400x250;
 *   `menu_e_ani0` as pack fallback) rendered at NATIVE aspect - the
 *   original ships no per-entry art, so each entry owns a transparent
 *   hit row over the block sized by [TitlePresenter.rowFor] (measured
 *   text bands), keeping `contentDescription = entry.label` for
 *   accessibility/uiautomator. Press shows the `ani1` glow frame (the
 *   `_d` family is the duel submenu, not a pressed state). When no
 *   block resolves, the previous styled text-button column is kept as
 *   fallback.
 *
 * Layout note (L38 aspect policy): the title screen has no per-axis
 * container transform (only the background is FIT_XY), so aspect-lock
 * = the block container is sized to the bitmap's native ratio and the
 * row views are laid out inside it; no counter-scale is needed. The
 * block keeps the ORIGINAL horizontal proportion of the 800x600 canvas
 * (347/800, 400/800), capped to the height budget left under the logo
 * so the centered column never clips on 16:9 screens.
 *
 * "Modo Duelo" goes through the RPS flow (S11.6) with the persisted
 * options (Opciones: AI difficulty 1..9, Joey-only Full Deck, master
 * mute note wired to the same `poc_audio` key the duel screen uses).
 */
class TitleActivity : Activity() {

    private lateinit var game: String
    private lateinit var presenter: TitlePresenter
    private lateinit var options: GameOptions
    private lateinit var chrome: ChromeArt

    /** dp height the logo overlay occupies in the column (0 when absent). */
    private var logoSpacePx = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        game = intent.getStringExtra(EXTRA_GAME) ?: "yugi"
        presenter = TitlePresenter(game)
        options = gameOptions()
        chrome = ChromeArt(
            listOfNotNull(getExternalFilesDir(null), filesDir).map { File(it, game) },
            Games.chromeDir(game),
        )
        buildUi()
    }

    // ----------------------------------------------------------- layout

    private fun buildUi() {
        val root = FrameLayout(this)

        // Background: the original fullscreen title art (stretched).
        val background = chrome.load(TITLE_BACKGROUND[game] ?: "")
        root.addView(ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            if (background != null) {
                setImageBitmap(background)
            } else {
                setBackgroundColor(0xFF1A1410.toInt())
            }
        })

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }

        // Logo overlay (top-center) layered over the background where it
        // is not already baked in (yugi has none).
        val logoPath = TITLE_LOGO[game]
        val logo = logoPath?.let { chrome.loadColorKey(it) }
        if (logo != null) {
            logoSpacePx = dp(180) + dp(8)
            column.addView(ImageView(this@TitleActivity).apply {
                layoutParams = LinearLayout.LayoutParams(dp(320), dp(180)).apply {
                    gravity = Gravity.CENTER_HORIZONTAL
                    topMargin = dp(8)
                }
                scaleType = ImageView.ScaleType.FIT_CENTER
                setImageBitmap(logo)
            })
        }

        // Original menu block + hit rows; styled text buttons when the
        // pack ships no block art (see the class doc).
        val block = presenter.menuBlock().firstNotNullOfOrNull { chrome.load(it) }
        if (block != null) {
            column.addView(blockView(block))
        } else {
            for (entry in presenter.entries) {
                column.addView(menuView(entry))
            }
        }
        root.addView(
            column,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER,
            ),
        )
        setContentView(root)
    }

    /**
     * The original menu block: one bitmap-sized container at native
     * aspect holding the art plus one transparent hit row per entry
     * (fractions measured from the art's own text bands - see
     * [TitlePresenter]). While a row is pressed the container swaps to
     * the `ani1` glow frame of the same block; releasing restores the
     * static frame and fires the row's click.
     */
    private fun blockView(art: Bitmap): android.view.View {
        val glow = presenter.menuBlockPressed().firstNotNullOfOrNull { chrome.load(it) }

        // Original horizontal proportion of the 800x600 canvas, native
        // aspect kept, capped to the height budget left in the column.
        val dm = resources.displayMetrics
        var width = dm.widthPixels * art.width / 800f
        var height = width * art.height / art.width
        val budget = dm.heightPixels - logoSpacePx - dp(24)
        if (budget > 0 && height > budget) {
            height = budget.toFloat()
            width = height * art.width / art.height
        }

        val image = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setImageBitmap(art)
        }
        val container = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(width.roundToInt(), height.roundToInt()).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                setMargins(0, dp(6), 0, dp(6))
            }
            addView(
                image,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT,
                ),
            )
        }

        for (entry in presenter.entries) {
            val row = presenter.rowFor(entry)
            val topPx = (row.top * height).roundToInt()
            val bottomPx = (row.bottom * height).roundToInt()
            container.addView(
                rowView(entry, image, art, glow),
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    bottomPx - topPx,
                    Gravity.TOP,
                ).apply { topMargin = topPx },
            )
        }
        return container
    }

    /**
     * Invisible hit target of one menu entry: the text label lives in
     * the block art itself, so the label travels as `contentDescription`
     * (accessibility + uiautomator taps by description, verified in T11b
     * device runs).
     */
    @Suppress("ClickableViewAccessibility") // click goes through setOnClickListener
    private fun rowView(
        entry: TitleEntry,
        image: ImageView,
        art: Bitmap,
        glow: Bitmap?,
    ): android.view.View {
        val onClick = android.view.View.OnClickListener { onEntry(entry) }
        return android.view.View(this).apply {
            contentDescription = entry.label
            isClickable = true
            isFocusable = true
            setOnClickListener(onClick)
            if (glow != null) {
                setOnTouchListener { _, event ->
                    when (event.actionMasked) {
                        android.view.MotionEvent.ACTION_DOWN -> image.setImageBitmap(glow)
                        android.view.MotionEvent.ACTION_UP,
                        android.view.MotionEvent.ACTION_CANCEL,
                        -> image.setImageBitmap(art)
                    }
                    // false: the view itself keeps the gesture, so the
                    // click listener still fires on ACTION_UP.
                    false
                }
            }
        }
    }

    /** Styled text-button column: fallback when no block art resolves. */
    private fun menuView(entry: TitleEntry): android.view.View {
        return Button(this).apply {
            text = entry.label
            textSize = 18f
            minHeight = dp(56)
            layoutParams = LinearLayout.LayoutParams(dp(240), dp(60)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                setMargins(dp(10), dp(4), dp(10), dp(4))
            }
            setOnClickListener(android.view.View.OnClickListener { onEntry(entry) })
        }
    }

    // ------------------------------------------------------- navigation

    private fun onEntry(entry: TitleEntry) {
        val launch = options.launchFor(game)
        when (val target = presenter.targetFor(entry)) {
            is TitleTarget.StartRps ->
                RpsActivity.start(this, target.game, launch.aiLevel, launch.fullDeck)
            is TitleTarget.DeckEditor -> DeckEditorActivity.start(this, target.game)
            is TitleTarget.Collection -> CollectionActivity.start(this, target.game)
            is TitleTarget.Options -> showOptionsDialog()
            TitleTarget.Exit -> finish()
        }
    }

    // -------------------------------------------------------- Opciones

    /**
     * Opciones dialog (S11.1): AI difficulty SeekBar 1..9 persisted per
     * game, the original Joey-only "Full Deck" toggle and the master
     * mute note wired to the SAME `poc_audio`/`muted` key the duel screen
     * persists (S7/T7).
     */
    private fun showOptionsDialog() {
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(12), dp(24), dp(12))
        }

        val levelLabel = TextView(this).apply {
            text = "Dificultad IA: ${options.level(game)}"
            textSize = 16f
            gravity = Gravity.CENTER
        }
        content.addView(levelLabel)
        content.addView(SeekBar(this).apply {
            max = GameOptions.MAX_LEVEL - GameOptions.MIN_LEVEL
            progress = options.level(game) - GameOptions.MIN_LEVEL
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                    options.setLevel(game, progress + GameOptions.MIN_LEVEL)
                    levelLabel.text = "Dificultad IA: ${options.level(game)}"
                }

                override fun onStartTrackingTouch(seekBar: SeekBar) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar) = Unit
            })
        })

        // S10 "Full Deck": the original option exists for Joey only.
        if (game == "joey") {
            content.addView(CheckBox(this).apply {
                text = "Full Deck (cartas de los 3 juegos)"
                textSize = 14f
                isChecked = options.fullDeck()
                setOnCheckedChangeListener { _, checked -> options.setFullDeck(checked) }
            })
        }

        // Master mute note: same persisted key the duel screen toggles.
        val audioPrefs = getSharedPreferences(DuelActivity.PREFS_AUDIO, MODE_PRIVATE)
        content.addView(CheckBox(this).apply {
            text = "Silenciar sonido (aplica en los duelos)"
            textSize = 14f
            isChecked = audioPrefs.getBoolean(DuelActivity.KEY_MUTED, false)
            setOnCheckedChangeListener { _, checked ->
                audioPrefs.edit().putBoolean(DuelActivity.KEY_MUTED, checked).apply()
            }
        })

        AlertDialog.Builder(this)
            .setTitle("Opciones")
            .setView(content)
            .setPositiveButton("Cerrar", null)
            .show()
    }

    // ------------------------------------------------------------- misc

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        const val EXTRA_GAME = "game"

        fun start(context: Context, game: String) {
            context.startActivity(
                Intent(context, TitleActivity::class.java).putExtra(EXTRA_GAME, game),
            )
        }

        /** Fullscreen title backgrounds, relative to chrome/<y|k|j>/ (see the class doc). */
        private val TITLE_BACKGROUND = mapOf(
            "yugi" to "title/title2e",
            "kaiba" to "title/title_e",
            "joey" to "title/title_1_e",
        )

        /** Logo overlays; yugi is absent (baked into its background). */
        private val TITLE_LOGO = mapOf(
            "kaiba" to "title/titlelogo_e",
            "joey" to "title/joey_logo",
        )
    }
}

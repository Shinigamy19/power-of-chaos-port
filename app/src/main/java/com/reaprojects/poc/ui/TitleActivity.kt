package com.reaprojects.poc.ui


import java.io.File
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.CheckBox
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView

/**
 * Per-game TITLE/MENU screen (S11.1/T11b): the original chrome art from
 * the content bundle (fullscreen landscape) with the five original menu
 * entries. Navigation mapping lives in [TitlePresenter] (JVM-tested);
 * this class renders and wires it.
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
 * - menu buttons: `title/menu_e_duel.bmp` for "Modo Duelo" in yugi and
 *   kaiba; every other entry (and all of joey's) falls back to a styled
 *   text button - see [TitlePresenter.menuArt].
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

        // Logo overlay (top-center) where the background lacks it.
        val logoPath = TITLE_LOGO[game]
        val logo = logoPath?.let { chrome.loadColorKey(it) }
        if (logo != null) {
            column.addView(ImageView(this@TitleActivity).apply {
                layoutParams = LinearLayout.LayoutParams(dp(320), dp(180)).apply {
                    gravity = Gravity.CENTER_HORIZONTAL
                    topMargin = dp(8)
                }
                scaleType = ImageView.ScaleType.FIT_CENTER
                setImageBitmap(logo)
            })
        }

        for (entry in presenter.entries) {
            column.addView(menuView(entry))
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

    private fun menuView(entry: TitleEntry): android.view.View {
        val art = presenter.menuArt(entry)?.let { chrome.load(it) }
        val onClick = android.view.View.OnClickListener { onEntry(entry) }
        return if (art != null) {
            ImageButton(this).apply {
                layoutParams = LinearLayout.LayoutParams(dp(220), dp(110)).apply {
                    gravity = Gravity.CENTER_HORIZONTAL
                    setMargins(0, dp(4), 0, dp(4))
                }
                scaleType = ImageView.ScaleType.FIT_CENTER
                setImageBitmap(art)
                contentDescription = entry.label
                setOnClickListener(onClick)
            }
        } else {
            Button(this).apply {
                text = entry.label
                textSize = 18f
                minHeight = dp(56)
                layoutParams = LinearLayout.LayoutParams(dp(240), dp(60)).apply {
                    gravity = Gravity.CENTER_HORIZONTAL
                    setMargins(dp(10), dp(4), dp(10), dp(4))
                }
                setOnClickListener(onClick)
            }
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

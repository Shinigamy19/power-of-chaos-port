package com.reaprojects.poc.ui

import android.app.AlertDialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.reaprojects.poc.audio.AudioDirector
import com.reaprojects.poc.audio.SoundBank
import com.reaprojects.poc.data.CollectionStore
import com.reaprojects.poc.data.PackMissingException
import com.reaprojects.poc.data.PackRepository
import com.reaprojects.poc.engine.NativeEngine
import java.io.File

/**
 * Game select, same layout as the web port's: the chosen game's title art
 * fills the screen (plus Kaiba's logo, the only art without a painted name),
 * three game buttons and ENTRAR in a shaded centre column, and options,
 * sound and language in the top-right corner. ENTRAR opens that game's
 * [TitleActivity].
 */
class GameSelectActivity : PortActivity() {

    private lateinit var repo: PackRepository
    private val presenter = GameSelectPresenter()
    private var selected: String? = null
    private var music: AudioDirector? = null
    private var musicGame: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        NativeEngine.ensureLoaded()
        repo = PackRepository(listOfNotNull(getExternalFilesDir(null), filesDir), NativeEngine)
        selected = savedInstanceState?.getString(KEY_SELECTED)
        render()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(KEY_SELECTED, selected)
    }

    override fun onResume() {
        super.onResume()
        if (::repo.isInitialized) render()
    }

    override fun onPause() {
        stopMusic()
        super.onPause()
    }

    private fun playMusic(game: String, muted: Boolean) {
        if (musicGame != game) {
            stopMusic()
            music = AudioDirector(SoundBank(File(repo.packDir(game), "audio/$game"), game))
            musicGame = game
        }
        music?.setMuted(muted)
        music?.onTitle()
    }

    private fun stopMusic() {
        music?.release()
        music = null
        musicGame = null
    }

    /** Where each pack goes, its card pool and which won cards it can use. */
    private fun showInfo(strings: SelectStrings) {
        val collection = CollectionStore(NativeEngine, File(filesDir, "collection.bin"))
        collection.load()
        val lines = mutableListOf("${strings.collection}: ${collection.count()} ${strings.cards}")
        collection.close()
        presenter.columns.forEachIndexed { index, entry ->
            val pool = runCatching { repo.load(entry.game).catalog.size }.getOrNull()
            val status = pool?.let { "$it ${strings.cards}" } ?: strings.packMissing.substringBeforeLast(' ')
            lines += "\n${entry.label} — $status\n${strings.sharing[index]}\n" +
                "${strings.filesGoIn} ${repo.packDir(entry.game).absolutePath}"
        }
        AlertDialog.Builder(this)
            .setMessage(lines.joinToString("\n"))
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    private val audioPrefs get() = getSharedPreferences(DuelActivity.PREFS_AUDIO, MODE_PRIVATE)
    private val uiPrefs get() = getSharedPreferences(GameOptions.PREFS_NAME, MODE_PRIVATE)

    private fun render() {
        val strings = SelectStrings.of(uiPrefs.getString(KEY_LANGUAGE, null))
        val screenW = resources.displayMetrics.widthPixels
        val screenH = resources.displayMetrics.heightPixels
        val game = selected ?: "yugi"
        val chrome = ChromeArt(
            listOfNotNull(getExternalFilesDir(null), filesDir).map { File(it, game) },
            Games.chromeDir(game),
        )
        val root = FrameLayout(this).apply { setBackgroundColor(0xFF2B1A10.toInt()) }

        chrome.load(TitleActivity.TITLE_BACKGROUND[game] ?: "")?.let { art ->
            root.addView(
                ImageView(this).apply {
                    scaleType = ImageView.ScaleType.FIT_XY
                    setImageBitmap(art)
                },
                FrameLayout.LayoutParams(MATCH, MATCH),
            )
        }
        TitlePresenter(game).titleLogoOverlay()?.let(chrome::loadColorKey)?.let { logo ->
            root.addView(
                ImageView(this).apply {
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    setImageBitmap(logo)
                },
                FrameLayout.LayoutParams(screenW * 2 / 5, screenH * 2 / 5, Gravity.TOP or Gravity.CENTER_HORIZONTAL),
            )
        }

        // Positions are the web's, as fractions of its 600-high frame.
        fun y(value: Int) = screenH * value / 600
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(Color.TRANSPARENT, SHADE, SHADE, Color.TRANSPARENT),
            )
            setPadding(0, y(10), 0, y(10))
        }
        for (entry in presenter.columns) {
            column.addView(
                button(entry.label, selected = entry.game == selected) {
                    selected = entry.game
                    render()
                },
                LinearLayout.LayoutParams(screenW * 2 / 5, y(44)).apply { bottomMargin = y(11) },
            )
        }
        val enter = button(if (selected == null) strings.choose else strings.enter, enabled = selected != null) {
            selected?.let(::onEnter)
        }
        column.addView(enter, LinearLayout.LayoutParams(screenW * 3 / 8, y(42)))
        root.addView(
            column,
            FrameLayout.LayoutParams(screenW / 2, WRAP, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {
                topMargin = y(280)
            },
        )

        val muted = audioPrefs.getBoolean(DuelActivity.KEY_MUTED, false)
        val tools = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        playMusic(game, muted)
        listOf(
            button("Info") { showInfo(strings) },
            button(strings.options) { OptionsActivity.start(this, game) },
            button(if (muted) strings.soundOff else strings.soundOn) {
                audioPrefs.edit().putBoolean(DuelActivity.KEY_MUTED, !muted).apply()
                render()
            },
            button(strings.code.uppercase()) {
                uiPrefs.edit().putString(KEY_LANGUAGE, strings.next().code).apply()
                render()
            },
        ).forEach { tool ->
            tool.setPadding(dp(14), 0, dp(14), 0)
            tools.addView(tool, LinearLayout.LayoutParams(WRAP, dp(36)).apply { marginStart = dp(8) })
        }
        root.addView(
            tools,
            FrameLayout.LayoutParams(WRAP, WRAP, Gravity.TOP or Gravity.END).apply {
                setMargins(0, dp(10), dp(10), 0)
            },
        )
        setContentView(root)
    }

    /** The web's `titleButton`: dark plate with a gold edge, gold fill when selected. */
    private fun button(
        label: String,
        selected: Boolean = false,
        enabled: Boolean = true,
        onClick: () -> Unit,
    ) = TextView(this).apply {
        text = label
        textSize = 16f
        gravity = Gravity.CENTER
        typeface = if (selected) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        setTextColor(if (selected) 0xFF241700.toInt() else if (enabled) GOLD_TEXT else GOLD_OFF)
        background = if (selected) {
            GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0xFFF5D76E.toInt(), 0xFFD4AF37.toInt(), 0xFFA87F1A.toInt()),
            ).apply { setStroke(dp(2), 0xFFFFF2B8.toInt()) }
        } else {
            GradientDrawable().apply {
                setColor(0xD1120A04.toInt())
                setStroke(dp(2), if (enabled) 0xFFD4AF37.toInt() else GOLD_OFF)
            }
        }
        isEnabled = enabled
        setOnClickListener { onClick() }
    }

    /** ENTRAR -> the game's title menu; a missing pack stays here. */
    private fun onEnter(game: String) {
        try {
            repo.load(game)
        } catch (e: PackMissingException) {
            val strings = SelectStrings.of(uiPrefs.getString(KEY_LANGUAGE, null))
            AlertDialog.Builder(this)
                .setMessage("${strings.packMissing} ${repo.packDir(game).absolutePath}")
                .setPositiveButton(android.R.string.ok, null)
                .show()
            return
        }
        TitleActivity.start(this, presenter.enterTarget(game).game)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private companion object {
        const val KEY_SELECTED = "selected"
        const val KEY_LANGUAGE = "language"
        const val MATCH = FrameLayout.LayoutParams.MATCH_PARENT
        const val WRAP = FrameLayout.LayoutParams.WRAP_CONTENT
        const val SHADE = 0x8C0A0500.toInt()
        const val GOLD_TEXT = 0xFFFFD700.toInt()
        const val GOLD_OFF = 0xFF8A7A45.toInt()
    }
}

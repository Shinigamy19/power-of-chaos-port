package com.reaprojects.poc.ui

import com.reaprojects.poc.data.PortSettings
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.reaprojects.poc.audio.AudioDirector
import com.reaprojects.poc.audio.SoundBank
import com.reaprojects.poc.data.CollectionStore
import com.reaprojects.poc.data.GameLanguage
import com.reaprojects.poc.data.OpponentProgressStore
import com.reaprojects.poc.data.PackMissingException
import com.reaprojects.poc.data.PackRepository
import com.reaprojects.poc.data.Transfer
import com.reaprojects.poc.engine.NativeEngine
import java.io.File

/**
 * Game select, same layout as the web port's: the chosen game's title art
 * fills the screen (plus Kaiba's logo, the only art without a painted name),
 * three game buttons and ENTRAR in a shaded centre column, and settings,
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

    private val theme get() = GameTheme.of(selected ?: "yugi")
    private val language get() = SelectStrings.of(uiPrefs.getString(KEY_LANGUAGE, null)).code

    private fun chromeFor(game: String) = ChromeArt(
        listOfNotNull(getExternalFilesDir(null), filesDir).map { File(it, game) },
        Games.chromeDir(game),
    )

    private fun panel(title: String) = ThemedPanel(this, theme, chromeFor(theme.game), title)

    private fun message(title: String, text: String) =
        panel(title).apply { text(text) }.button(AboutStrings.of(language).close).show()

    /** Where each pack goes, its card pool and which won cards it can use; and who made this. */
    private fun showInfo(strings: SelectStrings) {
        val about = AboutStrings.of(strings.code)
        val collection = CollectionStore(NativeEngine, File(filesDir, "collection.bin"))
        collection.load()
        val owned = collection.count()
        collection.close()
        val panel = panel("Info")
        panel.tabs(listOf(about.games, about.creator)) { tab ->
            if (tab == 0) {
                panel.heading("${strings.collection}: $owned ${strings.cards}")
                presenter.columns.forEachIndexed { index, entry ->
                    val pool = runCatching { repo.load(entry.game).catalog.size }.getOrNull()
                    val status = pool?.let { "$it ${strings.cards}" } ?: strings.packMissing.substringBeforeLast(' ')
                    panel.heading("${entry.label} — $status")
                    panel.text("${strings.sharing[index]}\n${strings.filesGoIn} ${repo.packDir(entry.game).absolutePath}", size = 12f)
                }
            } else {
                panel.heading("${about.madeBy} ${AboutStrings.AUTHOR}")
                panel.text(about.notice)
                panel.row(about.github) { open(AboutStrings.AUTHOR_URL) }
                panel.heading(about.donate)
                if (AboutStrings.DONATE_URL.isEmpty()) {
                    panel.text(about.donateSoon)
                } else {
                    panel.text(about.donateText)
                    panel.row(about.donate) { open(AboutStrings.DONATE_URL) }
                }
            }
        }
        panel.button(about.close).show()
    }

    private fun open(url: String) {
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            .onFailure { Toast.makeText(this, url, Toast.LENGTH_LONG).show() }
    }

    private val syncStrings get() = SyncStrings.of(SelectStrings.of(uiPrefs.getString(KEY_LANGUAGE, null)).code)

    private fun showSync() {
        val strings = syncStrings
        val panel = panel(strings.sync)
        fun action(label: String, run: () -> Unit) = panel.row(label) {
            panel.dismiss()
            run()
        }
        action(strings.loadFiles) {
            pick(Intent.ACTION_OPEN_DOCUMENT, REQUEST_PACKS) { putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true) }
        }
        action(strings.howTo) { message(strings.howTo, strings.guide) }
        action(strings.save) {
            pick(Intent.ACTION_CREATE_DOCUMENT, REQUEST_SAVE) { putExtra(Intent.EXTRA_TITLE, SAVE_NAME) }
        }
        action(strings.restore) {
            panel(strings.restore).apply { text(strings.overwrite) }
                .button(getString(android.R.string.cancel))
                .button(getString(android.R.string.ok)) { pick(Intent.ACTION_OPEN_DOCUMENT, REQUEST_RESTORE) {} }
                .show()
        }
        panel.button(AboutStrings.of(language).close).show()
    }

    /** The system file picker; it lists Google Drive among its locations. */
    private fun pick(action: String, request: Int, extras: Intent.() -> Unit) {
        val intent = Intent(action).addCategory(Intent.CATEGORY_OPENABLE).setType("application/zip").apply(extras)
        startActivityForResult(intent, request)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK || data == null) return
        val clip = data.clipData
        val uris = if (clip != null) (0 until clip.itemCount).map { clip.getItemAt(it).uri } else listOfNotNull(data.data)
        val strings = syncStrings
        val progressPrefs = getSharedPreferences(OpponentProgressStore.PREFS_NAME, MODE_PRIVATE)
        val busy = panel(strings.sync).apply { text(strings.working) }.show(cancelable = false)
        // Packs are hundreds of megabytes and Drive is remote: never on the main thread.
        Thread {
            val message = runCatching {
                when (requestCode) {
                    REQUEST_PACKS -> {
                        val root = getExternalFilesDir(null) ?: filesDir
                        val games = uris.flatMap { uri ->
                            contentResolver.openInputStream(uri)!!.use { Transfer.importPacks(it, root) }
                        }
                        check(games.isNotEmpty())
                        "${strings.installed}: ${games.joinToString()}"
                    }
                    REQUEST_SAVE -> {
                        val counters = progressPrefs.all.mapNotNull { (key, value) -> (value as? Int)?.let { key to it } }
                        contentResolver.openOutputStream(uris.first(), "wt")!!.use {
                            Transfer.exportProgress(it, filesDir, counters.toMap())
                        }
                        strings.saved
                    }
                    else -> {
                        val counters = contentResolver.openInputStream(uris.first())!!.use {
                            checkNotNull(Transfer.importProgress(it, filesDir))
                        }
                        progressPrefs.edit().clear().apply { counters.forEach { (k, v) -> putInt(k, v) } }.apply()
                        strings.restored
                    }
                }
            }.getOrElse { strings.failed }
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                busy.dismiss()
                Toast.makeText(this, message, Toast.LENGTH_LONG).show()
                stopMusic()
                render()
            }
        }.start()
    }

    override val followsAspect: Boolean = false

    /** Each row shows its value; tapping it moves to the next one. */
    private fun showSettings() {
        val text = SettingsStrings.of(language)
        val panel = panel(text.title)
        val states = ArrayList<TextView>()
        fun values(): List<String> {
            loadPortSettings(this)
            return listOf(
                if (PortSettings.originalAspect) text.original else text.stretched,
                if (PortSettings.frameRate == 0) text.screen else PortSettings.frameRate.toString(),
                "${PortSettings.speed}×",
                if (PortSettings.quickPlay) text.on else text.off,
            )
        }
        val names = listOf(text.aspect, text.frameRate, text.speed, text.quickPlay)
        values().forEachIndexed { row, value ->
            states += panel.row(names[row], value) {
                val edit = uiPrefs.edit()
                when (row) {
                    0 -> edit.putBoolean("original_aspect", !PortSettings.originalAspect)
                    1 -> {
                        val rates = PortSettings.FRAME_RATES
                        edit.putInt("frame_rate", rates[(rates.indexOf(PortSettings.frameRate) + 1) % rates.size])
                    }
                    2 -> edit.putInt("speed", 3 - PortSettings.speed)
                    else -> edit.putBoolean("quick_play", !PortSettings.quickPlay)
                }
                edit.apply()
                values().forEachIndexed { index, now -> states[index].text = now }
            }
        }
        panel.button(AboutStrings.of(language).close).show()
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
            button(SettingsStrings.of(strings.code).title) { showSettings() },
            button(if (muted) strings.soundOff else strings.soundOn) {
                audioPrefs.edit().putBoolean(DuelActivity.KEY_MUTED, !muted).apply()
                render()
            },
            button(strings.code.uppercase()) {
                uiPrefs.edit().putString(KEY_LANGUAGE, strings.next().code).apply()
                GameLanguage.current = GameLanguage.of(strings.next().code)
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
        val corner = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf(
            button(syncStrings.sync) { showSync() },
            button("Info") { showInfo(strings) },
        ).forEach { tool ->
            tool.setPadding(dp(14), 0, dp(14), 0)
            corner.addView(tool, LinearLayout.LayoutParams(WRAP, dp(36)).apply { marginEnd = dp(8) })
        }
        root.addView(
            corner,
            FrameLayout.LayoutParams(WRAP, WRAP, Gravity.BOTTOM or Gravity.START).apply {
                setMargins(dp(10), 0, 0, dp(10))
            },
        )
        setContentView(root)
    }

    /** The web's `titleButton` in the selected game's colours; lit when selected. */
    private fun button(
        label: String,
        selected: Boolean = false,
        enabled: Boolean = true,
        onClick: () -> Unit,
    ) = TextView(this).apply {
        text = label
        textSize = 16f
        gravity = Gravity.CENTER
        typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        setTextColor(if (selected) theme.textOnLit else if (enabled) theme.accent else GREY)
        background = theme.plate(resources.displayMetrics.density, lit = selected, enabled = enabled)
        isEnabled = enabled
        setOnClickListener { onClick() }
    }

    /** ENTRAR -> the game's title menu; a missing pack stays here. */
    private fun onEnter(game: String) {
        try {
            repo.load(game)
        } catch (e: PackMissingException) {
            val strings = SelectStrings.of(uiPrefs.getString(KEY_LANGUAGE, null))
            message("Info", "${strings.packMissing} ${repo.packDir(game).absolutePath}")
            return
        }
        TitleActivity.start(this, presenter.enterTarget(game).game)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private companion object {
        const val KEY_SELECTED = "selected"
        const val KEY_LANGUAGE = "language"
        const val REQUEST_PACKS = 1
        const val REQUEST_SAVE = 2
        const val REQUEST_RESTORE = 3
        const val SAVE_NAME = "poc-progress.zip"
        const val MATCH = FrameLayout.LayoutParams.MATCH_PARENT
        const val WRAP = FrameLayout.LayoutParams.WRAP_CONTENT
        const val SHADE = 0x8C0A0500.toInt()
        const val GREY = 0xFF9A917C.toInt()
    }
}

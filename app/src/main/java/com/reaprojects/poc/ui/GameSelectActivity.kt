package com.reaprojects.poc.ui

import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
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
import com.reaprojects.poc.data.OpponentProgressStore
import com.reaprojects.poc.data.PackMissingException
import com.reaprojects.poc.data.PackRepository
import com.reaprojects.poc.data.Transfer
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

    private val syncStrings get() = SyncStrings.of(SelectStrings.of(uiPrefs.getString(KEY_LANGUAGE, null)).code)

    private fun showSync() {
        val strings = syncStrings
        AlertDialog.Builder(this)
            .setTitle(strings.sync)
            .setItems(arrayOf(strings.loadFiles, strings.howTo, strings.save, strings.restore)) { _, item ->
                when (item) {
                    0 -> pick(Intent.ACTION_OPEN_DOCUMENT, REQUEST_PACKS) {
                        putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                    }
                    1 -> AlertDialog.Builder(this)
                        .setTitle(strings.howTo)
                        .setMessage(strings.guide)
                        .setPositiveButton(android.R.string.ok, null)
                        .show()
                    2 -> pick(Intent.ACTION_CREATE_DOCUMENT, REQUEST_SAVE) {
                        putExtra(Intent.EXTRA_TITLE, SAVE_NAME)
                    }
                    else -> AlertDialog.Builder(this)
                        .setMessage(strings.overwrite)
                        .setPositiveButton(android.R.string.ok) { _, _ -> pick(Intent.ACTION_OPEN_DOCUMENT, REQUEST_RESTORE) {} }
                        .setNegativeButton(android.R.string.cancel, null)
                        .show()
                }
            }
            .show()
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
        val busy = AlertDialog.Builder(this).setMessage(strings.working).setCancelable(false).show()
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
        root.addView(
            button(syncStrings.sync) { showSync() }.apply { setPadding(dp(14), 0, dp(14), 0) },
            FrameLayout.LayoutParams(WRAP, dp(36), Gravity.BOTTOM or Gravity.START).apply {
                setMargins(dp(10), 0, 0, dp(10))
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
        const val REQUEST_PACKS = 1
        const val REQUEST_SAVE = 2
        const val REQUEST_RESTORE = 3
        const val SAVE_NAME = "poc-progress.zip"
        const val MATCH = FrameLayout.LayoutParams.MATCH_PARENT
        const val WRAP = FrameLayout.LayoutParams.WRAP_CONTENT
        const val SHADE = 0x8C0A0500.toInt()
        const val GOLD_TEXT = 0xFFFFD700.toInt()
        const val GOLD_OFF = 0xFF8A7A45.toInt()
    }
}

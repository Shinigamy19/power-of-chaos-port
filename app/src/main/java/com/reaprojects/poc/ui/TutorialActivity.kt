package com.reaprojects.poc.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.TextView
import com.reaprojects.poc.audio.AudioDirector
import com.reaprojects.poc.audio.SoundBank
import com.reaprojects.poc.data.GameClock
import com.reaprojects.poc.data.GameLanguage
import com.reaprojects.poc.data.GameText.tr
import com.reaprojects.poc.data.PackRepository
import com.reaprojects.poc.engine.NativeEngine
import java.io.File

/**
 * Tutorial mode: the original's menu (art, help bubble, portrait, music) and its lessons,
 * played one record per native tick. The lesson texts, art and scripts are the user's own
 * content pack (`<pack>/chrome/<y|k>/tutorial` and `file/tutorialN.ydr`); without them the
 * screen says so. The lessons that move cards on the board are not drawn yet: their records
 * are skipped, the narration still plays.
 */
class TutorialActivity : PortActivity(), TutorialView.Listener {

    companion object {
        const val EXTRA_GAME = "game"
        fun start(context: Context, game: String) {
            context.startActivity(Intent(context, TutorialActivity::class.java).putExtra(EXTRA_GAME, game))
        }
    }

    private lateinit var game: String
    private var art: TutorialArt? = null
    private var view: TutorialView? = null
    private var runner: TutorialRunner? = null
    private var music: AudioDirector? = null
    private val handler = Handler(Looper.getMainLooper())

    private val tick = object : Runnable {
        override fun run() {
            val v = view ?: return
            val r = runner
            if (r == null) {
                v.tickMenu()
            } else {
                r.tick()
                v.tickLesson()
                if (r.finished) {
                    showMenu()
                    return
                }
            }
            handler.postDelayed(this, GameClock.delay(TICK_MS))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        game = intent.getStringExtra(EXTRA_GAME) ?: "yugi"
        art = loadArt()
        if (art == null) {
            setContentView(
                TextView(this).apply {
                    text = if (tutorialCount(game) == 0) {
                        tr("El modo Tutorial no está disponible para este juego: falta el guion del original.")
                    } else {
                        tr("Falta el guion del tutorial en el content pack.")
                    }
                    textSize = 18f
                    setPadding(48, 48, 48, 48)
                    setOnClickListener { finish() }
                },
            )
            return
        }
        showMenu()
    }

    override fun onResume() {
        super.onResume()
        if (art == null) return
        val repo = PackRepository(listOfNotNull(getExternalFilesDir(null), filesDir), NativeEngine)
        val director = AudioDirector(SoundBank(File(repo.packDir(game), "audio/$game"), game))
        director.setMuted(getSharedPreferences(DuelActivity.PREFS_AUDIO, MODE_PRIVATE).getBoolean(DuelActivity.KEY_MUTED, false))
        director.onTutorialMenu()
        music = director
        handler.removeCallbacks(tick)
        handler.post(tick)
    }

    override fun onPause() {
        handler.removeCallbacks(tick)
        music?.release()
        music = null
        super.onPause()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (runner != null) showMenu() else super.onBackPressed()
    }

    // ------------------------------------------------------------------ pack

    private fun packDir(): File =
        PackRepository(listOfNotNull(getExternalFilesDir(null), filesDir), NativeEngine).packDir(game)

    private fun chromeDir(): File = File(packDir(), "chrome/${Games.chromeDir(game)}")

    private fun layout(name: String): TutorialLayout? =
        File(chromeDir(), "tutorial/$name").takeIf { it.isFile }?.let { TutorialLayout.parse(it.readBytes()) }

    private fun dlgTable(): DlgTable? {
        val bin = File(packDir(), "chrome/bin#")
        val text = File(bin, "dlg_text${GameLanguage.current.table}.bin")
        val index = File(bin, "dlg_indx${GameLanguage.current.table}.bin")
        return if (text.isFile && index.isFile) DlgTable(text.readBytes(), index.readBytes()) else null
    }

    private fun loadArt(): TutorialArt? {
        if (tutorialCount(game) == 0) return null
        val menu = layout("menu.txt") ?: return null
        val popup = layout("popup.txt") ?: return null
        val table = dlgTable() ?: return null
        val chrome = ChromeArt(listOf(packDir()), Games.chromeDir(game))
        return TutorialArt(chrome, menu, popup, layout("bustup_l.txt"), layout("bustup_r.txt")) { table.line(it) }
    }

    // ------------------------------------------------------------------ screens

    private fun showMenu() {
        val a = art ?: return
        handler.removeCallbacks(tick)
        runner = null
        view = TutorialView(this, a, game).also {
            it.listener = this
            setContentView(it)
        }
        handler.post(tick)
    }

    override fun onChoose(index: Int) {
        val a = art ?: return
        if (index == view?.endIndex) {
            finish()
            return
        }
        val ydr = File(chromeDir(), "file/tutorial${index + 1}.ydr")
        val table = dlgTable()
        if (!ydr.isFile || table == null) return
        val lesson = TutorialView(this, a, game, lessonMode = true)
        val back = layout("back.txt")
        runner = TutorialRunner(parseTutorialYdr(ydr.readBytes()), table, lesson.stage) { n ->
            lesson.lessonBackground = if (back != null && n in 1..back.size) a.background(back, n - 1) else null
        }
        view = lesson
        setContentView(lesson)
    }
}

private const val TICK_MS = 1000L / 30

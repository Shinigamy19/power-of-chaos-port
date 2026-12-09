package com.reaprojects.poc.ui

import com.reaprojects.poc.data.GameClock
import com.reaprojects.poc.data.GameText.tr
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.io.File

/**
 * Modo Tutorial: menú de guiones + reproducción guiada.
 *
 * Los guiones y textos son assets originales del juego: se leen del content
 * pack del usuario en `<pack>/chrome/<y|k|j>/tutorial/` (packbuild.py incluye
 * todo el árbol del tutorial bajo chrome/). Sin pack, mensaje honesto.
 */
class TutorialActivity : PortActivity() {

    companion object {
        const val EXTRA_GAME = "game"
        fun start(context: Context, game: String) {
            val i = Intent(context, TutorialActivity::class.java)
            i.putExtra(EXTRA_GAME, game)
            context.startActivity(i)
        }
    }

    private lateinit var game: String
    private lateinit var root: LinearLayout
    private var playIndex = -1
    private var player: TutorialPlayer? = null
    private var bustView: ImageView? = null
    private var textView: TextView? = null
    private val handler = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            val p = player ?: return
            p.tick(100.0)
            if (!p.finished) handler.postDelayed(this, GameClock.delay(100L))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        game = intent.getStringExtra(EXTRA_GAME) ?: "yugi"
        root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        setContentView(root)
        showMenu()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    /** Raíz del pack del juego (`<files>/<game>`). */
    private fun packDir(): File = File(getExternalFilesDir(null) ?: filesDir, game)

    /** Directorio de arte del tutorial en el pack (`chrome/<y|k|j>/tutorial`). */
    private fun tutorialDir(): File = File(packDir(), "chrome/${game.first()}/tutorial")

    /** Guion .ydr: el pack conserva `y\\file\\tutorialN.ydr`. */
    private fun scriptFile(n: Int): File = File(packDir(), "chrome/${game.first()}/file/tutorial$n.ydr")

    /** Tablas DLG en español: `bin#\\dlg_{text,indx}spa.bin` bajo chrome/. */
    private fun dlgTextFile(): File = File(packDir(), "chrome/bin#/dlg_text${com.reaprojects.poc.data.GameLanguage.current.table}.bin")
    private fun dlgIndexFile(): File = File(packDir(), "chrome/bin#/dlg_indx${com.reaprojects.poc.data.GameLanguage.current.table}.bin")

    private fun showMenu() {
        handler.removeCallbacksAndMessages(null)
        player = null
        playIndex = -1
        root.removeAllViews()
        val title = TextView(this).apply {
            text = tr("Modo Tutorial - %s", game)
            textSize = 20f
            setPadding(16, 16, 16, 8)
        }
        root.addView(title)
        val count = tutorialCount(game)
        if (count == 0) {
            root.addView(TextView(this).apply {
                text = tr("El modo Tutorial no está disponible para este juego: falta el guion del original.")
                setPadding(16, 8, 16, 8)
            })
        }
        for (i in 1..count) {
            root.addView(Button(this).apply {
                text = "Tutorial $i"
                setOnClickListener { startTutorial(i) }
            })
        }
        root.addView(Button(this).apply {
            text = tr("Atrás")
            setOnClickListener { finish() }
        })
    }

    private fun startTutorial(n: Int) {
        val ydr = scriptFile(n)
        val textFile = dlgTextFile()
        val indexFile = dlgIndexFile()
        if (!ydr.isFile || !textFile.isFile || !indexFile.isFile) {
            showMenu()
            root.addView(TextView(this).apply {
                text = tr("Falta el guion del tutorial en el content pack.")
                setPadding(16, 8, 16, 8)
            })
            return
        }
        val records = parseTutorialYdr(ydr.readBytes())
        val table = DlgTable(textFile.readBytes(), indexFile.readBytes())
        playIndex = n
        root.removeAllViews()

        val header = TextView(this).apply {
            text = "Tutorial $n"
            textSize = 18f
            setPadding(16, 12, 16, 4)
        }
        root.addView(header)
        bustView = ImageView(this).apply {
            adjustViewBounds = true
            scaleType = ImageView.ScaleType.FIT_CENTER
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 2f,
            )
        }
        root.addView(bustView)
        textView = TextView(this).apply {
            textSize = 14f
            setPadding(16, 8, 16, 8)
        }
        val scroll = ScrollView(this).apply { addView(textView) }
        root.addView(scroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 2f,
        ))
        val advance = Button(this).apply {
            text = tr("Continuar")
            setOnClickListener {
                player?.advance()
                refresh()
            }
        }
        root.addView(advance)
        root.addView(Button(this).apply {
            text = tr("Atrás")
            setOnClickListener { showMenu() }
        })

        player = TutorialPlayer(records, table, object : TutorialPresenter {
            override fun showBust(side: Int) {
                val rel = if (side == 0) "tutorial/bustup/yugi_t_l01" else "tutorial/bustup/yugi_t_r01"
                bustView?.setImageBitmap(loadChromeBmp(rel))
            }

            override fun showText(id: Int, row: Int, line: String) {
                textView?.text = line.replace(Regex("@."), "").replace("<HR>", "\n\n")
            }

            override fun moveCursor(x: Int, y: Int, ticks: Int, side: Int) = Unit
            override fun stopCursor() = Unit

            override fun clear() {
                bustView?.setImageBitmap(null)
                textView?.text = ""
            }

            override fun panel(ref: Int, param: Int) = Unit

            override fun finish() {
                textView?.text = tr("Fin del tutorial.")
            }
        })
        player?.next()
        refresh()
        handler.postDelayed(tick, GameClock.delay(100L))
    }

    /** Empuja al texto el estado tras cada avance (la vista la dibuja el player). */
    private fun refresh() {
        val p = player ?: return
        if (p.finished) handler.removeCallbacks(tick)
    }

    private fun loadChromeBmp(rel: String): android.graphics.Bitmap? {
        for (ext in listOf("bmp", "png")) {
            val f = File(tutorialDir().parentFile?.parentFile, "$rel.$ext")
            if (f.isFile) return BitmapFactory.decodeFile(f.absolutePath)
        }
        return null
    }
}

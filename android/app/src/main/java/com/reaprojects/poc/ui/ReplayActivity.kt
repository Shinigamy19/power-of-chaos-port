package com.reaprojects.poc.ui

import com.reaprojects.poc.data.GameText.tr
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ScrollView
import android.widget.TextView
import com.reaprojects.poc.R
import java.io.File

/**
 * S22.1: minimal replay viewer. Lists the replay files saved by the
 * end-of-duel flow (packDir/<game>/replay/replay_*.txt) and shows the
 * selected one's contents. Full playback (re-driving the duel) is a
 * declared follow-up; this proves the save round-trips.
 */
class ReplayActivity : PortActivity() {

    companion object {
        const val EXTRA_GAME = "game"
        fun start(context: Context, game: String) {
            val i = Intent(context, ReplayActivity::class.java)
            i.putExtra(EXTRA_GAME, game)
            context.startActivity(i)
        }
    }

    private lateinit var game: String
    private lateinit var list: ListView
    private lateinit var detail: TextView
    private var selectedFile: File? = null
    private var files: List<File> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        game = intent.getStringExtra(EXTRA_GAME) ?: "yugi"
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        val title = TextView(this).apply {
            text = tr("Modo Repeticion - %s", game)
            textSize = 20f
            setPadding(16, 16, 16, 8)
        }
        root.addView(title)
        list = ListView(this)
        root.addView(list, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        detail = TextView(this).apply {
            textSize = 12f
            setPadding(16, 8, 16, 16)
        }
        val scroll = ScrollView(this).apply { addView(detail) }
        root.addView(scroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        val playBtn = android.widget.Button(this).apply {
            text = tr("Reproducir")
            setOnClickListener {
                val f = selectedFile ?: return@setOnClickListener
                val i = Intent(this@ReplayActivity, DuelActivity::class.java)
                i.putExtra(DuelActivity.EXTRA_GAME, game)
                i.putExtra(DuelActivity.EXTRA_REPLAY_FILE, f.absolutePath)
                i.putExtra(DuelActivity.EXTRA_AI_LEVEL, 1)
                startActivity(i)
            }
        }
        root.addView(playBtn)
        // Salida explícita del modo repetición: sin esto sólo el gesto/tecla
        // de atrás del sistema permitía volver, y el usuario quedaba atrapado.
        val backBtn = android.widget.Button(this).apply {
            text = tr("Atrás")
            setOnClickListener { finish() }
        }
        root.addView(backBtn)
        setContentView(root)

        refresh()
    }

    private fun replayDir(): File {
        val base = getExternalFilesDir(null) ?: filesDir
        return File(base, "$game/replay")
    }

    private fun refresh() {
        val dir = replayDir()
        files = dir.listFiles { f -> f.name.startsWith("replay_") && f.name.endsWith(".txt") }
            ?.sortedByDescending { it.lastModified() } ?: emptyList()
        list.adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1,
            files.map { it.name })
        list.setOnItemClickListener { _, _, pos, _ ->
            selectedFile = files[pos]
            detail.text = try { files[pos].readText(Charsets.UTF_8) } catch (e: Exception) { e.message }
        }
    }
}

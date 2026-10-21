package com.reaprojects.poc.ui

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.reaprojects.poc.data.CollectionStore
import com.reaprojects.poc.data.PackMissingException
import com.reaprojects.poc.data.PackRepository
import com.reaprojects.poc.engine.NativeEngine
import java.io.File

/**
 * Game / opponent select: one big button per content pack (Yugi, Kaiba,
 * Joey) showing the pack's catalog size, plus the size of the single
 * SHARED collection (S10). Tapping a pack starts a duel through
 * [DuelActivity]. A missing bundle produces a clear error dialog stating
 * the expected on-device path.
 */
class GameSelectActivity : Activity() {

    private lateinit var collection: CollectionStore
    private lateinit var repo: PackRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        NativeEngine.ensureLoaded()
        collection = CollectionStore(NativeEngine, File(filesDir, "collection.bin")).also { it.load() }
        repo = PackRepository(getExternalFilesDir(null) ?: filesDir, NativeEngine)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(48), dp(24), dp(48), dp(24))
        }
        root.addView(TextView(this).apply {
            text = "Power of Chaos"
            textSize = 34f
            gravity = Gravity.CENTER
        })
        root.addView(TextView(this).apply {
            text = "Colección compartida: ${collection.count()} cartas"
            textSize = 16f
            gravity = Gravity.CENTER
        })

        for ((game, label) in GAMES) {
            val catalogSize = runCatching { repo.load(game).catalog.size }.getOrNull()
            root.addView(Button(this).apply {
                text = if (catalogSize != null) {
                    "$label\n$catalogSize cartas · Colección: ${collection.count()}"
                } else {
                    "$label\n(sin content pack en ${repo.packDir(game).absolutePath})"
                }
                textSize = 18f
                minHeight = dp(120)
                setOnClickListener { onGameChosen(game) }
            })
        }
        setContentView(root)
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::collection.isInitialized) collection.close()
    }

    private fun onGameChosen(game: String) {
        try {
            repo.load(game)
        } catch (e: PackMissingException) {
            AlertDialog.Builder(this)
                .setTitle("Content pack faltante")
                .setMessage(e.message)
                .setPositiveButton("Cerrar", null)
                .show()
            return
        }
        DuelActivity.start(this, game)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        private val GAMES = listOf(
            "yugi" to "Yugi the Destiny",
            "kaiba" to "Kaiba the Revenge",
            "joey" to "Joey the Passion",
        )
    }
}

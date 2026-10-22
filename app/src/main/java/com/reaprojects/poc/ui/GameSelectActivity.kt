package com.reaprojects.poc.ui

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import com.reaprojects.poc.data.CollectionStore
import com.reaprojects.poc.data.PackMissingException
import com.reaprojects.poc.data.PackRepository
import com.reaprojects.poc.deck.DeckStatus
import com.reaprojects.poc.deck.DeckStore
import com.reaprojects.poc.deck.DeckValidator
import com.reaprojects.poc.engine.NativeEngine
import java.io.File

/**
 * Game / opponent select (S6/S10): one column per content pack (Yugi,
 * Kaiba, Joey) with the shared collection count, the per-game deck status
 * line ("Mazo: 40 cartas ✓" / "Sin mazo…" / "Mazo inválido: <motivo>"),
 * a "Dificultad IA" SeekBar 1..9 (default 5, persisted per game), the
 * Joey-only "Full Deck" toggle (persisted), and buttons into the deck
 * editor, the collection screen and a duel. Option logic lives in
 * [GameOptions] (JVM-tested); this class wires Android to it.
 */
class GameSelectActivity : Activity() {

    private lateinit var collection: CollectionStore
    private lateinit var repo: PackRepository
    private lateinit var options: GameOptions
    private lateinit var deckStore: DeckStore
    private lateinit var collectionLine: TextView

    private val statusViews = LinkedHashMap<String, TextView>()
    private val packOk = LinkedHashMap<String, Boolean>()
    private val maskCache = LinkedHashMap<String, Map<Int, Int>>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        NativeEngine.ensureLoaded()
        collection = CollectionStore(NativeEngine, File(filesDir, "collection.bin")).also { it.load() }
        repo = PackRepository(listOfNotNull(getExternalFilesDir(null), filesDir), NativeEngine)
        deckStore = DeckStore.forApp(filesDir)

        val prefs = getSharedPreferences(GameOptions.PREFS_NAME, MODE_PRIVATE)
        options = GameOptions(
            readInt = { key ->
                if (prefs.contains(key)) prefs.getInt(key, GameOptions.DEFAULT_LEVEL) else null
            },
            writeInt = { key, value -> prefs.edit().putInt(key, value).apply() },
            readBoolean = { key ->
                if (prefs.contains(key)) prefs.getBoolean(key, false) else null
            },
            writeBoolean = { key, value -> prefs.edit().putBoolean(key, value).apply() },
        )
        buildUi()
    }

    override fun onResume() {
        super.onResume()
        if (::collection.isInitialized) {
            collectionLine.text = "Colección compartida: ${collection.count()} cartas"
            refreshDeckStatuses()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::collection.isInitialized) collection.close()
    }

    // --------------------------------------------------------------- layout

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(8), dp(16), dp(8))
        }
        root.addView(TextView(this).apply {
            text = "Power of Chaos"
            textSize = 26f
            gravity = Gravity.CENTER
        })
        collectionLine = TextView(this).apply {
            text = "Colección compartida: ${collection.count()} cartas"
            textSize = 14f
            gravity = Gravity.CENTER
        }
        root.addView(collectionLine)

        val columns = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f,
            )
        }
        for ((game, label) in Games.ALL) {
            columns.addView(buildColumn(game, label))
        }
        root.addView(columns)
        setContentView(root)
        refreshDeckStatuses()
    }

    private fun buildColumn(game: String, label: String): View {
        val catalogSize = runCatching { repo.load(game).catalog.size }.getOrNull()
        packOk[game] = catalogSize != null

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
            setPadding(dp(6), 0, dp(6), 0)
        }
        column.addView(TextView(this).apply {
            text = label
            textSize = 16f
            gravity = Gravity.CENTER
        })
        column.addView(TextView(this).apply {
            text = if (catalogSize != null) {
                "$catalogSize cartas"
            } else {
                "(sin content pack en ${repo.packDir(game).absolutePath})"
            }
            textSize = 11f
            gravity = Gravity.CENTER
        })
        // Make the forward-sharing explicit (S10): Kaiba already includes
        // Yugi's cards in its default pool - no toggle needed there.
        column.addView(TextView(this).apply {
            text = when (game) {
                "yugi" -> "Ganadas aquí: usables en Kaiba y Joey"
                "kaiba" -> "Incluye las cartas de Yugi que ganes"
                else -> "Incluye cartas de Yugi y Kaiba (Full Deck amplía a todas)"
            }
            textSize = 11f
            gravity = Gravity.CENTER
            alpha = 0.75f
        })

        val status = TextView(this).apply { textSize = 12f; gravity = Gravity.CENTER }
        statusViews[game] = status
        column.addView(status)

        // Dificultad IA: 1..9, default 5, persisted per game.
        val levelLabel = TextView(this).apply {
            text = "Dificultad IA: ${options.level(game)}"
            textSize = 13f
            gravity = Gravity.CENTER
        }
        column.addView(levelLabel)
        column.addView(SeekBar(this).apply {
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

        // S10 "Full Deck": original Joey option, union pool for rewards.
        if (game == "joey") {
            column.addView(CheckBox(this).apply {
                text = "Full Deck (cartas de los 3 juegos)"
                textSize = 12f
                isChecked = options.fullDeck()
                setOnCheckedChangeListener { _, checked -> options.setFullDeck(checked) }
            })
        }

        column.addView(Button(this).apply {
            text = "Jugar"
            textSize = 14f
            minHeight = dp(48)
            setOnClickListener { onGameChosen(game) }
        })
        column.addView(Button(this).apply {
            text = "Editar mazo"
            textSize = 14f
            minHeight = dp(48)
            setOnClickListener { DeckEditorActivity.start(this@GameSelectActivity, game) }
        })
        column.addView(Button(this).apply {
            text = "Colección"
            textSize = 14f
            minHeight = dp(48)
            setOnClickListener { CollectionActivity.start(this@GameSelectActivity, game) }
        })
        return column
    }

    private fun refreshDeckStatuses() {
        for ((game, view) in statusViews) {
            view.text = if (packOk[game] != true) {
                DeckStatus.PACK_MISSING_TEXT
            } else {
                val masks = maskCache.getOrPut(game) {
                    runCatching { PackRepository.poolsMasks(repo.load(game).poolsBin) }
                        .getOrElse { emptyMap() }
                }
                DeckValidator.deckStatusText(deckStore.load(game), game, masks, Games.bit(game))
            }
        }
    }

    // ------------------------------------------------------------- launching

    private fun onGameChosen(game: String) {
        val launch = options.launchFor(game)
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
        DuelActivity.start(this, launch.game, launch.aiLevel, launch.fullDeck)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}

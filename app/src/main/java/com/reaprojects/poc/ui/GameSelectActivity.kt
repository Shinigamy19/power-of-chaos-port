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
import com.reaprojects.poc.deck.DeckStatus
import com.reaprojects.poc.deck.DeckStore
import com.reaprojects.poc.deck.DeckValidator
import com.reaprojects.poc.engine.NativeEngine
import java.io.File

/**
 * Game / opponent select (S6/T10 -> slimmed for S11.1/T11b): one column
 * per content pack (Yugi, Kaiba, Joey) with the shared collection count,
 * the per-game pool count, the S10 forward-sharing line and the deck
 * status line ("Mazo: 40 cartas ✓" / "Sin mazo…" / "Mazo inválido:
 * <motivo>"), plus ONE "ENTRAR" button per game that opens that game's
 * TITLE/MENU screen ([TitleActivity], S11.1).
 *
 * The per-column JUGAR/EDITAR MAZO/COLECCION buttons and the
 * difficulty/full-deck widgets moved into the title screen (menu entries
 * + the Opciones dialog, persisted through [GameOptions]); the column
 * model and the ENTRAR mapping live in [GameSelectPresenter]
 * (JVM-tested) and this class wires Android to it.
 */
class GameSelectActivity : PortActivity() {

    private lateinit var collection: CollectionStore
    private lateinit var repo: PackRepository
    private lateinit var deckStore: DeckStore
    private lateinit var presenter: GameSelectPresenter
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
        presenter = GameSelectPresenter()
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
        for (column in presenter.columns) {
            columns.addView(buildColumn(column))
        }
        root.addView(columns)
        setContentView(root)
        refreshDeckStatuses()
    }

    private fun buildColumn(column: GameColumn): android.view.View {
        val catalogSize = runCatching { repo.load(column.game).catalog.size }.getOrNull()
        packOk[column.game] = catalogSize != null

        val view = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
            setPadding(dp(6), 0, dp(6), 0)
        }
        view.addView(TextView(this).apply {
            text = column.label
            textSize = 16f
            gravity = Gravity.CENTER
        })
        view.addView(TextView(this).apply {
            text = if (catalogSize != null) {
                "$catalogSize cartas"
            } else {
                "(sin content pack en ${repo.packDir(column.game).absolutePath})"
            }
            textSize = 11f
            gravity = Gravity.CENTER
        })
        // S10 forward-sharing wording, owned by GameSelectPresenter.
        view.addView(TextView(this).apply {
            text = column.shareLine
            textSize = 11f
            gravity = Gravity.CENTER
            alpha = 0.75f
        })

        val status = TextView(this).apply { textSize = 12f; gravity = Gravity.CENTER }
        statusViews[column.game] = status
        view.addView(status)

        // The single per-column action (S11.1): the title menu.
        view.addView(Button(this).apply {
            text = "ENTRAR"
            textSize = 14f
            minHeight = dp(48)
            setOnClickListener { onEnter(column.game) }
        })
        return view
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

    /** ENTRAR -> the game's title menu (S11.1); a missing pack stays here. */
    private fun onEnter(game: String) {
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
        TitleActivity.start(this, presenter.enterTarget(game).game)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}

package com.reaprojects.poc.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.reaprojects.poc.data.CollectionStore
import com.reaprojects.poc.data.PackMissingException
import com.reaprojects.poc.data.PackRepository
import com.reaprojects.poc.deck.DeckModel
import com.reaprojects.poc.deck.DeckStore
import com.reaprojects.poc.deck.DeckValidator
import com.reaprojects.poc.engine.NativeEngine
import java.io.File

/**
 * Deck editor (S6): two-pane landscape screen over plain Views. Left =
 * the current game's pool (owned cards show copies owned/in deck;
 * UNOWNED pool cards stay visible but disabled — the S10 progression
 * display), with a filter box and an owned-only toggle. Right = the
 * working deck with a "NN/40-60 · válido/inválido" header driven by
 * [DeckValidator]. All list/tap logic lives in [DeckEditorPresenter]
 * (JVM-tested); this class only wires Views.
 *
 * A deck loaded from a file saved for ANOTHER game is validated against
 * the LOADING game's pool and its specific illegal ids are shown in a
 * dialog — never silently dropped (S10 cross-game rejection).
 */
class DeckEditorActivity : Activity() {

    private lateinit var repo: PackRepository
    private lateinit var pack: PackRepository.Pack
    private lateinit var collection: CollectionStore
    private lateinit var deckStore: DeckStore
    private lateinit var cardArt: CardArt

    private lateinit var game: String
    private var gameBit = 1
    private var maskById: Map<Int, Int> = emptyMap()
    private var poolIds: List<Int> = emptyList()
    private var names: Map<Int, String> = emptyMap()
    private var owned: Map<Int, Int> = emptyMap()
    private var loadedDeck: DeckModel? = null

    /** Working deck as id -> copy count (insertion-ordered). */
    private var deckCounts: Map<Int, Int> = emptyMap()
    private var ownedOnlyOn = false

    private lateinit var header: TextView
    private lateinit var leftList: LinearLayout
    private lateinit var rightList: LinearLayout
    private lateinit var filterInput: EditText

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        game = intent.getStringExtra(EXTRA_GAME) ?: "yugi"
        gameBit = Games.bit(game)
        NativeEngine.ensureLoaded()

        collection = CollectionStore(NativeEngine, File(filesDir, "collection.bin"))
            .also { it.load() }
        repo = PackRepository(listOfNotNull(getExternalFilesDir(null), filesDir), NativeEngine)
        pack = try {
            repo.load(game)
        } catch (e: PackMissingException) {
            AlertDialog.Builder(this)
                .setTitle("Content pack faltante")
                .setMessage(e.message)
                .setPositiveButton("Salir") { _, _ -> finish() }
                .setCancelable(false)
                .show()
            return
        }

        deckStore = DeckStore.forApp(filesDir)
        cardArt = CardArt(listOf(repo.packDir(game)))
        maskById = PackRepository.poolsMasks(pack.poolsBin)
        poolIds = maskById.keys.toList()
        names = pack.catalog.associate { it.id to it.name }
        owned = collection.copiesById()
        loadWorkingDeck()

        buildUi()
        renderAll()
        maybeShowCrossGameDialog()
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::collection.isInitialized) collection.close()
    }

    // ---------------------------------------------------------------- data

    private fun loadWorkingDeck() {
        val result = deckStore.load(game)
        if (result is com.reaprojects.poc.deck.LoadResult.Loaded) {
            loadedDeck = result.deck
            // Grouped by id (the duel shuffles decks — order is cosmetic).
            deckCounts = result.deck.cards.groupingBy { it }.eachCount()
        } else {
            loadedDeck = null
            deckCounts = emptyMap()
        }
    }

    private fun deckCards(): List<Int> =
        deckCounts.flatMap { (id, count) -> List(count) { id } }

    /** S10: cross-game deck load surfaces the exact illegal ids. */
    private fun maybeShowCrossGameDialog() {
        val deck = loadedDeck ?: return
        if (deck.game == game) return
        val validation = DeckValidator.validate(deck.cards, maskById, gameBit)
        val message = buildString {
            append("Este mazo está guardado para ${Games.label(deck.game)}.")
            if (validation.ok) {
                append("\n\nTodas sus cartas son legales en ${Games.label(game)}, así que se cargó tal cual.")
            } else {
                append("\n\nEs ilegal en ${Games.label(game)}:")
                append("\n\n${validation.message}")
            }
        }
        AlertDialog.Builder(this)
            .setTitle("Mazo de otro juego")
            .setMessage(message)
            .setPositiveButton("Usar mazo", null)
            .setNegativeButton("Descartar mazo") { _, _ ->
                deckCounts = emptyMap()
                loadedDeck = null
                renderAll()
            }
            .setCancelable(false)
            .show()
    }

    // --------------------------------------------------------------- layout

    private fun buildUi() {
        val root = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }

        // Left pane: collection list of this game's pool.
        val left = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
        }
        filterInput = EditText(this).apply {
            hint = "Filtrar cartas"
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
                override fun afterTextChanged(s: Editable?) = renderLeftPane()
            })
        }
        val ownedToggle = CheckBox(this).apply {
            text = "Solo poseídas"
            setOnCheckedChangeListener { _, checked ->
                ownedOnlyOn = checked
                renderLeftPane()
            }
        }
        val filterRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(filterInput, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(ownedToggle)
        }
        left.addView(filterRow)
        leftList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        left.addView(ScrollView(this).apply { addView(leftList) })

        val divider = View(this).apply {
            setBackgroundColor(0xFF444444.toInt())
            layoutParams = LinearLayout.LayoutParams(dp(1), LinearLayout.LayoutParams.MATCH_PARENT)
        }

        // Right pane: current deck + save/cancel.
        val right = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
        }
        header = TextView(this).apply { textSize = 16f; setPadding(dp(6), dp(4), dp(6), dp(4)) }
        right.addView(header)
        rightList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        right.addView(ScrollView(this).apply { addView(rightList) })
        right.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(Button(this@DeckEditorActivity).apply {
                text = "Guardar"
                setOnClickListener { saveDeck() }
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(Button(this@DeckEditorActivity).apply {
                text = "Cancelar"
                setOnClickListener { finish() }
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        })

        root.addView(left)
        root.addView(divider)
        root.addView(right)
        setContentView(root)
    }

    // ------------------------------------------------------------- rendering

    private fun renderAll() {
        renderHeader()
        renderLeftPane()
        renderRightPane()
    }

    private fun renderHeader() {
        header.text = DeckEditorPresenter.headerText(deckCards(), maskById, gameBit)
    }

    private fun renderLeftPane() {
        val rows = DeckEditorPresenter.rows(
            poolIds = poolIds,
            names = names,
            owned = owned,
            deckCounts = deckCounts,
            query = filterInput.text?.toString().orEmpty(),
            ownedOnly = ownedOnlyOn,
        )
        leftList.removeAllViews()
        for (row in rows) {
            val info = TextView(this).apply {
                text = "${row.name}\nPoseídas: ${row.owned} · En mazo: ${row.inDeck}"
                textSize = 14f
                gravity = Gravity.CENTER_VERTICAL
            }
            val cell = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(4), dp(2), dp(4), dp(2))
                isClickable = row.enabled
                isEnabled = row.enabled
                alpha = if (row.enabled) 1f else 0.4f
                addView(ImageView(this@DeckEditorActivity).apply {
                    layoutParams = LinearLayout.LayoutParams(dp(36), dp(52)).apply { rightMargin = dp(8) }
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    setImageBitmap(cardArt.mini(row.id))
                })
                addView(info, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                if (row.enabled) {
                    setOnClickListener { onCardTapped(row.id) }
                } else {
                    // Visible but locked: the S10 progression display.
                    contentDescription = "No posees ${row.name}"
                }
            }
            leftList.addView(cell)
        }
        if (rows.isEmpty()) {
            leftList.addView(TextView(this).apply {
                text = "Ninguna carta coincide con el filtro."
                textSize = 14f
                setPadding(dp(6), dp(6), dp(6), dp(6))
            })
        }
    }

    private fun renderRightPane() {
        rightList.removeAllViews()
        val rows = DeckEditorPresenter.deckRows(names, deckCounts)
        if (rows.isEmpty()) {
            rightList.addView(TextView(this).apply {
                text = "Sin cartas: toca las de la izquierda para agregarlas."
                textSize = 14f
                setPadding(dp(6), dp(6), dp(6), dp(6))
            })
        }
        for (row in rows) {
            rightList.addView(TextView(this).apply {
                text = "${row.name} ×${row.count}"
                textSize = 15f
                setPadding(dp(6), dp(6), dp(6), dp(6))
                setOnClickListener {
                    deckCounts = DeckEditorPresenter.remove(deckCounts, row.id)
                    renderAll()
                }
            })
        }
    }

    private fun onCardTapped(id: Int) {
        when (val result = DeckEditorPresenter.add(deckCounts, owned, id)) {
            is AddResult.Added -> {
                deckCounts = result.deckCounts
                renderAll()
            }
            is AddResult.Rejected -> Toast.makeText(this, result.message, Toast.LENGTH_SHORT).show()
        }
    }

    // ----------------------------------------------------------------- save

    private fun saveDeck() {
        val cards = deckCards()
        val validation = DeckValidator.validate(cards, maskById, gameBit)
        if (validation.ok) {
            persist(cards)
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Mazo inválido")
            .setMessage(validation.message)
            .setPositiveButton("Corregir", null)
            .setNegativeButton("Guardar igual") { _, _ -> persist(cards) }
            .show()
    }

    private fun persist(cards: List<Int>) {
        deckStore.save(game, cards)
        Toast.makeText(this, "Mazo guardado: ${cards.size} cartas", Toast.LENGTH_SHORT).show()
        // Back to GameSelectActivity, whose onResume refreshes the status line.
        finish()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        const val EXTRA_GAME = "game"

        fun start(context: android.content.Context, game: String) {
            context.startActivity(
                Intent(context, DeckEditorActivity::class.java).putExtra(EXTRA_GAME, game),
            )
        }
    }
}

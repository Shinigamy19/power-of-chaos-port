package com.reaprojects.poc.ui

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.os.Bundle
import android.view.Gravity
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import com.reaprojects.poc.data.Match
import com.reaprojects.poc.data.PackRepository
import com.reaprojects.poc.data.GameText.tr
import com.reaprojects.poc.deck.DeckStore
import com.reaprojects.poc.deck.LoadResult
import com.reaprojects.poc.engine.NativeEngine

/**
 * Between two duels of a match (original scene 10): swap cards between the Deck and the
 * Side Deck. The Main Deck must keep its size; the result is saved, as the original does.
 * Without a saved Side Deck there is nothing to swap and the next duel starts at once.
 *
 * shortcut: two lists over the original `card_koukan` wallpapers instead of its card piles.
 */
class SideSwapActivity : PortActivity() {

    private lateinit var game: String
    private val main = mutableListOf<Int>()
    private val fusion = mutableListOf<Int>()
    private val side = mutableListOf<Int>()
    private var mainSize = 0
    private var names = emptyMap<Int, String>()
    private var subTypes = emptyMap<Int, String>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        game = intent.getStringExtra(EXTRA_GAME) ?: "yugi"
        val store = DeckStore.forApp(filesDir)
        val deck = (store.load(game) as? LoadResult.Loaded)?.deck
        if (deck == null || deck.side.isEmpty()) return proceed()
        main += deck.cards
        fusion += deck.fusion
        side += deck.side
        mainSize = main.size
        NativeEngine.ensureLoaded()
        val repo = PackRepository(listOfNotNull(getExternalFilesDir(null), filesDir), NativeEngine)
        val catalog = runCatching { repo.load(game).catalog }.getOrNull() ?: return proceed()
        names = catalog.associate { it.id to it.nameEs.ifBlank { it.name } }
        subTypes = catalog.associate { it.id to it.subType }
        render(store)
    }

    private fun render(store: DeckStore) {
        val deckTitle = label()
        val sideTitle = label()
        val deckList = ListView(this)
        val sideList = ListView(this)
        val done = Button(this).apply { text = tr("Continuar") }

        fun refresh() {
            val inDeck = main + fusion
            deckList.adapter = adapter(inDeck)
            sideList.adapter = adapter(side)
            deckTitle.text = tr("Mazo: %s / %s", main.size, mainSize)
            sideTitle.text = tr("Mazo lateral: %s", side.size)
            done.isEnabled = main.size == mainSize && side.size <= MAX_SIDE && fusion.size <= MAX_FUSION
        }
        deckList.setOnItemClickListener { _, _, position, _ ->
            val id = (main + fusion)[position]
            if (position < main.size) main.removeAt(position) else fusion.removeAt(position - main.size)
            side += id
            refresh()
        }
        sideList.setOnItemClickListener { _, _, position, _ ->
            val id = side.removeAt(position)
            if (subTypes[id] == "Fusion") fusion += id else main += id
            refresh()
        }
        done.setOnClickListener {
            store.save(game, main, fusion, side)
            proceed()
        }

        val chrome = ChromeArt(
            listOfNotNull(getExternalFilesDir(null), filesDir).map { java.io.File(it, game) },
            Games.chromeDir(game),
        )
        fun column(title: TextView, list: ListView, wallpaper: String) = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            chrome.load("deck_c/card_koukan/$wallpaper")?.let { background = BitmapDrawable(resources, it) }
            addView(title)
            addView(list)
        }
        val columns = LinearLayout(this).apply {
            addView(column(deckTitle, deckList, "kabegami_c"), LinearLayout.LayoutParams(0, -1, 1f))
            addView(column(sideTitle, sideList, "kabegami_r"), LinearLayout.LayoutParams(0, -1, 1f))
        }
        setContentView(
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundColor(Color.BLACK)
                addView(columns, LinearLayout.LayoutParams(-1, 0, 1f))
                addView(done, LinearLayout.LayoutParams(-2, -2).apply { gravity = Gravity.CENTER_HORIZONTAL })
            },
        )
        refresh()
    }

    private fun label() = TextView(this).apply {
        setTextColor(Color.WHITE)
        textSize = 16f
        setShadowLayer(4f, 1f, 1f, Color.BLACK)
        gravity = Gravity.CENTER
    }

    private fun adapter(ids: List<Int>) = object : ArrayAdapter<String>(
        this, android.R.layout.simple_list_item_1, ids.map { names[it] ?: "#$it" },
    ) {
        override fun getView(position: Int, convertView: android.view.View?, parent: android.view.ViewGroup) =
            (super.getView(position, convertView, parent) as TextView).apply {
                setTextColor(Color.WHITE)
                setShadowLayer(4f, 1f, 1f, Color.BLACK)
            }
    }

    private fun proceed() {
        Match.next()
        RpsActivity.start(
            this, game,
            intent.getIntExtra(EXTRA_AI_LEVEL, DuelActivity.DEFAULT_AI_LEVEL),
            intent.getBooleanExtra(EXTRA_FULL_DECK, false),
        )
        finish()
    }

    companion object {
        private const val EXTRA_GAME = "game"
        private const val EXTRA_AI_LEVEL = "ai_level"
        private const val EXTRA_FULL_DECK = "full_deck"
        private const val MAX_SIDE = 15
        private const val MAX_FUSION = 30

        fun start(context: Context, game: String, aiLevel: Int, fullDeck: Boolean) {
            context.startActivity(
                Intent(context, SideSwapActivity::class.java)
                    .putExtra(EXTRA_GAME, game)
                    .putExtra(EXTRA_AI_LEVEL, aiLevel)
                    .putExtra(EXTRA_FULL_DECK, fullDeck),
            )
        }
    }
}

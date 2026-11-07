package com.reaprojects.poc.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.reaprojects.poc.data.CollectionStore
import com.reaprojects.poc.data.PackMissingException
import com.reaprojects.poc.data.PackRepository
import com.reaprojects.poc.deck.DeckBytes
import com.reaprojects.poc.deck.DeckModel
import com.reaprojects.poc.deck.DeckStore
import com.reaprojects.poc.deck.DeckValidator
import com.reaprojects.poc.deck.LoadResult
import com.reaprojects.poc.engine.NativeEngine
import java.io.File
import java.util.concurrent.Executors

/**
 * Deck construction screen (S11.4, T11d re-skin): composes in the virtual
 * 800x600 frame like the duel screen (L38 FULL-BLEED: per-axis
 * [FrameMapper] scale, zero offsets; proportion-bearing children get the
 * pivot-centered aspect lock). The parchment wallpaper `kabegami_c` is
 * stretched edge to edge, the left column is the deck list on the original
 * `kaban.bmp` panel (189 wide + 31-wide `right.bmp` scrollbar, per
 * `kaban_list.txt`), and the middle-right holds the pool browser: the
 * original's 10x4 small-mini grid (S19.11, measured on `y_deck2.png`)
 * with "poseídas · en mazo" counters under each tile.
 *
 * S19.11 composition (measured against the original capture): the title
 * sits top-left; the LEFT counter strip carries the category filters
 * (`kabegami/f_*_1.bmp` icons + per-type counts, total below — tapping a
 * row filters the grid); the swap toggle sits top-right (side-deck
 * editing); GUARDAR stacks above Atrás on the left panel (the original
 * has no bottom Filtrar/GUARDAR/CANCELAR row — Atrás IS the cancel);
 * paging uses swipe plus the right-edge arrows; side/fusion counts sit
 * over the wallpaper's painted SideDeck/FusionDeck labels.
 *
 * Export/Import/Back sit at the exact `deck_c/btn_*.txt` coordinates with
 * the original EXPORTAR/IMPORTAR/ATRAS art (Spanish `_s` variants first,
 * text fallback until art loads). Filtrar toggles the search strip under
 * the grid (opaque fallback; the original's filter_small row is a later
 * T11d phase).
 *
 * All list/tap/paging logic lives in [DeckEditorPresenter] (JVM-tested);
 * this class only wires Views. Functionality is unchanged: filter +
 * owned-only toggle, add/remove with the 3-copy cap and Spanish toasts,
 * cross-game deck rejection, GUARDAR/Atras semantics, DeckStore JSON.
 */
class DeckEditorActivity : Activity() {

    private lateinit var repo: PackRepository
    private lateinit var pack: PackRepository.Pack
    private lateinit var collection: CollectionStore
    private lateinit var deckStore: DeckStore
    private lateinit var cardArt: CardArt
    private lateinit var chromeArt: ChromeArt
    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    private lateinit var game: String
    private var gameBit = 1
    private var maskById: Map<Int, Int> = emptyMap()
    private var poolIds: List<Int> = emptyList()
    private var names: Map<Int, String> = emptyMap()
    private var typeById: Map<Int, String> = emptyMap()
    private var subTypeById: Map<Int, String> = emptyMap()
    private var atkById: Map<Int, Int> = emptyMap()
    private var defById: Map<Int, Int> = emptyMap()
    private var levelById: Map<Int, Int> = emptyMap()
    private var attrById: Map<Int, String> = emptyMap()
    private var descById: Map<Int, String> = emptyMap()
    private var owned: Map<Int, Int> = emptyMap()

    /** S19.15 left-panel detail: non-null = show that card's detail instead of the list. */
    private var detailCardId: Int? = null
    private var loadedDeck: DeckModel? = null

    /** Working deck as id -> copy count (insertion-ordered). */
    private var deckCounts: Map<Int, Int> = emptyMap()

    /** Fusion Deck as id -> copy count (S19.4: never counted in the 40..60). */
    private var fusionCounts: Map<Int, Int> = emptyMap()

    /** Side Deck as id -> copy count (S11.4: 0..15, swap between duels). */
    private var sideCounts: Map<Int, Int> = emptyMap()

    /**
     * Browser state (S19.10): current kbtn category + page inside it; the
     * yajirusi-equivalent switch flips Main-deck <-> Side-deck editing.
     */
    private var category = DeckCategory.TODAS
    private var sideMode = false
    /** S19.27 detail column mode: true = arrows closed (mini+numbers, the original DEFAULT), false = expanded (mini+name+stats+icons). */
    private var detailCollapsed = true
    private var page = 0
    private var filterVisible = false
    /** S19.13 filter_small sort (pool grid order; NONE = original pool order). */
    private var sortBy = PoolSort.NONE
    /** S19.29: the six plaques of the original filter modal (tap = sort). */
    private val filterSlots = mutableListOf<ImageView>()
    private val filterSlotAssets = mutableListOf<String>()
    private val filterSlotPush = mutableListOf<Bitmap?>()

    // ------------------------------------------------------------- frame views
    private lateinit var frameContainer: FrameLayout
    private lateinit var wallpaper: ImageView
    private lateinit var kabanArt: ImageView
    private lateinit var scrollbarArt: ImageView
    /** S19.17 blue `right.bmp` strip at the far right edge. */
    private lateinit var rightScrollbarView: ImageView
    private lateinit var headerTitle: TextView
    private lateinit var deckListScroll: ScrollView
    private lateinit var deckListContent: LinearLayout
    private lateinit var browserHost: SwipeHost
    /** S19.29 original filter modal art (`w_filter_small.bmp`). */
    private lateinit var filterPanelArt: ImageView
    /** S19.29 pink swap double-arrows (`kaban.bmp` top-left crop). */
    private lateinit var swapArrowView: ImageView
    private var swapArrowBm: Bitmap? = null
    private lateinit var pageLabel: TextView
    private lateinit var exportBtn: TextView
    private lateinit var importBtn: TextView
    private lateinit var backBtn: TextView

    /** S19.11 left counter strip: one row per category + total (tap = filter). */
    private val counterHosts = mutableListOf<FrameLayout>()
    private val counterIcons = mutableListOf<ImageView>()
    private val counterCounts = mutableListOf<TextView>()
    private lateinit var counterTotalHost: FrameLayout
    private lateinit var counterTotalIcon: ImageView
    private lateinit var counterTotalView: TextView
    private lateinit var lateralBtn: TextView
    private lateinit var filterBtn: TextView
    private lateinit var sideCountView: TextView
    private lateinit var fusionCountView: TextView
    private lateinit var fusionMiniView: ImageView

    /** S19.15 left-panel selected-card detail (replaces the list while open). */
    private lateinit var detailPanel: LinearLayout
    private lateinit var detailNameView: TextView
    private lateinit var detailArtView: ImageView
    private lateinit var detailTypeView: TextView
    private lateinit var detailDescScroll: ScrollView
    private lateinit var detailDescView: TextView
    private lateinit var detailStatsView: TextView

    /** S19.12 right detail stat column: scrollable deck rows + bar scrollbar. */
    private lateinit var detailScroll: ScrollView
    private lateinit var detailContent: LinearLayout
    private lateinit var detailTrackView: ImageView
    private lateinit var detailThumbView: ImageView
    private lateinit var detailScrollUpBtn: TextView
    private lateinit var detailScrollDownBtn: TextView

    /** S19.16 left panel: vortex (card back) as the background image over the items region. */
    private lateinit var vortexView: ImageView
    /** S19.16 left panel: dark brown panel below the items region. */
    private lateinit var brownPanel: View

    /** S19.21 detail row slot bitmap (kaban.bmp oval slot crop). */
    private var detailSlotBm: Bitmap? = null

    /** S19.25 drawn oval outline (bold orange, over the numbers). */
    private var ovalOverlayBm: Bitmap? = null

    /** S19.25 attribute icon strip + cropped/keyed per-icon cache. */
    private var zokuseiStrip: Bitmap? = null
    private val zokuseiCache = HashMap<Int, Bitmap>()

    private fun zokuseiIcon(x: Int): Bitmap? {
        val strip = zokuseiStrip ?: return null
        if (zokuseiCache.containsKey(x)) return zokuseiCache[x]
        if (x < 0 || x + 16 > strip.width || strip.height < 16) return null
        val crop = ChromeArt.chromaGreen(Bitmap.createBitmap(strip, x, 0, 16, 16))
        zokuseiCache[x] = crop
        return crop
    }

    /** S19.14 art dialog bitmaps (loaded off the UI thread; null = fallback). */
    private var successWindowBm: Bitmap? = null
    private var warningWindowBm: Bitmap? = null
    private var dlgOkIdle: Bitmap? = null
    private var dlgOkPush: Bitmap? = null
    private var dlgShowing = false

    /** One-shot frame transform state (L35 ANR rule: bounded, never a loop). */
    private var transformedForWidth = -1
    private var transformedForHeight = -1
    private val aspectLocked = mutableListOf<View>()
    private var aspectCounter = 1f

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        game = intent.getStringExtra(EXTRA_GAME) ?: "yugi"
        gameBit = Games.bit(game)

        // L35 rule: the window goes up FIRST. buildUi performs no file I/O
        // and no bitmap decode, so the first frame renders with placeholder
        // chrome while the data below loads.
        buildUi()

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
        // ChromeArt wants the PACK dir's chrome/<y|k|j> tree (L30 lesson).
        chromeArt = ChromeArt(listOf(repo.packDir(game)), Games.chromeDir(game))
        maskById = PackRepository.poolsMasks(pack.poolsBin)
        poolIds = maskById.keys.toList()
        names = pack.catalog.associate { it.id to it.name }
        typeById = pack.catalog.associate { it.id to it.typeCode }
        subTypeById = pack.catalog.associate { it.id to it.subType }
        atkById = pack.catalog.associate { it.id to it.atk }
        defById = pack.catalog.associate { it.id to it.def }
        levelById = pack.catalog.associate { it.id to it.level }
        attrById = pack.catalog.associate { it.id to it.attribute }
        descById = pack.catalog.associate { it.id to it.description }
        owned = collection.copiesById()
        loadWorkingDeck()

        renderAll()
        maybeShowCrossGameDialog()

        // Original chrome bitmaps decoded off the UI thread, posted back.
        executor.execute { loadChromeArt() }
    }

    override fun onDestroy() {
        super.onDestroy()
        executor.shutdownNow()
        if (::collection.isInitialized) collection.close()
    }

    // ---------------------------------------------------------------- data

    /**
     * Loads the saved deck, or seeds the game's own starter when nothing is
     * saved (S19.3).
     *
     * The starter is the pack's `player.ydc` — byte-identical to the
     * installed `Deck.ydc` — so it carries both blocks: 40 main ids and the
     * game's own Fusion Deck. Without this seeding a fresh install opened
     * the editor on an empty deck while the launcher said "Sin mazo".
     */
    private fun loadWorkingDeck() {
        val result = deckStore.load(game)
        if (result is LoadResult.Loaded) {
            loadedDeck = result.deck
            // Grouped by id (the duel shuffles decks — order is cosmetic).
            deckCounts = result.deck.cards.groupingBy { it }.eachCount()
            fusionCounts = result.deck.fusion.groupingBy { it }.eachCount()
            sideCounts = result.deck.side.groupingBy { it }.eachCount()
            return
        }
        loadedDeck = null
        val starter = if (result is LoadResult.Missing) {
            pack.playerDeck?.let { DeckBytes.decode(NativeEngine, it) }
        } else {
            null
        }
        if (starter == null) {
            deckCounts = emptyMap()
            fusionCounts = emptyMap()
            sideCounts = emptyMap()
            return
        }
        deckCounts = starter.first.toList().groupingBy { it }.eachCount()
        fusionCounts = starter.second.toList().groupingBy { it }.eachCount()
        sideCounts = emptyMap()
        topUpCollectionWithStarter()
    }

    /**
     * S19.3: the starter must be EDITABLE on a fresh install, and the shared
     * collection may start empty (only duel rewards). Tops it up to at least
     * the starter's own copy counts. Strictly additive: existing copies are
     * never removed or reduced, and a second run writes nothing.
     */
    private fun topUpCollectionWithStarter() {
        val wanted = LinkedHashMap<Int, Int>()
        deckCounts.forEach { (id, count) -> wanted[id] = count }
        fusionCounts.forEach { (id, count) ->
            wanted[id] = maxOf(wanted[id] ?: 0, count)
        }
        sideCounts.forEach { (id, count) ->
            wanted[id] = maxOf(wanted[id] ?: 0, count)
        }
        if (wanted.isEmpty()) return
        var changed = false
        for ((id, count) in wanted) {
            val have = owned[id] ?: 0
            repeat((count - have).coerceAtLeast(0)) {
                NativeEngine.collectionAdd(collection.handle, id)
                changed = true
            }
        }
        if (!changed) return
        collection.persist()
        owned = collection.copiesById()
    }

    private fun deckCards(): List<Int> =
        deckCounts.flatMap { (id, count) -> List(count) { id } }

    private fun fusionCards(): List<Int> =
        fusionCounts.flatMap { (id, count) -> List(count) { id } }

    private fun sideCards(): List<Int> =
        sideCounts.flatMap { (id, count) -> List(count) { id } }

    /** Counts the browser shows / adds against (main vs fusion vs side deck). */
    private fun browserCounts(): Map<Int, Int> =
        when {
            sideMode -> sideCounts
            category == DeckCategory.FUSION -> fusionCounts
            else -> deckCounts
        }

    /** S10: cross-game deck load surfaces the exact illegal ids. */
    private fun maybeShowCrossGameDialog() {
        val deck = loadedDeck ?: return
        if (deck.game == game) return
        val validation = DeckValidator.validate(deck.cards, maskById, gameBit)
        val sideValidation = DeckValidator.validateSide(deck.side, maskById, gameBit)
        val message = buildString {
            append("Este mazo está guardado para ${Games.label(deck.game)}.")
            if (validation.ok && sideValidation.ok) {
                append("\n\nTodas sus cartas son legales en ${Games.label(game)}, así que se cargó tal cual.")
            } else {
                append("\n\nEs ilegal en ${Games.label(game)}:")
                if (!validation.ok) append("\n\n${validation.message}")
                if (!sideValidation.ok) append("\n\n${sideValidation.message}")
            }
        }
        AlertDialog.Builder(this)
            .setTitle("Mazo de otro juego")
            .setMessage(message)
            .setPositiveButton("Usar mazo", null)
            .setNegativeButton("Descartar mazo") { _, _ ->
                deckCounts = emptyMap()
                fusionCounts = emptyMap()
                sideCounts = emptyMap()
                loadedDeck = null
                renderAll()
            }
            .setCancelable(false)
            .show()
    }

    // --------------------------------------------------------------- layout

    /**
     * Builds the virtual 800x600 frame (no I/O here - L35) and registers
     * the root layout listener that applies the one-shot full-bleed
     * transform with the aspect lock (same machinery as DuelActivity).
     */
    private fun buildUi() {
        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }

        frameContainer = FrameLayout(this)
        root.addView(
            frameContainer,
            frameLayoutParams(0f, 0f, FrameMapper.FRAME_WIDTH.toFloat(), FrameMapper.FRAME_HEIGHT.toFloat()),
        )

        // Full-frame parchment underlay (the native wallpaper covers
        // 224-691; the gaps are cloth like the original).
        frameContainer.addView(
            View(this).apply { setBackgroundColor(0xFFEAD5A8.toInt()) },
            frameLayoutParams(0f, 0f, FrameMapper.FRAME_WIDTH.toFloat(), FrameMapper.FRAME_HEIGHT.toFloat()),
        )

        // Parchment wallpaper at native size (224,0)-(691,600) like the
        // original: it ends where SideDeck/FusionDeck end.
        wallpaper = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            setBackgroundColor(0xFFEAD5A8.toInt())
        }
        frameContainer.addView(
            wallpaper,
            frameLayoutParams(DeckEditorFrame.wallpaperRect),
        )

        // Left panel: the original's painted art (kabegami_l, banner/
        // buttons/brown/scrollbar/ATRAS) at native size; gold fill is the
        // fallback until it loads.
        kabanArt = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            setBackgroundColor(0xFFD8A858.toInt())
        }
        frameContainer.addView(kabanArt, frameLayoutParams(DeckEditorFrame.leftPanelArt))
        scrollbarArt = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            setBackgroundColor(0xFF8A6A3A.toInt())
        }
        // S19.17: gold kaban scrollbar beside the brown panel
        // (203,386)-(221,540), art `kaban_bar_long` tiled.
        frameContainer.addView(scrollbarArt, frameLayoutParams(DeckEditorFrame.listScrollbar))

        // S19.17: vortex card back at its measured rect (18,98)-(202,378),
        // cut at the bottom of the card items; brown panel below it
        // (18,386)-(202,540), empty in idle like the original.
        vortexView = ImageView(this).apply { scaleType = ImageView.ScaleType.FIT_XY }
        frameContainer.addView(vortexView, frameLayoutParams(DeckEditorFrame.vortexRect))
        brownPanel = View(this).apply { setBackgroundColor(0xFF5C3A1E.toInt()) }
        frameContainer.addView(brownPanel, frameLayoutParams(DeckEditorFrame.brownRect))

        // Transparent clip so the vortex/kaban art shows through as the list's
        // background; the scrolling rows draw on top of it.
        val clip = FrameLayout(this)
        deckListScroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false }
        deckListContent = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        deckListScroll.addView(
            deckListContent,
            FrameLayout.LayoutParams(DeckEditorFrame.listContent.width.toInt(), FrameLayout.LayoutParams.WRAP_CONTENT),
        )
        clip.addView(deckListScroll, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        // S19.15 left-panel selected-card detail (replaces the list while
        // open; original shows card-back idle + detail here). Opaque parchment
        // so it covers the vortex when opened.
        detailPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(6, 4, 6, 4)
            setBackgroundColor(0xFFF1D49B.toInt())
        }
        val detailHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val detailTitle = TextView(this).apply {
            text = "Detalle"
            setTextSize(TypedValue.COMPLEX_UNIT_PX, 11f)
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(0xFF6B1508.toInt())
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val detailClose = TextView(this).apply {
            text = "✕"
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_PX, 13f)
            setTextColor(0xFF6B1508.toInt())
            setPadding(6, 2, 6, 2)
            setOnClickListener {
                detailCardId = null
                renderAll()
            }
            contentDescription = "Cerrar detalle"
        }
        detailHeader.addView(detailTitle)
        detailHeader.addView(detailClose)
        detailPanel.addView(detailHeader)
        detailNameView = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_PX, 13f)
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(0xFF6B1508.toInt())
            maxLines = 1
        }
        detailPanel.addView(detailNameView)
        detailArtView = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f,
            )
            setBackgroundColor(0xFF16100A.toInt())
        }
        detailPanel.addView(detailArtView)
        detailTypeView = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_PX, 9f)
            setTextColor(0xFF6B1508.toInt())
        }
        detailPanel.addView(detailTypeView)
        detailDescScroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false }
        detailDescView = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_PX, 10f)
            setTextColor(0xFF3A1004.toInt())
        }
        detailDescScroll.addView(detailDescView)
        detailPanel.addView(
            detailDescScroll,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 70),
        )
        detailStatsView = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_PX, 12f)
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(0xFF6B1508.toInt())
        }
        detailPanel.addView(detailStatsView)
        clip.addView(detailPanel, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        // Browser host BELOW the deck clip and the chrome controls: tiles
        // receive taps/swipes, while tabs/buttons/fields stay on top.
        browserHost = SwipeHost(this) { delta -> changePage(delta) }
        frameContainer.addView(
            browserHost,
            frameLayoutParams(0f, 0f, FrameMapper.FRAME_WIDTH.toFloat(), FrameMapper.FRAME_HEIGHT.toFloat()),
        )
        frameContainer.addView(clip, frameLayoutParams(DeckEditorFrame.listContent))

        // Title banner top-left: dark plaque with gold border and gold
        // serif text (measured (18,8)-(219,54) on the original).
        headerTitle = TextView(this).apply {
            text = "Construcción de Deck"
            setTextColor(0xFFEDD988.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_PX, 17f)
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
            gravity = Gravity.CENTER
            maxLines = 1
            background = GradientDrawable().apply {
                setColor(0xFF3A3400.toInt())
                setStroke(2, 0xFFC8A040.toInt())
                cornerRadius = 4f
            }
            setPadding(4, 2, 4, 2)
        }
        frameContainer.addView(headerTitle, frameLayoutParams(DeckEditorFrame.headerTitle))
        lockAspect(headerTitle)

        // Export / Import / Back at their btn_*.txt coordinates; styled
        // text until the original art loads (text fallback, S11 spec).
        val btns = Games.deckButtons(game)
        exportBtn = navButton("Exportar", 95, 28) { launchExport() }
        frameContainer.addView(
            exportBtn,
            frameLayoutParams(btns.exportX.toFloat(), btns.exportY.toFloat(), 95f, 28f),
        )
        importBtn = navButton("Importar", 95, 28) { launchImport() }
        frameContainer.addView(
            importBtn,
            frameLayoutParams(btns.importX.toFloat(), btns.importY.toFloat(), 95f, 28f),
        )
        backBtn = navButton("Atrás", 95, 39) { finishSaving() }
        frameContainer.addView(
            backBtn,
            frameLayoutParams(btns.backX.toFloat(), btns.backY.toFloat(), 95f, 39f),
        )

        // S19.11 left counter strip: the original's category filters are
        // these counters (`kabegami/f_*_1.bmp` icons + per-type counts, total
        // below). Tapping a row filters the grid; the total row shows all.
        buildCounterStrip()

        // Top-right swap arrows: like the original, they open/close the
        // detail column (expanded mini+name+stats+icons <-> collapsed
        // mini+numbers). Side-deck editing is entered from the Side
        // counter (painted capsule, tap).
        // S19.29: the arrows are the `kaban.bmp` top-left art drawn at the
        // capture's position; the TextView is only the transparent hit
        // target (it used to be a "Lateral" chip, and `renderCounters`
        // repainted a blank chip over the arrow art).
        swapArrowView = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            visibility = View.GONE
        }
        frameContainer.addView(swapArrowView, frameLayoutParams(DeckEditorFrame.lateralToggle))
        lateralBtn = styledButton("Lateral", DeckEditorFrame.lateralToggle) {
            detailCollapsed = !detailCollapsed
            renderDetails()
        }
        filterBtn = styledButton("Filtrar", DeckEditorFrame.filterToggle) { toggleFilter() }

        // S19.29: the original's filter modal (`filter_small_?/w_filter_small.bmp`
        // 385x121 + the six `filters_btn_*` plaques). Filtrar toggles it and
        // each plaque sorts the pool grid. The panel absorbs taps so the grid
        // underneath never receives them.
        filterPanelArt = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            visibility = View.GONE
            isClickable = true
        }
        frameContainer.addView(filterPanelArt, frameLayoutParams(DeckEditorFrame.filterPanel))
        filterSlots.clear()
        filterSlotPush.clear()
        val sortDefs = listOf(
            "name" to (PoolSort.NAME to "Nombre"),
            "atk" to (PoolSort.ATK to "ATK"),
            "def" to (PoolSort.DEF to "DEF"),
            "type" to (PoolSort.TYPE to "Tipo"),
            "attribute" to (PoolSort.ATTRIBUTE to "Atributo"),
            "level" to (PoolSort.LEVEL to "Nivel"),
        )
        sortDefs.forEachIndexed { index, (asset, pair) ->
            val (sort, label) = pair
            val slot = ImageView(this).apply {
                scaleType = ImageView.ScaleType.FIT_XY
                visibility = View.GONE
                contentDescription = "Ordenar por $label"
                isClickable = true
                setOnClickListener {
                    sortBy = if (sortBy == sort) PoolSort.NONE else sort
                    page = 0
                    renderBrowser()
                }
            }
            filterSlots += slot
            filterSlotAssets += asset
            frameContainer.addView(slot, frameLayoutParams(DeckEditorFrame.filterSlotRect(index)))
        }

        // Pager on the right edge (vertical, like the original scrollbar)
        // plus GUARDAR stacked above Atrás on the left panel, and the
        // side/fusion counts over the wallpaper's painted labels.
        val prev = pagerButton("▲") { changePage(-1) }
        frameContainer.addView(prev, frameLayoutParams(DeckEditorFrame.pagePrev))
        lockAspect(prev)
        pageLabel = TextView(this).apply {
            gravity = Gravity.CENTER
            setTextColor(0xFF3A1004.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_PX, 10f)
            typeface = Typeface.DEFAULT_BOLD
            background = buttonDrawable()
        }
        frameContainer.addView(pageLabel, frameLayoutParams(DeckEditorFrame.pageLabel))
        lockAspect(pageLabel)
        val next = pagerButton("▼") { changePage(1) }
        frameContainer.addView(next, frameLayoutParams(DeckEditorFrame.pageNext))
        lockAspect(next)

        // S19.28: no GUARDAR button (the original's brown panel is
        // empty) - Atrás persists the deck like the original return.

        sideCountView = TextView(this).apply {
            gravity = Gravity.CENTER
            setTextColor(0xFF3A1004.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_PX, 11f)
            typeface = Typeface.DEFAULT_BOLD
            setOnClickListener {
                if (!sideMode) {
                    sideMode = true
                    page = 0
                    renderAll()
                }
            }
            contentDescription = "Editar mazo lateral"
        }
        frameContainer.addView(sideCountView, frameLayoutParams(DeckEditorFrame.sideCount))
        lockAspect(sideCountView)
        fusionCountView = TextView(this).apply {
            gravity = Gravity.CENTER
            setTextColor(0xFFFFFFFF.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_PX, 11f)
            typeface = Typeface.DEFAULT_BOLD
        }
        frameContainer.addView(fusionCountView, frameLayoutParams(DeckEditorFrame.fusionCount))
        lockAspect(fusionCountView)
        fusionMiniView = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            visibility = View.GONE
        }
        frameContainer.addView(fusionMiniView, frameLayoutParams(DeckEditorFrame.fusionMini))

        // S19.12 right detail stat column: scrollable deck rows (one per card
        // instance, mini + ATK/DEF) with the original's bar scrollbar. The
        // ScrollView fills the panel; rows use panel width minus the right
        // 16px bar strip: up arrow, track art, down arrow, on top (no overlap).
        // Parchment background matches the original's kaban_detail column.
        val detailBg = View(this).apply {
            background = GradientDrawable().apply {
                setColor(0xFFE8D0A0.toInt())
                setStroke(1, 0xFF8A6234.toInt())
            }
        }
        frameContainer.addView(detailBg, frameLayoutParams(DeckEditorFrame.detailPanel))
        detailScroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            setBackgroundColor(0xFFE8D0A0.toInt())
        }
        detailContent = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFFE8D0A0.toInt())
        }
        detailScroll.addView(
            detailContent,
            FrameLayout.LayoutParams(
                (DeckEditorFrame.detailPanel.width - 16f).toInt(),
                FrameLayout.LayoutParams.WRAP_CONTENT,
            ),
        )
        frameContainer.addView(detailScroll, frameLayoutParams(DeckEditorFrame.detailPanel))
        // S19.17: blue `right.bmp` strip at the far right edge, behind the
        // detail track/thumb/arrows.
        rightScrollbarView = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            setBackgroundColor(0xFF2850A0.toInt())
        }
        frameContainer.addView(rightScrollbarView, frameLayoutParams(DeckEditorFrame.rightScrollbar))
        // Re-add track/thumb/arrows on top of the blue strip: they were
        // added before, so bring them forward.
        detailTrackView = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            // S19.20: the track is the striped centre of right.bmp itself
            // (dark muted stripes like the original), not the bright
            // bar_long wood. This view stays hidden; rightScrollbarView
            // provides the track.
            visibility = View.GONE
        }
        frameContainer.addView(detailTrackView, frameLayoutParams(DeckEditorFrame.detailTrack))
        // S19.13: the moving thumb (bar_long 16x135) in the track, positioned
        // by scroll ratio; buttons go after so they draw on top.
        detailThumbView = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_XY
        }
        frameContainer.addView(
            detailThumbView,
            frameLayoutParams(DeckEditorFrame.detailTrack.left, DeckEditorFrame.detailTrack.top,
                DeckEditorFrame.detailTrack.width, 40f),
        )
        detailScroll.setOnScrollChangeListener { _, _, scrollY, _, _ -> updateDetailThumb(scrollY) }
        detailScrollUpBtn = styledButton("▲", DeckEditorFrame.detailScrollUp) {
            detailScroll.scrollBy(0, -(DeckEditorFrame.DETAIL_ROW_PITCH.toInt()))
        }
        detailScrollDownBtn = styledButton("▼", DeckEditorFrame.detailScrollDown) {
            detailScroll.scrollBy(0, DeckEditorFrame.DETAIL_ROW_PITCH.toInt())
        }

        root.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
            if (v === root) applyFrameTransform(root)
        }
        setContentView(root)
    }

    /** Text button used before (or without) the original art. */
    private fun navButton(label: String, w: Int, h: Int, action: () -> Unit): TextView =
        TextView(this).apply {
            text = label
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_PX, 10f)
            setTextColor(0xFF3A1004.toInt())
            background = buttonDrawable()
            setOnClickListener { action() }
            layoutParams = frameLayoutParams(0f, 0f, w.toFloat(), h.toFloat())
            lockAspect(this)
        }

    private fun pagerButton(glyph: String, action: () -> Unit): TextView =
        TextView(this).apply {
            text = glyph
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_PX, 20f)
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(0xFF7A1E0A.toInt())
            background = buttonDrawable()
            setOnClickListener { action() }
            lockAspect(this)
        }

    private fun styledButton(label: String, rect: FrameRect, action: () -> Unit): TextView =
        TextView(this).apply {
            text = label
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_PX, 11f)
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(0xFF3A1004.toInt())
            background = buttonDrawable()
            setOnClickListener { action() }
            frameContainer.addView(this, frameLayoutParams(rect))
            lockAspect(this)
        }

    private fun buttonDrawable() = GradientDrawable().apply {
        setColor(0xE8C89A5C.toInt())
        setStroke(2, 0xFF6B3A12.toInt())
        cornerRadius = 6f
    }

    private fun panelDrawable() = GradientDrawable().apply {
        setColor(0xF0F1DCB0.toInt())
        setStroke(1, 0xFF8A6234.toInt())
        cornerRadius = 4f
    }

    // ------------------------------------------------------------- transform

    /** One-shot full-bleed per-axis transform per view size (L38, L35-bounded). */
    private fun applyFrameTransform(root: FrameLayout) {
        val w = root.width
        val h = root.height
        if (w <= 0 || h <= 0) return
        if (w == transformedForWidth && h == transformedForHeight) return
        val t = FrameMapper.compute(w, h)
        frameContainer.pivotX = 0f
        frameContainer.pivotY = 0f
        frameContainer.scaleX = t.sx
        frameContainer.scaleY = t.sy
        frameContainer.translationX = 0f
        frameContainer.translationY = 0f
        aspectCounter = t.aspectCounter
        for (view in aspectLocked) {
            if (view.isAttachedToWindow) {
                view.scaleX = aspectCounter
                view.scaleY = 1f
            }
        }
        transformedForWidth = w
        transformedForHeight = h
    }

    /** L38 aspect lock: net uniform scale at sy, pivot centered (DuelActivity pattern). */
    private fun lockAspect(view: View, register: Boolean = true) {
        if (register && view !in aspectLocked) aspectLocked += view
        view.scaleX = aspectCounter
        view.scaleY = 1f
    }

    /** Frame placement: (left, top) position PLUS size in frame px (never right/bottom). */
    private fun frameLayoutParams(left: Float, top: Float, width: Float, height: Float) =
        FrameLayout.LayoutParams(width.toInt().coerceAtLeast(1), height.toInt().coerceAtLeast(1)).apply {
            leftMargin = left.toInt()
            topMargin = top.toInt()
        }

    /** Frame placement from a measured [FrameRect] (left/top/width/height). */
    private fun frameLayoutParams(rect: FrameRect) =
        frameLayoutParams(rect.left, rect.top, rect.width, rect.height)

    /** Drop lock registrations of rows/tiles a re-render already replaced. */
    private fun pruneLocks(subtree: android.view.ViewGroup) {
        aspectLocked.removeAll { subtree.indexOfChild(it) >= 0 }
    }

    // ------------------------------------------------------------- rendering

    private fun renderAll() {
        renderDeckList()
        renderBrowser()
        renderCounters()
        renderDetails()
    }

    private fun renderDeckList() {
        pruneLocks(deckListContent)
        // S19.15: while a card detail is open, the list hides (the detail
        // panel sits in the same clip, like the original's kaban detail).
        if (detailCardId != null) {
            deckListScroll.visibility = View.GONE
            detailPanel.visibility = View.VISIBLE
            renderCardDetail()
            return
        }
        // S19.17 idle parity: the original shows the vortex card back +
        // empty brown panel, not a text list over the vortex. The deck
        // list remains available in the right detail column (tap removes).
        deckListScroll.visibility = View.GONE
        detailPanel.visibility = View.GONE
        deckListContent.removeAllViews()
        deckListContent.removeAllViews()
        // S19.11: the validity line leads the list (the original has no header
        // status band); the full invalid reason follows when the deck is illegal.
        deckListContent.addView(rowText(DeckEditorPresenter.headerText(deckCards(), maskById, gameBit), bold = true, 10f))
        DeckEditorPresenter.statusDetail(deckCards(), maskById, gameBit)?.let { detail ->
            deckListContent.addView(rowText(detail, false, 9f))
        }
        val fusionValidation =
            DeckValidator.validateFusion(fusionCards(), subTypeById, maskById, gameBit)
        if (!fusionValidation.ok) {
            deckListContent.addView(rowText(fusionValidation.message, false, 9f))
        }
        val grouped = DeckEditorPresenter.sectionedDeckRows(names, deckCounts, typeById, subTypeById)
        if (grouped.isEmpty() && fusionCounts.isEmpty() && sideCounts.isEmpty()) {
            deckListContent.addView(
                rowText("Sin cartas: toca una carta del navegador para agregarla.", bold = false, 10f),
            )
            return
        }
        for ((sec, rows) in grouped) {
            val total = rows.sumOf { it.count }
            deckListContent.addView(rowText("${sec.label} · $total", bold = true, 11f))
            for (row in rows) {
                deckListContent.addView(
                    rowText("${row.name} ×${row.count}", bold = false, 11f).apply {
                        setOnClickListener {
                            deckCounts = DeckEditorPresenter.remove(deckCounts, row.id)
                            renderAll()
                        }
                        // S19.15: long-press opens the card detail.
                        setOnLongClickListener {
                            detailCardId = row.id
                            renderAll()
                            true
                        }
                    },
                )
            }
        }
        // S19.6: the Fusion Deck is its own panel with the game's own label
        // (dlg_textspa.bin #323 "Mi Baraja de Fusión:").
        if (fusionCounts.isNotEmpty()) {
            val total = fusionCounts.values.sum()
            deckListContent.addView(rowText("Mi Baraja de Fusión: · $total", bold = true, 11f))
            for ((id, count) in fusionCounts) {
                deckListContent.addView(
                    rowText("${names[id] ?: "Carta #$id"} ×$count", bold = false, 11f).apply {
                        setOnClickListener {
                            fusionCounts = DeckEditorPresenter.remove(fusionCounts, id)
                            renderAll()
                        }
                        setOnLongClickListener {
                            detailCardId = id
                            renderAll()
                            true
                        }
                    },
                )
            }
        }
        // Side Deck panel (S11.4): 0..15 cards, any type, swappable between
        // duels. Shown only when it has cards; removal on tap.
        if (sideCounts.isNotEmpty()) {
            val total = sideCounts.values.sum()
            deckListContent.addView(rowText("Mi Baraja Lateral: · $total", bold = true, 11f))
            for ((id, count) in sideCounts) {
                deckListContent.addView(
                    rowText("${names[id] ?: "Carta #$id"} ×$count", bold = false, 11f).apply {
                        setOnClickListener {
                            sideCounts = DeckEditorPresenter.remove(sideCounts, id)
                            renderAll()
                        }
                        setOnLongClickListener {
                            detailCardId = id
                            renderAll()
                            true
                        }
                    },
                )
            }
        }
    }

    private fun rowText(text: String, bold: Boolean, size: Float): TextView =
        TextView(this).apply {
            this.text = text
            setTextSize(TypedValue.COMPLEX_UNIT_PX, size)
            setTextColor(0xFF5A1E08.toInt())
            if (bold) typeface = Typeface.DEFAULT_BOLD
            setPadding(6, 5, 6, 5)
            gravity = Gravity.CENTER_VERTICAL
            lockAspect(this)
        }

    /**
     * S19.11: the original's category filters are the left counter strip
     * (`kabegami/f_*_1.bmp` icons + per-type counts, total below). Tapping
     * a row filters the grid to that category; the total row shows all.
     */
    private fun buildCounterStrip() {
        counterHosts.clear()
        counterIcons.clear()
        counterCounts.clear()
        val cats = listOf(
            DeckCategory.NORMAL, DeckCategory.EFECTO, DeckCategory.MAGIA,
            DeckCategory.TRAMPA, DeckCategory.RITUAL,
        )
        cats.forEachIndexed { i, cat ->
            val host = FrameLayout(this)
            val icon = ImageView(this).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
            host.addView(icon, frameLayoutParams(4f, 3f, 26f, 18f))
            val count = TextView(this).apply {
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_PX, 16f)
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(0xFFFFFFFF.toInt())
            }
            host.addView(
                count,
                frameLayoutParams(0f, 21f, DeckEditorFrame.COUNTER_X1 - DeckEditorFrame.COUNTER_X0, 29f),
            )
            host.setOnClickListener {
                if (category != cat || sideMode) {
                    category = cat
                    sideMode = false
                    page = 0
                    renderAll()
                }
            }
            frameContainer.addView(host, frameLayoutParams(DeckEditorFrame.counterRow(i)))
            lockAspect(host)
            counterHosts += host
            counterIcons += icon
            counterCounts += count
        }
        counterTotalHost = FrameLayout(this)
        counterTotalIcon = ImageView(this).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
        counterTotalHost.addView(counterTotalIcon, frameLayoutParams(4f, 3f, 26f, 18f))
        counterTotalView = TextView(this).apply {
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_PX, 18f)
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(0xFFFFFFFF.toInt())
        }
        counterTotalHost.addView(
            counterTotalView,
            frameLayoutParams(0f, 21f, DeckEditorFrame.COUNTER_X1 - DeckEditorFrame.COUNTER_X0, 29f),
        )
        counterTotalHost.setOnClickListener {
            if (category != DeckCategory.TODAS || sideMode) {
                category = DeckCategory.TODAS
                sideMode = false
                page = 0
                renderAll()
            }
        }
        frameContainer.addView(counterTotalHost, frameLayoutParams(DeckEditorFrame.counterTotal))
        lockAspect(counterTotalHost)
    }

    /** S19.11: refresh the counter strip counts and the side/fusion counts. */
    private fun renderCounters() {
        val counts = DeckEditorPresenter.categoryCounts(deckCounts, typeById, subTypeById)
        val cats = listOf(
            DeckCategory.NORMAL, DeckCategory.EFECTO, DeckCategory.MAGIA,
            DeckCategory.TRAMPA, DeckCategory.RITUAL,
        )
        cats.forEachIndexed { i, cat ->
            counterCounts[i].text = (counts[cat] ?: 0).toString()
            counterHosts[i].background = counterChip(active = !sideMode && category == cat)
        }
        counterTotalView.text = (counts[DeckCategory.TODAS] ?: 0).toString()
        counterTotalHost.background = counterChip(active = !sideMode && category == DeckCategory.TODAS)
        // S19.29: the swap arrows are painted art now; only the chip
        // fallback (before the art loads) is repainted here.
        if (swapArrowBm == null) lateralBtn.background = chipBackground(active = sideMode)
        filterBtn.background = chipBackground(active = filterVisible)
        sideCountView.text = sideCounts.values.sum().toString()
        fusionCountView.text = fusionCounts.values.sum().toString()
        val firstFusion = fusionCounts.keys.firstOrNull()
        if (firstFusion != null) {
            fusionMiniView.setImageBitmap(cardArt.mini(firstFusion))
            fusionMiniView.visibility = View.VISIBLE
        } else {
            fusionMiniView.visibility = View.GONE
        }
    }

    private fun counterChip(active: Boolean): GradientDrawable? {
        // S19.18: the capsules are PAINTED in kabegami_c at native size
        // (224,0)-(691,600) - the port only draws icon + number over them.
        return null
    }

    /** Styled-button background, optionally in the active (pushed) shade. */
    private fun chipBackground(active: Boolean) = GradientDrawable().apply {
        setColor(if (active) 0xF0B87830.toInt() else 0xE8C89A5C.toInt())
        setStroke(2, 0xFF6B3A12.toInt())
        cornerRadius = 6f
    }

    private fun counterInk(cat: DeckCategory) = when (cat) {
        DeckCategory.NORMAL -> 0xFF8A4A12
        DeckCategory.EFECTO -> 0xFFA02020
        DeckCategory.MAGIA -> 0xFF2E6B2E
        DeckCategory.TRAMPA -> 0xFF6B2E8A
        DeckCategory.RITUAL -> 0xFF2E4A8A
        DeckCategory.FUSION, DeckCategory.TODAS -> 0xFF3A1004
    }.toInt()

    /**
     * S19.12: the right detail stat column — one row per card instance of
     * the main deck (mini + ATK/DEF stacked, blank for spells/traps, like
     * the original's kaban_detail rows). Tap removes one copy, synced with
     * the left deck list (both call renderAll).
     */
    private fun renderDetails() {
        pruneLocks(detailContent)
        detailContent.removeAllViews()
        val rows = DeckEditorPresenter.detailRows(names, deckCounts, typeById, subTypeById, atkById, defById, attrById)
        if (rows.isEmpty()) {
            detailContent.addView(
                rowText("Sin cartas", bold = false, 9f).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, DeckEditorFrame.DETAIL_ROW_H.toInt(),
                    )
                },
            )
            return
        }
        for (row in rows) {
            detailContent.addView(detailRowView(row))
            detailContent.addView(
                View(this).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, 1,
                    )
                    setBackgroundColor(0xFF8A6234.toInt())
                },
            )
        }
        updateDetailThumb()
    }

    /** S19.25: bold orange oval outline bitmap (94x54) over the numbers. */
    private fun createOvalOutline(): Bitmap {
        val oval = Bitmap.createBitmap(94, 54, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(oval)
        val paint = android.graphics.Paint().apply {
            isAntiAlias = true
            style = android.graphics.Paint.Style.STROKE
            strokeWidth = 1.5f
            color = 0xFFC87020.toInt()
        }
        canvas.drawOval(android.graphics.RectF(34f, 3f, 96f, 51f), paint)
        return oval
    }

    private fun detailRowView(row: DeckEditorPresenter.DetailRow): View {
        val host = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, DeckEditorFrame.DETAIL_ROW_H.toInt(),
            )
            // S19.21: the original's oval slot background (kaban.bmp slot
            // crop) as an image behind the row instead of a flat fill.
            if (detailSlotBm != null) {
                addView(
                    ImageView(this@DeckEditorActivity).apply {
                        scaleType = ImageView.ScaleType.FIT_XY
                        setImageBitmap(detailSlotBm)
                    },
                    // S19.23: the original's ovals are taller than the
                    // row (they overlap the neighbours), centred on the
                    // row - stretched 94x90 at top -18.
                    frameLayoutParams(0f, -18f, 94f, 90f),
                )
            }
            // S19.25: bold orange oval outline over the numbers like the
            // original (the slot art alone renders it too faint).
            if (ovalOverlayBm == null) {
                ovalOverlayBm = createOvalOutline()
            }
            addView(
                ImageView(this@DeckEditorActivity).apply {
                    scaleType = ImageView.ScaleType.FIT_XY
                    setImageBitmap(ovalOverlayBm)
                },
                frameLayoutParams(0f, 0f, 94f, 54f),
            )
            if (detailSlotBm == null) {
                setBackgroundColor(0xFFE8D0A0.toInt())
            }
            isClickable = true
            setOnClickListener {
                deckCounts = DeckEditorPresenter.remove(deckCounts, row.id)
                renderAll()
            }
            // S19.15: long-press opens the card detail (tap removes).
            setOnLongClickListener {
                detailCardId = row.id
                renderAll()
                true
            }
            contentDescription = "Quitar una copia de ${row.name}"
        }
        if (detailCollapsed) {
            // S19.27 arrows closed: mini + big numbers only (like the
            // original's collapsed column).
            val mini = ImageView(this).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                layoutParams = frameLayoutParams(2f, 2f, 38f, 50f)
                setImageBitmap(cardArt.mini(row.id))
                // Original collapsed minis are faded (watermark-like).
                alpha = 0.5f
            }
            host.addView(mini)
            if (row.atk > 0 || row.def > 0) {
                host.addView(
                    TextView(this).apply {
                        text = row.atk.toString()
                        gravity = Gravity.CENTER
                        setTextSize(TypedValue.COMPLEX_UNIT_PX, 18f)
                        typeface = Typeface.DEFAULT_BOLD
                        setTextColor(0xFF6B0F0F.toInt())
                        layoutParams = frameLayoutParams(42f, 3f, 50f, 24f)
                    },
                )
                host.addView(
                    TextView(this).apply {
                        text = row.def.toString()
                        gravity = Gravity.CENTER
                        setTextSize(TypedValue.COMPLEX_UNIT_PX, 18f)
                        typeface = Typeface.DEFAULT_BOLD
                        setTextColor(0xFF6B0F0F.toInt())
                        layoutParams = frameLayoutParams(42f, 27f, 50f, 24f)
                    },
                )
            }
        } else {
            // S19.27 expanded (like the original): faded mini on the
            // left + NAME + ATK/DEF stacked under it + attribute icon +
            // copies badge over the parchment ovals.
            val mini = ImageView(this).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                layoutParams = frameLayoutParams(2f, 4f, 34f, 46f)
                setImageBitmap(cardArt.mini(row.id))
                alpha = 0.5f
            }
            host.addView(mini)
            host.addView(
                TextView(this).apply {
                    text = row.name
                    gravity = Gravity.CENTER_VERTICAL
                    setTextSize(TypedValue.COMPLEX_UNIT_PX, 8f)
                    typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
                    setTextColor(0xFF6B0F0F.toInt())
                    maxLines = 1
                    setSingleLine(true)
                    layoutParams = frameLayoutParams(38f, 6f, 54f, 18f)
                },
            )
            if (row.atk > 0 || row.def > 0) {
                host.addView(
                    TextView(this).apply {
                        text = "${row.atk}\n${row.def}"
                        gravity = Gravity.START
                        setTextSize(TypedValue.COMPLEX_UNIT_PX, 12f)
                        typeface = Typeface.DEFAULT_BOLD
                        setTextColor(0xFF6B0F0F.toInt())
                        layoutParams = frameLayoutParams(38f, 24f, 30f, 26f)
                    },
                )
            }
            // S19.25: attribute/type icon (zokusei strip) like the original.
            zokuseiIcon(row.iconX)?.let { icon ->
                host.addView(
                    ImageView(this).apply {
                        scaleType = ImageView.ScaleType.FIT_XY
                        setImageBitmap(icon)
                        layoutParams = frameLayoutParams(70f, 32f, 16f, 16f)
                    },
                )
            }
            // S19.19: copies are NOT duplicated as rows - the row shows one
            // card with the count badge (like the original's "3"/"5").
            if (row.count > 1) {
                host.addView(
                    TextView(this).apply {
                        text = row.count.toString()
                        gravity = Gravity.CENTER
                        setTextSize(TypedValue.COMPLEX_UNIT_PX, 10f)
                        typeface = Typeface.DEFAULT_BOLD
                        setTextColor(0xFFFFFFFF.toInt())
                        setShadowLayer(3f, 1f, 1f, 0xFF000000.toInt())
                        layoutParams = frameLayoutParams(84f, 30f, 9f, 16f)
                    },
                )
            }
        }
        lockAspect(host)
        return host
    }

    /**
     * S19.13: position the bar_long thumb in the detail track by scroll
     * ratio (the original's moving thumb; bar_long is 16x135 native).
     */
    private fun updateDetailThumb(scrollY: Int = detailScroll.scrollY) {
        if (!::detailThumbView.isInitialized) return
        val track = DeckEditorFrame.detailTrack
        val contentH = detailContent.height
        val viewportH = detailScroll.height
        val maxScroll = (contentH - viewportH).coerceAtLeast(1)
        val ratio = (scrollY.toFloat() / maxScroll).coerceIn(0f, 1f)
        // S19.18: fixed gold-oval thumb (kaban_bar native 18x68).
        val thumbH = 68f
        val y = track.top + ratio * (track.height - thumbH)
        detailThumbView.layoutParams = frameLayoutParams(track.left, y, track.width, thumbH)
    }

    /**
     * S19.15: fills the left-panel detail (name, big art, type, description,
     * ATK/DEF) for the long-pressed card, like the original's kaban detail.
     */
    private fun renderCardDetail() {
        val info = detailCardId?.let {
            DeckEditorPresenter.detailInfo(it, names, typeById, subTypeById, atkById, defById, levelById, descById)
        } ?: return
        detailNameView.text = info.name.uppercase()
        detailArtView.setImageBitmap(cardArt.full(info.id))
        detailTypeView.text = if (info.level > 0) {
            "${info.typeLabel} · Nivel ${info.level}"
        } else {
            info.typeLabel
        }
        detailDescView.text = info.description
        detailStatsView.text = if (info.atk > 0 || info.def > 0) {
            "ATK/ ${info.atk}   DEF/ ${info.def}"
        } else {
            ""
        }
        detailDescScroll.scrollTo(0, 0)
        listOf(detailNameView, detailTypeView, detailDescView, detailStatsView)
            .forEach { lockAspect(it) }
        lockAspect(detailArtView)
    }

    private fun renderBrowser() {
        pruneLocks(browserHost)
        browserHost.removeAllViews()
        val rows = if (sideMode) {
            // Side editing lists the whole pool (keeps the S19.8 semantics).
            DeckEditorPresenter.rows(
                poolIds = poolIds,
                names = names,
                owned = owned,
                deckCounts = browserCounts(),
                query = "",
                ownedOnly = false,
            )
        } else {
            DeckEditorPresenter.categoryRows(
                category = category,
                poolIds = poolIds,
                typeById = typeById,
                names = names,
                owned = owned,
                deckCounts = browserCounts(),
                query = "",
                ownedOnly = false,
                subTypeById = subTypeById,
            )
        }
        // S19.13: the filter_small sort (pool grid order).
        val sorted = DeckEditorPresenter.sortRows(rows, sortBy, atkById, defById, levelById, attrById, typeById, names)
        val pages = DeckEditorPresenter.pageCount(sorted.size, DeckEditorFrame.PAGE_SIZE)
        page = page.coerceIn(0, pages - 1)
        pageLabel.text = "${page + 1} / $pages"
        refreshSortButtons()
        if (sorted.isEmpty()) {
            val empty = TextView(this).apply {
                text = "Ninguna carta coincide con el filtro."
                setTextSize(TypedValue.COMPLEX_UNIT_PX, 12f)
                setTextColor(0xFF5A1E08.toInt())
                gravity = Gravity.CENTER
                lockAspect(this)
            }
            browserHost.addView(
                empty,
                frameLayoutParams(
                    DeckEditorFrame.GRID_X0, DeckEditorFrame.GRID_Y0,
                    DeckEditorFrame.GRID_COLS * DeckEditorFrame.TILE_PITCH_X,
                    DeckEditorFrame.GRID_ROWS * DeckEditorFrame.TILE_PITCH_Y,
                ),
            )
        }
        val pageRows = DeckEditorPresenter.pageSlice(sorted, page, DeckEditorFrame.PAGE_SIZE)
        for ((index, row) in pageRows.withIndex()) {
            val col = index % DeckEditorFrame.GRID_COLS
            val rowIdx = index / DeckEditorFrame.GRID_COLS
            browserHost.addView(tileView(row, col, rowIdx))
        }
    }

    /**
     * One browse tile: the FULL card (name + art + text box), no frame
     * overlay and no count strip — measured on the original capture
     * (S19.17): full cards 39x68 at pitch 39x95, touching horizontally.
     */
    private fun tileView(row: DeckEditorRow, col: Int, rowIdx: Int): View {
        val rect = DeckEditorFrame.tileRect(col, rowIdx)
        val host = FrameLayout(this).apply {
            layoutParams = frameLayoutParams(rect.left, rect.top, DeckEditorFrame.TILE_W, DeckEditorFrame.TILE_H)
            isClickable = row.enabled
            isEnabled = row.enabled
        }
        val mini = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            setBackgroundColor(0xFF16100A.toInt())
            layoutParams = frameLayoutParams(0f, 0f, DeckEditorFrame.TILE_W, DeckEditorFrame.TILE_H)
            setImageBitmap(cardArt.full(row.id) ?: cardArt.mini(row.id))
        }
        host.addView(mini)
        // S19.19: a card available for deck building shows once with the
        // in-deck count badge (like the original's "2"), never duplicated.
        if (row.inDeck > 0) {
            host.addView(
                TextView(this).apply {
                    text = row.inDeck.toString()
                    gravity = Gravity.CENTER
                    setTextSize(TypedValue.COMPLEX_UNIT_PX, 11f)
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(0xFFFFFFFF.toInt())
                    setShadowLayer(3f, 1f, 1f, 0xFF000000.toInt())
                    layoutParams = frameLayoutParams(DeckEditorFrame.TILE_W - 15f, DeckEditorFrame.TILE_H - 16f, 15f, 16f)
                },
            )
        }
        if (row.enabled) {
            host.setOnClickListener { onCardTapped(row.id) }
            // S19.15: long-press opens the card detail in the left panel
            // (original's click-to-select); tap still adds.
            host.setOnLongClickListener {
                detailCardId = row.id
                renderAll()
                true
            }
        } else {
            // Visible but locked: the S10 progression display.
            host.contentDescription = "No posees ${row.name}"
        }
        lockAspect(host)
        return host
    }

    private fun onCardTapped(id: Int) {
        val counts = browserCounts()
        when (val result = DeckEditorPresenter.add(counts, owned, id)) {
            is AddResult.Added -> {
                when {
                    sideMode -> sideCounts = result.deckCounts
                    // A tap routes by the card's own pile wherever it was
                    // browsed (Todas shows the whole pool, so a Fusion
                    // monster tapped there still lands in the fusion deck).
                    DeckEditorPresenter.sectionOf(typeById[id], subTypeById[id]) ==
                        DeckSection.FUSION -> fusionCounts = result.deckCounts
                    else -> deckCounts = result.deckCounts
                }
                renderAll()
            }
            is AddResult.Rejected -> Toast.makeText(this, result.message, Toast.LENGTH_SHORT).show()
        }
    }

    private fun changePage(delta: Int) {
        val rows = if (sideMode) {
            DeckEditorPresenter.rows(
                poolIds = poolIds, names = names, owned = owned,
                deckCounts = browserCounts(),
                query = "", ownedOnly = false,
            )
        } else {
            DeckEditorPresenter.categoryRows(
                category = category, poolIds = poolIds, typeById = typeById,
                names = names, owned = owned, deckCounts = browserCounts(),
                query = "", ownedOnly = false,
                subTypeById = subTypeById,
            )
        }
        val pages = DeckEditorPresenter.pageCount(rows.size, DeckEditorFrame.PAGE_SIZE)
        val next = (page + delta).coerceIn(0, pages - 1)
        if (next != page) {
            page = next
            renderBrowser()
        }
    }

    /** S19.29: show/hide the original filter modal (art + six plaques). */
    private fun toggleFilter() {
        filterVisible = !filterVisible
        val visibility = if (filterVisible) View.VISIBLE else View.GONE
        filterPanelArt.visibility = visibility
        filterSlots.forEach { it.visibility = visibility }
        filterBtn.background = chipBackground(active = filterVisible)
    }

    /**
     * S19.29: the active plaque shows the original's pushed art
     * (`filters_btn_*_2.bmp`, the yellow state). Idle plaques draw nothing
     * because `w_filter_small.bmp` already paints their green label.
     */
    private fun refreshSortButtons() {
        val order = listOf(
            PoolSort.NAME, PoolSort.ATK, PoolSort.DEF,
            PoolSort.TYPE, PoolSort.ATTRIBUTE, PoolSort.LEVEL,
        )
        filterSlots.forEachIndexed { index, slot ->
            val active = order.getOrNull(index) == sortBy
            slot.setImageBitmap(if (active) filterSlotPush.getOrNull(index) else null)
        }
    }

    // ---------------------------------------------------------------- chrome

    /** waku_l_1 (56x78, green chroma) cached after the first load. */
    private var wakuFrame: Bitmap? = null
    private var wakuLoaded = false

    private fun chromeArtFrame(): Bitmap? {
        if (!wakuLoaded) {
            wakuFrame = chromeArt.loadColorKey("deck_c/kabegami/waku_l_1")
            wakuLoaded = true
        }
        return wakuFrame
    }

    /** Language-suffixed candidates: Spanish art first (port renders es).
     *  `{l}` carries its own position: `export_1_{l}` -> `export_1_s`,
     *  `{l}_back1` -> `s_back1` (joey names the language as a prefix). */
    private fun localized(base: String): List<String> =
        listOf(base.replace("{l}", "s"), base.replace("{l}", ""), base.replace("{l}", "e"))

    /** Localized art WITHOUT chroma keying (opaque windows/buttons).
     *  The `w_*` windows are full-bleed paintings (the key color lives
     *  inside the art); auto-keying punched halo pixels into their edges. */
    private fun chromePlain(base: String): Bitmap? {
        for (candidate in localized(base)) {
            chromeArt.load(candidate)?.let { return it }
        }
        return null
    }

    /** S19.29: `w_filter_small` and the `filters_btn_*` plaques ship on a
     *  magenta (181,65,255) matte instead of the usual green key. */
    private val FILTER_KEY = 0xFFB541FF.toInt()

    /** Localized + magenta-keyed chrome art (filter modal / plaques). */
    private fun chromeKeyed(base: String, key: Int): Bitmap? {
        for (candidate in localized(base)) {
            chromeArt.loadKeyed(candidate, key)?.let { return it }
        }
        return null
    }

    /**
     * S19.29: the swap-arrow sprite is a rectangular crop of `kaban.bmp`,
     * so its parchment would show as a lighter box over the column's flat
     * cream. Nothing keys it out (the shaft's pale pink overlaps the
     * parchment's luminance), so rebuild the alpha from ink darkness plus
     * magenta saturation and composite over [background].
     */
    private fun blendArrow(source: Bitmap, background: Int = 0xFFEAD5A8.toInt()): Bitmap {
        val w = source.width
        val h = source.height
        val px = IntArray(w * h)
        source.getPixels(px, 0, w, 0, 0, w, h)
        val br = (background shr 16) and 0xFF
        val bg = (background shr 8) and 0xFF
        val bb = background and 0xFF
        for (i in px.indices) {
            val p = px[i]
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            val lum = 0.299f * r + 0.587f * g + 0.114f * b
            val dark = ((200f - lum) / 60f).coerceIn(0f, 1f)
            val magenta = ((r - g - 45f) / 60f).coerceIn(0f, 1f)
            val a = if (lum > 232f) 0f else maxOf(dark, magenta)
            val nr = (r * a + br * (1f - a)).toInt().coerceIn(0, 255)
            val ng = (g * a + bg * (1f - a)).toInt().coerceIn(0, 255)
            val nb = (b * a + bb * (1f - a)).toInt().coerceIn(0, 255)
            px[i] = (0xFF shl 24) or (nr shl 16) or (ng shl 8) or nb
        }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun chromeAny(vararg paths: String): Bitmap? {
        for (path in paths) for (candidate in localized(path)) {
            // Chrome buttons only (EXPORTAR/IMPORTAR/ATRÁS idle+push, T13):
            // auto-key removes their green/magenta screen backgrounds.
            chromeArt.loadAutoKeyed(candidate)?.let { return it }
        }
        return null
    }

    /** Decoded off the UI thread (L35), applied on the main thread. */
    private fun loadChromeArt() {
        val wallpaperBm = chromeArt.load(Games.deckWallpaper(game))
        // S19.21: left panel painted art (kabegami_l, Spanish first).
        val kabanBm = chromePlain("deck_c/kabegami/kabegami_l_{l}")
        // S19.21: detail row slot (one kaban.bmp oval slot) for the row
        // background, cropped at (0,35,189,92).
        val kabanRaw = chromeArt.load("deck_c/kabegami/kaban")
        // S19.23: 94px-native crop centred on the slot oval (oval centre
        // at row-local x66, over the numbers) at 1:1 scale so the fine
        // parchment texture keeps its native contrast.
        val slotBm = kabanRaw?.let {
            if (it.height >= 92) Bitmap.createBitmap(it, 29, 35, 94, 57) else it
        }
        // S19.29: the pink swap double-arrows (`kaban.bmp` top-left art,
        // pink span x7..35 y7..29) with a 3px margin, drawn 1:1 by
        // `swapArrowView`. The crop's parchment background is blended away
        // so no box shows over the column's flat cream.
        val swapArrowBm = kabanRaw?.let {
            if (it.width >= 38 && it.height >= 32) blendArrow(Bitmap.createBitmap(it, 4, 4, 34, 28)) else null
        }
        // S19.25: attribute icon strip for the detail rows.
        val zokuseiBm = chromeArt.load("deck_c/icon/icon_zokusei")
        // S19.17: left scrollbar = gold kaban track (tiled), right strip
        // = blue right.bmp at the far edge.
        val scrollbarBm = chromeArt.load("deck_c/kabegami/kaban_bar_long")
        val rightScrollbarBm = chromeArt.load("deck_c/kabegami/right")
        val exportIdle = chromeAny("deck_c/kabegami/export_1_{l}")
        val exportPush = chromeAny("deck_c/kabegami/export_2_{l}")
        val importIdle = chromeAny("deck_c/kabegami/import_1_{l}")
        val importPush = chromeAny("deck_c/kabegami/import_2_{l}")
        val backIdle = chromeAny("deck_c/kabegami/back_1_{l}")
        val backPush = chromeAny("deck_c/kabegami/back_2_{l}")
        // S19.11: the left counter strip's f_* icons (20x11, stretched into
        // the 26x12 slots). Missing art leaves the count text as the label.
        val fIcons = listOf("f_nor_1", "f_eff_1", "f_mag_1", "f_tra_1", "f_rit_1")
            .map { chromeArt.load("deck_c/kabegami/$it") }
        val fAll = chromeArt.load("deck_c/kabegami/f_all_1")
        // S19.29: the original filter modal (`w_filter_small.bmp` 385x121)
        // and its six `filters_btn_*` idle/push plaques.
        val filterPanelBm = chromeKeyed("deck_c/filter_small_{l}/w_filter_small", FILTER_KEY)
        val filterPushBms = filterSlotAssets.map { chromeKeyed("deck_c/filter_small_{l}/${it}_2", FILTER_KEY) }
        // S19.12: the detail scrollbar art (bar_up/bar_down 16x14 arrows +
        // bar_long track, green chroma keyed like the waku frames). The long
        // variant tiles with ~4 seams instead of bar's ~8.
        val barUp = chromeArt.loadColorKey("deck_c/kabegami/bar_up")
        val barDown = chromeArt.loadColorKey("deck_c/kabegami/bar_down")
        val barTrack = chromeArt.loadColorKey("deck_c/kabegami/bar_long")
        // S19.18: the detail scrollbar thumb in the original is the gold
        // oval with the blue gem (`kaban_bar` 18x68), not the brown bar.
        // Green chroma keyed (the art ships on a green matte).
        val barThumb = chromeArt.loadColorKey("deck_c/kabegami/kaban_bar")
        // S19.14: art dialog windows + OK buttons (Spanish _s variants first).
        // Plain load (no chroma key): the windows are full-bleed paintings.
        val successWin = chromePlain("deck_c/export/w_success_{l}")
        val warningWin = chromePlain("deck_c/warning/w_warning_{l}")
        val okIdle = chromeArt.load("deck_c/export/success_o_1")
        val okPush = chromeArt.load("deck_c/export/success_o_2")
        // S19.16: vortex = card back, the left panel's background image.
        val vortexFile = File(repo.packDir(game), "cards/back.bmp")
        var vortexBm: Bitmap? = null
        if (vortexFile.isFile) {
            vortexBm = BitmapFactory.decodeFile(vortexFile.absolutePath,
                BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.RGB_565; inMutable = false })
        }
        mainHandler.post {
            if (isFinishing || isDestroyed) return@post
            successWin?.let { successWindowBm = cropMatte(it) }
            warningWin?.let { warningWindowBm = cropMatte(it) }
            dlgOkIdle = okIdle
            dlgOkPush = okPush
            if (isFinishing || isDestroyed) return@post
            wallpaperBm?.let { wallpaper.setImageBitmap(it) }
            if (kabanBm != null) {
                kabanArt.setImageBitmap(kabanBm)
                // The banner and brown panel are painted in the art:
                // hide the port approximations so they don't double.
                headerTitle.visibility = View.GONE
                brownPanel.visibility = View.GONE
            }
            slotBm?.let { detailSlotBm = it }
            zokuseiBm?.let { zokuseiStrip = it }
            // Rows built before the slot loaded keep the flat fill:
            // rebuild them so the oval texture shows.
            renderDetails()
            swapArrowBm?.let {
                swapArrowView.setImageBitmap(it)
                swapArrowView.visibility = View.VISIBLE
                lateralBtn.text = ""
                lateralBtn.background = null
            }
            filterPanelBm?.let { filterPanelArt.setImageBitmap(it) }
            filterSlotPush.clear()
            filterSlotPush.addAll(filterPushBms)
            refreshSortButtons()
            scrollbarBm?.let { scrollbarArt.setImageBitmap(tiledVertical(it, scrollbarArt.height)) }
            rightScrollbarBm?.let { rightScrollbarView.setImageBitmap(it) }
            vortexBm?.let { vortexView.setImageBitmap(it) }
            exportIdle?.let { applyButtonArt(exportBtn, it, exportPush) }
            importIdle?.let { applyButtonArt(importBtn, it, importPush) }
            backIdle?.let { applyButtonArt(backBtn, it, backPush) }
            // S19.21: the buttons are painted in kabegami_l at exact
            // positions - keep the port views as transparent hit targets
            // so the art doesn't double (ghosting from a few px offset).
            if (kabanBm != null) {
                listOf(exportBtn, importBtn, backBtn).forEach {
                    it.background = null
                    it.setOnTouchListener(null)
                }
                exportBtn.setOnClickListener { launchExport() }
                importBtn.setOnClickListener { launchImport() }
                backBtn.setOnClickListener { finishSaving() }
            }
            fIcons.forEachIndexed { i, bm -> bm?.let { counterIcons.getOrNull(i)?.setImageBitmap(it) } }
            fAll?.let { counterTotalIcon.setImageBitmap(it) }
            barUp?.let { applyButtonArt(detailScrollUpBtn, it, null) }
            barDown?.let { applyButtonArt(detailScrollDownBtn, it, null) }
            // barTrack intentionally not drawn (see detailTrackView). The
            // right.bmp centre stripes are the original's track.
            barThumb?.let { detailThumbView.setImageBitmap(it) }
            // Re-render so the tiles pick up the waku_l frame.
            renderBrowser()
        }
    }

    /** Crops the magenta key matte from the dialog window art sides
     *  (the `w_*` BMPs carry a 1px key frame left/right). */
    private fun cropMatte(bm: Bitmap): Bitmap {
        if (bm.width <= 4) return bm
        return Bitmap.createBitmap(bm, 2, 0, bm.width - 4, bm.height)
    }

    /** Tiles a thin strip texture vertically to [height] (no vertical stretch). */
    private fun tiledVertical(src: Bitmap, height: Int): Bitmap {
        if (src.height <= 0 || height <= 0) return src
        val out = Bitmap.createBitmap(src.width, height, src.config ?: Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(out)
        var y = 0
        while (y < height) {
            c.drawBitmap(src, 0f, y.toFloat(), null)
            y += src.height
        }
        src.recycle()
        return out
    }

    // ------------------------------------------------------- art dialogs (S19.14)

    /**
     * Shows the original's success window (`w_success_s` 386x88 + OK art),
     * centered like the original centers dialogs; the OK runs [after].
     * Falls back to the plain Toast when the art is missing.
     */
    private fun showSuccessDialog(after: () -> Unit) {
        val window = successWindowBm ?: return legacySuccess(after)
        if (dlgShowing) return
        dlgShowing = true
        val dlg = android.app.Dialog(this, android.R.style.Theme_Translucent_NoTitleBar)
        dlg.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
        dlg.window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
        dlg.setCancelable(false)
        dlg.setCanceledOnTouchOutside(false)
        val root = FrameLayout(this)
        val (sx, sy) = dialogScales()
        dlg.setContentView(
            root,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT,
            ),
        )
        val win = DeckDialogFrame.successWindow
        val winView = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            setImageBitmap(window)
        }
        root.addView(
            winView,
            FrameLayout.LayoutParams((win.width * sx).toInt(), (win.height * sy).toInt()).apply {
                leftMargin = (win.left * sx).toInt()
                topMargin = (win.top * sy).toInt()
            },
        )
        val ok = DeckDialogFrame.successOk
        val okView = artDialogButton(dlgOkIdle, dlgOkPush) {
            dlg.dismiss()
            dlgShowing = false
            after()
        }
        root.addView(
            okView,
            FrameLayout.LayoutParams((ok.width * sx).toInt(), (ok.height * sy).toInt()).apply {
                leftMargin = (ok.left * sx).toInt()
                topMargin = (ok.top * sy).toInt()
            },
        )
        dlg.setOnDismissListener {
            dlgShowing = false
        }
        dlg.show()
    }

    /**
     * Shows the original's warning window (`w_warning_s` 344x192 at
     * (53,45) + OK art) with [message] in its text area. The OK dismisses
     * (Corregir). When [withForceSave], a second styled button offers
     * [onForce] (Guardar igual) - the port-only force-save choice.
     * Falls back to the plain AlertDialog when the art is missing.
     */
    private fun showWarningDialog(message: String, withForceSave: Boolean, onForce: () -> Unit = {}) {
        val window = warningWindowBm ?: return legacyWarning(message, withForceSave, onForce)
        if (dlgShowing) return
        dlgShowing = true
        val dlg = android.app.Dialog(this, android.R.style.Theme_Translucent_NoTitleBar)
        dlg.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
        dlg.window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
        dlg.setCancelable(false)
        dlg.setCanceledOnTouchOutside(false)
        val root = FrameLayout(this)
        val (sx, sy) = dialogScales()
        dlg.setContentView(
            root,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT,
            ),
        )
        val win = DeckDialogFrame.warningWindow
        val winView = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            setImageBitmap(window)
        }
        root.addView(
            winView,
            FrameLayout.LayoutParams((win.width * sx).toInt(), (win.height * sy).toInt()).apply {
                leftMargin = (win.left * sx).toInt()
                topMargin = (win.top * sy).toInt()
            },
        )
        // Message in the window's text area (scrollable, like the original's
        // bar_w scrollbar slot; touch scrolling serves it).
        val msgRect = DeckDialogFrame.warningMessage
        val scroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false }
        val msg = TextView(this).apply {
            text = message
            setTextSize(TypedValue.COMPLEX_UNIT_PX, 11f)
            setTextColor(0xFFFFFFFF.toInt())
            setPadding((4 * sx).toInt(), (4 * sy).toInt(), (4 * sx).toInt(), (4 * sy).toInt())
        }
        scroll.addView(
            msg,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT),
        )
        root.addView(
            scroll,
            FrameLayout.LayoutParams((msgRect.width * sx).toInt(), (msgRect.height * sy).toInt()).apply {
                leftMargin = (msgRect.left * sx).toInt()
                topMargin = (msgRect.top * sy).toInt()
            },
        )
        val ok = DeckDialogFrame.warningOk
        val okView = artDialogButton(dlgOkIdle, dlgOkPush) {
            dlg.dismiss()
            dlgShowing = false
        }
        root.addView(
            okView,
            FrameLayout.LayoutParams((ok.width * sx).toInt(), (ok.height * sy).toInt()).apply {
                leftMargin = (ok.left * sx).toInt()
                topMargin = (ok.top * sy).toInt()
            },
        )
        if (withForceSave) {
            val force = DeckDialogFrame.warningForce
            val forceBtn = TextView(this).apply {
                text = "Guardar igual"
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_PX, 10f)
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(0xFF3A1004.toInt())
                background = buttonDrawable()
                setOnClickListener {
                    dlg.dismiss()
                    dlgShowing = false
                    onForce()
                }
            }
            root.addView(
                forceBtn,
                FrameLayout.LayoutParams((force.width * sx).toInt(), (force.height * sy).toInt()).apply {
                    leftMargin = (force.left * sx).toInt()
                    topMargin = (force.top * sy).toInt()
                },
            )
        }
        dlg.setOnDismissListener {
            dlgShowing = false
        }
        dlg.show()
    }

    /** Dialog scales: the frame's own per-axis mapping (sx = w/800, sy = h/600),
     *  so windows/buttons land exactly where the frame coords say. */
    private fun dialogScales(): Pair<Float, Float> {
        val t = FrameMapper.compute(
            resources.displayMetrics.widthPixels, resources.displayMetrics.heightPixels,
        )
        return t.sx to t.sy
    }

    /** OK button: original art (idle/push) or a styled text fallback. */
    private fun artDialogButton(idle: Bitmap?, pressed: Bitmap?, action: () -> Unit): View {
        if (idle != null) {
            return ImageView(this).apply {
                scaleType = ImageView.ScaleType.FIT_XY
                setImageBitmap(idle)
                isClickable = true
                setOnTouchListener { v, event ->
                    when (event.actionMasked) {
                        MotionEvent.ACTION_DOWN -> pressed?.let { setImageBitmap(it) }
                        MotionEvent.ACTION_UP -> {
                            setImageBitmap(idle)
                            performClick()
                        }
                        MotionEvent.ACTION_CANCEL -> setImageBitmap(idle)
                    }
                    true
                }
                setOnClickListener { action() }
            }
        }
        return TextView(this).apply {
            text = "OK"
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_PX, 10f)
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(0xFF3A1004.toInt())
            background = buttonDrawable()
            setOnClickListener { action() }
        }
    }

    private fun legacySuccess(after: () -> Unit) {
        Toast.makeText(this, "Mazo guardado.", Toast.LENGTH_SHORT).show()
        after()
    }

    private fun legacyWarning(message: String, withForceSave: Boolean, onForce: () -> Unit) {
        val builder = AlertDialog.Builder(this)
            .setTitle("Mazo inválido")
            .setMessage(message)
        if (withForceSave) {
            builder.setNegativeButton("Guardar igual") { _, _ -> onForce() }
        }
        builder.setPositiveButton("Corregir", null)
        builder.show()
    }

    /**
     * Swap a styled fallback for the original art: background + exact art
     * size, press state via the _2/"push" variant, click preserved.
     */
    private fun applyButtonArt(view: TextView, idle: Bitmap, pressed: Bitmap?) {
        val idleDrawable = BitmapDrawable(resources, idle)
        val pressedDrawable = pressed?.let { BitmapDrawable(resources, it) }
        view.text = ""
        view.background = idleDrawable
        val lp = view.layoutParams as FrameLayout.LayoutParams
        lp.width = idle.width
        lp.height = idle.height
        view.layoutParams = lp
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> if (pressedDrawable != null) v.background = pressedDrawable
                MotionEvent.ACTION_UP -> {
                    v.background = idleDrawable
                    v.performClick()
                }
                MotionEvent.ACTION_CANCEL -> v.background = idleDrawable
            }
            true
        }
    }

    // ----------------------------------------------------------------- save

    private fun saveDeck() {
        val cards = deckCards()
        val fusion = fusionCards()
        val side = sideCards()
        val main = DeckValidator.validate(cards, maskById, gameBit)
        val fusionResult = DeckValidator.validateFusion(fusion, subTypeById, maskById, gameBit)
        val sideResult = DeckValidator.validateSide(side, maskById, gameBit)
        if (main.ok && fusionResult.ok && sideResult.ok) {
            persist(cards, fusion, side)
            return
        }
        val message = listOf(main, fusionResult, sideResult)
            .filter { !it.ok }
            .joinToString("\n\n") { it.message }
        // S19.14: the original's warning window (OK = corregir, second
        // port-only button = guardar igual); AlertDialog fallback.
        showWarningDialog(message, withForceSave = true) { persist(cards, fusion, side) }
    }

    private fun launchExport() {
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_TITLE, "$game.ydc")
        }
        startActivityForResult(intent, REQUEST_EXPORT)
    }

    private fun exportToFile(uri: Uri) {
        try {
            val bytes = DeckBytes.encode(deckCards().toIntArray(), fusionCards().toIntArray())
            contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
            // S19.14: original's success window replaces the Toast.
            showSuccessDialog {}
        } catch (e: Exception) {
            Toast.makeText(this, "No se pudo exportar: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun launchImport() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }
        startActivityForResult(intent, REQUEST_IMPORT)
    }

    private fun importFromFile(uri: Uri) {
        try {
            val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return
            val decoded = DeckBytes.decode(NativeEngine, bytes)
            if (decoded == null) {
                // S19.14: warning window (single OK); Toast fallback inside.
                showWarningDialog("Archivo no válido: no se pudo leer el mazo.", withForceSave = false)
                return
            }
            deckCounts = decoded.first.toList().groupingBy { it }.eachCount()
            fusionCounts = decoded.second.toList().groupingBy { it }.eachCount()
            sideCounts = emptyMap()
            loadedDeck = null
            renderAll()
            showSuccessDialog {}
        } catch (e: Exception) {
            Toast.makeText(this, "No se pudo importar: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        when (requestCode) {
            REQUEST_EXPORT -> exportToFile(uri)
            REQUEST_IMPORT -> importFromFile(uri)
        }
    }

    /**
     * S19.28: Atrás persists the deck silently (like the original
     * return) and finishes. An invalid deck is discarded, as the
     * original never blocks the return with a save dialog.
     */
    private fun finishSaving() {
        val cards = deckCards()
        val fusion = fusionCards()
        val side = sideCards()
        val main = DeckValidator.validate(cards, maskById, gameBit)
        val fusionResult = DeckValidator.validateFusion(fusion, subTypeById, maskById, gameBit)
        val sideResult = DeckValidator.validateSide(side, maskById, gameBit)
        if (main.ok && fusionResult.ok && sideResult.ok) {
            deckStore.save(game, cards, fusion, side)
        }
        finish()
    }

    private fun persist(cards: List<Int>, fusion: List<Int>, side: List<Int> = emptyList()) {
        deckStore.save(game, cards, fusion, side)
        // S19.14: original's success window; OK returns to the launcher like
        // the old Toast+finish. Toast fallback inside when art is missing.
        showSuccessDialog { finish() }
    }

    companion object {
        const val EXTRA_GAME = "game"
        const val REQUEST_EXPORT = 9001
        const val REQUEST_IMPORT = 9002

        fun start(context: android.content.Context, game: String) {
            context.startActivity(
                Intent(context, DeckEditorActivity::class.java).putExtra(EXTRA_GAME, game),
            )
        }
    }

    /**
     * Full-frame host that intercepts clear horizontal drags to page the
     * browser (S11.4), while taps keep flowing to the tiles below: only a
     * drag past the touch slop with |dx|>|dy| is intercepted, which cancels
     * the child click (no add-on-swipe accidents).
     */
    private class SwipeHost(context: Context, private val onSwipe: (Int) -> Unit) : FrameLayout(context) {

        private val slop = ViewConfiguration.get(context).scaledTouchSlop
        private var startX = 0f
        private var startY = 0f
        private var swiping = false

        override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startX = ev.x
                    startY = ev.y
                    swiping = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = ev.x - startX
                    val dy = ev.y - startY
                    if (kotlin.math.abs(dx) > slop && kotlin.math.abs(dx) > kotlin.math.abs(dy)) {
                        swiping = true
                        return true
                    }
                }
            }
            return super.onInterceptTouchEvent(ev)
        }

        override fun onTouchEvent(ev: MotionEvent): Boolean {
            when (ev.actionMasked) {
                MotionEvent.ACTION_UP -> {
                    if (swiping) {
                        onSwipe(if (ev.x - startX < 0f) 1 else -1)
                        swiping = false
                    }
                    return true
                }
                MotionEvent.ACTION_CANCEL -> {
                    swiping = false
                    return true
                }
            }
            return true
        }
    }
}

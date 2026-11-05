package com.reaprojects.poc.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.graphics.Bitmap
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
 * `kaban_list.txt`), and the middle-right holds the kbtn browser:
 * Todas / Normal / Efecto / Fusión / Magia / Trampa / Ritual + the yajirusi
 * arrow button (side-deck toggle) over a paged grid of
 * `waku_l`-framed mini cards with "poseídas · en mazo" counters
 * (measurements in [DeckEditorFrame]).
 *
 * S19 composition: the wallpaper's painted Deck / SideDeck / FusionDeck
 * piles live at x 617..788, so the 6x4 grid stops at x=610; the deck list
 * carries the main deck grouped by type and its own "Mi Baraja de Fusión:"
 * panel with the game's own label.
 *
 * Export/Import/Back sit at the exact `deck_c/btn_*.txt` coordinates with
 * the original EXPORTAR/IMPORTAR/ATRAS art (Spanish `_s` variants first,
 * text fallback until art loads); Filtrar / GUARDAR / CANCELAR are styled
 * buttons (no original art carries those labels).
 *
 * All list/tap/paging logic lives in [DeckEditorPresenter] (JVM-tested);
 * this class only wires Views. Functionality is unchanged: filter +
 * owned-only toggle, add/remove with the 3-copy cap and Spanish toasts,
 * cross-game deck rejection, GUARDAR/CANCELAR semantics, DeckStore JSON.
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
    private var owned: Map<Int, Int> = emptyMap()
    private var loadedDeck: DeckModel? = null

    /** Working deck as id -> copy count (insertion-ordered). */
    private var deckCounts: Map<Int, Int> = emptyMap()

    /** Fusion Deck as id -> copy count (S19.4: never counted in the 40..60). */
    private var fusionCounts: Map<Int, Int> = emptyMap()

    /** Side Deck as id -> copy count (S11.4: 0..15, swap between duels). */
    private var sideCounts: Map<Int, Int> = emptyMap()
    private var ownedOnlyOn = false

    /**
     * Browser state (S19.10): current kbtn category + page inside it; the
     * yajirusi-equivalent switch flips Main-deck <-> Side-deck editing.
     */
    private var category = DeckCategory.TODAS
    private var sideMode = false
    private var page = 0
    private var filterVisible = false

    // ------------------------------------------------------------- frame views
    private lateinit var frameContainer: FrameLayout
    private lateinit var wallpaper: ImageView
    private lateinit var kabanArt: ImageView
    private lateinit var scrollbarArt: ImageView
    private lateinit var headerTitle: TextView
    private lateinit var headerStatus: TextView
    private lateinit var deckListScroll: ScrollView
    private lateinit var deckListContent: LinearLayout
    private lateinit var browserHost: SwipeHost
    private lateinit var filterStrip: LinearLayout
    private lateinit var filterInput: EditText
    private lateinit var ownedToggle: CheckBox
    private val sectionTabs = mutableListOf<TextView>()
    private lateinit var pageLabel: TextView
    private lateinit var exportBtn: TextView
    private lateinit var importBtn: TextView
    private lateinit var backBtn: TextView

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

        // Parchment wallpaper (placeholder until loadChromeArt decodes it).
        wallpaper = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            setBackgroundColor(0xFFEAD5A8.toInt())
        }
        frameContainer.addView(
            wallpaper,
            frameLayoutParams(0f, 0f, FrameMapper.FRAME_WIDTH.toFloat(), FrameMapper.FRAME_HEIGHT.toFloat()),
        )

        // Deck list: kaban panel art + scrollbar behind an opaque cover
        // (the painted slot outlines never double up under scrolling rows).
        kabanArt = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            setBackgroundColor(0xFFF1D49B.toInt())
        }
        frameContainer.addView(kabanArt, frameLayoutParams(DeckEditorFrame.deckListPanel))
        scrollbarArt = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            setBackgroundColor(0xFF8A6A3A.toInt())
        }
        frameContainer.addView(scrollbarArt, frameLayoutParams(DeckEditorFrame.listScrollbar))

        val clip = FrameLayout(this).apply { setBackgroundColor(0xFFF1D49B.toInt()) }
        deckListScroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false }
        deckListContent = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        deckListScroll.addView(
            deckListContent,
            FrameLayout.LayoutParams(DeckEditorFrame.listContent.width.toInt(), FrameLayout.LayoutParams.WRAP_CONTENT),
        )
        clip.addView(deckListScroll, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        // Browser host BELOW the deck clip and the chrome controls: tiles
        // receive taps/swipes, while tabs/buttons/fields stay on top.
        browserHost = SwipeHost(this) { delta -> changePage(delta) }
        frameContainer.addView(
            browserHost,
            frameLayoutParams(0f, 0f, FrameMapper.FRAME_WIDTH.toFloat(), FrameMapper.FRAME_HEIGHT.toFloat()),
        )
        frameContainer.addView(clip, frameLayoutParams(DeckEditorFrame.listContent))

        // Header strip: title + deck counter/validator status + legend.
        headerTitle = TextView(this).apply {
            text = "Construcción de Deck · ${Games.label(game)}"
            setTextColor(0xFF6B1508.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_PX, 13f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER_VERTICAL
            // S19.2: the band carries the MEASURED 251 px of text (see
            // DeckEditorFrame.headerTitle); a wrap would die on the 36 px
            // band edge, so keep it on one line.
            maxLines = 1
            setShadowLayer(1.5f, 1f, 1f, 0xFFEAD5A8.toInt())
        }
        frameContainer.addView(headerTitle, frameLayoutParams(DeckEditorFrame.headerTitle))
        lockAspect(headerTitle)
        headerStatus = TextView(this).apply {
            setTextColor(0xFF6B1508.toInt())
            // S19.2: two 10 px lines fit the 4..40 band; the reason itself
            // moved to the deck list so it is never clipped here.
            setTextSize(TypedValue.COMPLEX_UNIT_PX, 10f)
            maxLines = 2
            gravity = Gravity.CENTER_VERTICAL
        }
        frameContainer.addView(headerStatus, frameLayoutParams(DeckEditorFrame.headerStatus))
        lockAspect(headerStatus)
        val legend = TextView(this).apply {
            text = "poseídas · en mazo"
            // S19.2: the mid-brown legend ink measured 2.90:1 over this wood
            // (median background luminance 0.30), below the 4.5:1 a 9 px label
            // needs. #4A0E04 is the darkest ink that still reads as the same
            // maroon family: ~4.6:1, plus a tight halo for the darker grain.
            setTextColor(0xFF4A0E04.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_PX, 9f)
            gravity = Gravity.CENTER_VERTICAL
            setShadowLayer(3f, 0f, 0f, 0xFFEAD5A8.toInt())
        }
        frameContainer.addView(legend, frameLayoutParams(DeckEditorFrame.headerLegend))
        lockAspect(legend)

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
        backBtn = navButton("Atrás", 95, 39) { finish() }
        frameContainer.addView(
            backBtn,
            frameLayoutParams(btns.backX.toFloat(), btns.backY.toFloat(), 95f, 39f),
        )

        // kbtn category row (S19.10): the original's seven pool filters
        // (kbtn_all/nor/eff/fus/mag/trp/rit -> Todas/Normal/Efecto/Fusión/
        // Magia/Trampa/Ritual) plus the eighth kbtn (yajirusi arrow) as the
        // Lateral (side-deck editing) toggle.
        sectionTabs.clear()
        DeckCategory.entries.forEach { cat ->
            val tab = TextView(this).apply {
                text = cat.label
                setTextSize(TypedValue.COMPLEX_UNIT_PX, 11f)
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setTextColor(0xFF4A120A.toInt())
                setOnClickListener {
                    if (category != cat || sideMode) {
                        category = cat
                        sideMode = false
                        page = 0
                        renderBrowser()
                    }
                }
            }
            sectionTabs += tab
            frameContainer.addView(
                tab,
                frameLayoutParams(DeckEditorFrame.tabRect(DeckCategory.entries.indexOf(cat))),
            )
            lockAspect(tab)
        }
        run {
            val tab = TextView(this).apply {
                text = "Lateral" // placeholder label for the yajirusi arrow art
                setTextSize(TypedValue.COMPLEX_UNIT_PX, 11f)
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setTextColor(0xFF4A120A.toInt())
                setOnClickListener {
                    if (!sideMode) {
                        sideMode = true
                        page = 0
                        renderBrowser()
                    }
                }
            }
            sectionTabs += tab
            frameContainer.addView(
                tab,
                frameLayoutParams(DeckEditorFrame.tabRect(DeckCategory.entries.size)),
            )
            lockAspect(tab)
        }

        // Filter strip (Filtrar toggles it): same EditText + owned-only
        // CheckBox semantics as the previous two-pane screen.
        filterStrip = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            background = panelDrawable()
            setPadding(4, 2, 4, 2)
        }
        filterInput = EditText(this).apply {
            hint = "Filtrar cartas"
            setTextSize(TypedValue.COMPLEX_UNIT_PX, 10f)
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
                override fun afterTextChanged(s: Editable?) {
                    page = 0
                    renderBrowser()
                }
            })
        }
        ownedToggle = CheckBox(this).apply {
            text = "Solo poseídas"
            setTextSize(TypedValue.COMPLEX_UNIT_PX, 9f)
            setOnCheckedChangeListener { _, checked ->
                ownedOnlyOn = checked
                page = 0
                renderBrowser()
            }
        }
        filterStrip.addView(filterInput, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
        filterStrip.addView(ownedToggle)
        frameContainer.addView(filterStrip, frameLayoutParams(DeckEditorFrame.filterStrip))
        lockAspect(filterStrip)

        // Pager + styled action row (Filtrar / GUARDAR / CANCELAR).
        val prev = pagerButton("‹") { changePage(-1) }
        frameContainer.addView(prev, frameLayoutParams(DeckEditorFrame.pagePrev))
        lockAspect(prev)
        pageLabel = TextView(this).apply {
            gravity = Gravity.CENTER
            // S19.2: the flanks are parchment chips (`buttonDrawable`), but the
            // label went naked over the DARK wood: ink vs wood measured 1.85:1.
            // Same chip as its siblings fixes it at the source, contrast ~6:1.
            setTextColor(0xFF3A1004.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_PX, 11f)
            typeface = Typeface.DEFAULT_BOLD
            background = buttonDrawable()
        }
        frameContainer.addView(pageLabel, frameLayoutParams(DeckEditorFrame.pageLabel))
        lockAspect(pageLabel)
        val next = pagerButton("›") { changePage(1) }
        frameContainer.addView(next, frameLayoutParams(DeckEditorFrame.pageNext))
        lockAspect(next)

        styledButton("Filtrar", DeckEditorFrame.buttonFilter) { toggleFilter() }
        styledButton("GUARDAR", DeckEditorFrame.buttonSave) { saveDeck() }
        styledButton("CANCELAR", DeckEditorFrame.buttonCancel) { finish() }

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
        renderHeader()
        renderDeckList()
        renderBrowser()
    }

    private fun renderHeader() {
        headerStatus.text = DeckEditorPresenter.headerText(deckCards(), maskById, gameBit)
    }

    private fun renderDeckList() {
        pruneLocks(deckListContent)
        deckListContent.removeAllViews()
        // S19.2: the full validation reason lives HERE, never in the clipped
        // header band. Main deck first, then the Fusion Deck.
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
                query = filterInput.text?.toString().orEmpty(),
                ownedOnly = ownedOnlyOn,
            )
        } else {
            DeckEditorPresenter.categoryRows(
                category = category,
                poolIds = poolIds,
                typeById = typeById,
                names = names,
                owned = owned,
                deckCounts = browserCounts(),
                query = filterInput.text?.toString().orEmpty(),
                ownedOnly = ownedOnlyOn,
                subTypeById = subTypeById,
            )
        }
        val pages = DeckEditorPresenter.pageCount(rows.size, DeckEditorFrame.PAGE_SIZE)
        page = page.coerceIn(0, pages - 1)
        pageLabel.text = "Página ${page + 1} / $pages"
        if (rows.isEmpty()) {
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
        val pageRows = DeckEditorPresenter.pageSlice(rows, page, DeckEditorFrame.PAGE_SIZE)
        for ((index, row) in pageRows.withIndex()) {
            val col = index % DeckEditorFrame.GRID_COLS
            val rowIdx = index / DeckEditorFrame.GRID_COLS
            browserHost.addView(tileView(row, col, rowIdx))
        }
        // Tab selection styling.
        sectionTabs.forEachIndexed { i, tab ->
            val active = if (i < DeckCategory.entries.size) {
                !sideMode && DeckCategory.entries[i] == category
            } else {
                sideMode
            }
            tab.background = GradientDrawable().apply {
                setColor(if (active) 0xF0B87830.toInt() else 0xB0E0C896.toInt())
                setStroke(1, 0xFF6B3A12.toInt())
                cornerRadius = 5f
            }
        }
    }

    /**
     * One browse tile: mini art FULLY VIVID on an OPAQUE dark backing,
     * waku_l frame on top, "poseidas - en mazo" counters below.
     *
     * T11e pale-ghost fix (two causes): (1) unowned tiles used to render
     * at `alpha = 0.4`, washing art + frame + counters into the parchment
     * wallpaper behind (a fresh collection dims the WHOLE grid); ownership
     * is communicated by the counters and the disabled tap instead — full
     * vivid matches the original's look (documented choice). (2) the
     * host had no background, so parchment bled through the letterbox
     * gaps of the 50x72 mini FIT_CENTERed in the 60x78 tile; a solid
     * dark backing keeps the tile opaque to its edges. Frame stays last
     * (drawn over the art).
     */
    private fun tileView(row: DeckEditorRow, col: Int, rowIdx: Int): View {
        val rect = DeckEditorFrame.tileRect(col, rowIdx)
        val host = FrameLayout(this).apply {
            layoutParams = frameLayoutParams(rect.left, rect.top, DeckEditorFrame.TILE_W, DeckEditorFrame.TILE_PITCH_Y)
            isClickable = row.enabled
            isEnabled = row.enabled
        }
        val mini = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            // Opaque backing: no parchment through the fit-center gaps.
            setBackgroundColor(0xFF16100A.toInt())
            layoutParams = frameLayoutParams(0f, 0f, DeckEditorFrame.TILE_W, DeckEditorFrame.TILE_H)
            setImageBitmap(cardArt.mini(row.id))
        }
        host.addView(mini)
        chromeArtFrame()?.let { frame ->
            val overlay = ImageView(this).apply {
                scaleType = ImageView.ScaleType.FIT_XY
                layoutParams = frameLayoutParams(0f, 0f, DeckEditorFrame.TILE_W, DeckEditorFrame.TILE_H)
                setImageBitmap(frame)
                isClickable = false
            }
            host.addView(overlay)
        }
        host.addView(
            TextView(this).apply {
                text = "${row.owned}·${row.inDeck}"
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_PX, 9f)
                setTextColor(0xFF6B1508.toInt())
                layoutParams = frameLayoutParams(
                    0f, DeckEditorFrame.TILE_H,
                    DeckEditorFrame.TILE_W, DeckEditorFrame.TILE_COUNT_H,
                )
            },
        )
        if (row.enabled) {
            host.setOnClickListener { onCardTapped(row.id) }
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
                query = filterInput.text?.toString().orEmpty(), ownedOnly = ownedOnlyOn,
            )
        } else {
            DeckEditorPresenter.categoryRows(
                category = category, poolIds = poolIds, typeById = typeById,
                names = names, owned = owned, deckCounts = browserCounts(),
                query = filterInput.text?.toString().orEmpty(), ownedOnly = ownedOnlyOn,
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

    private fun toggleFilter() {
        filterVisible = !filterVisible
        filterStrip.visibility = if (filterVisible) View.VISIBLE else View.GONE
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
        val kabanBm = chromeArt.load("deck_c/kabegami/kaban")
        val scrollbarBm = chromeArt.load("deck_c/kabegami/right")
        val exportIdle = chromeAny("deck_c/kabegami/export_1_{l}")
        val exportPush = chromeAny("deck_c/kabegami/export_2_{l}")
        val importIdle = chromeAny("deck_c/kabegami/import_1_{l}")
        val importPush = chromeAny("deck_c/kabegami/import_2_{l}")
        val backIdle = chromeAny("deck_c/kabegami/back_1_{l}")
        val backPush = chromeAny("deck_c/kabegami/back_2_{l}")
        mainHandler.post {
            if (isFinishing || isDestroyed) return@post
            wallpaperBm?.let { wallpaper.setImageBitmap(it) }
            kabanBm?.let { kabanArt.setImageBitmap(it) }
            scrollbarBm?.let { scrollbarArt.setImageBitmap(it) }
            exportIdle?.let { applyButtonArt(exportBtn, it, exportPush) }
            importIdle?.let { applyButtonArt(importBtn, it, importPush) }
            backIdle?.let { applyButtonArt(backBtn, it, backPush) }
            // Re-render so the tiles pick up the waku_l frame.
            renderBrowser()
        }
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
        AlertDialog.Builder(this)
            .setTitle("Mazo inválido")
            .setMessage(message)
            .setPositiveButton("Corregir", null)
            .setNegativeButton("Guardar igual") { _, _ -> persist(cards, fusion, side) }
            .show()
    }

    /**
     * Import button action: reload the saved deck from [DeckStore] (the
     * original's Import = load). Composed of the existing load/render
     * functions - no new persistence path.
     */
    private fun reloadDeck() {
        loadWorkingDeck()
        renderAll()
        Toast.makeText(this, "Mazo recargado del guardado.", Toast.LENGTH_SHORT).show()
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
            Toast.makeText(this, "Mazo exportado (${bytes.size} bytes).", Toast.LENGTH_SHORT).show()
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
                Toast.makeText(this, "Archivo no válido: no se pudo leer el mazo.", Toast.LENGTH_SHORT).show()
                return
            }
            deckCounts = decoded.first.toList().groupingBy { it }.eachCount()
            fusionCounts = decoded.second.toList().groupingBy { it }.eachCount()
            sideCounts = emptyMap()
            loadedDeck = null
            renderAll()
            Toast.makeText(this, "Mazo importado: ${decoded.first.size} cartas.", Toast.LENGTH_SHORT).show()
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

    private fun persist(cards: List<Int>, fusion: List<Int>, side: List<Int> = emptyList()) {
        deckStore.save(game, cards, fusion, side)
        val suffix = buildString {
            if (fusion.isNotEmpty()) append(" · fusión ${fusion.size}")
            if (side.isNotEmpty()) append(" · lateral ${side.size}")
        }
        Toast.makeText(this, "Mazo guardado: ${cards.size} cartas$suffix", Toast.LENGTH_SHORT).show()
        // Back to GameSelectActivity, whose onResume refreshes the status line.
        finish()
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

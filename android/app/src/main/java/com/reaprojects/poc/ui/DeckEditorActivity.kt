package com.reaprojects.poc.ui

import com.reaprojects.poc.data.PortSettings
import com.reaprojects.poc.data.GameText.tr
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
 * (`kabegami/f_*_1.bmp` icons + per-type counts, total below → tapping a
 * row filters the grid); the swap toggle sits top-right (side-deck
 * editing); GUARDAR stacks above Atrás on the left panel (the original
 * has no bottom Filtrar/GUARDAR/CANCELAR row → Atrás IS the cancel);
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
class DeckEditorActivity : PortActivity() {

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
    /** L165: spell/trap subtype (`Equip`, `Field`...) for the expanded rows' icon. */
    private var spellTrapById: Map<Int, String> = emptyMap()
    private var attrById: Map<Int, String> = emptyMap()
    private var descById: Map<Int, String> = emptyMap()
    private var owned: Map<Int, Int> = emptyMap()

    /** S19.15 left-panel detail: non-null = show that card's detail instead of the list. */
    private var detailCardId: Int? = null

    /** S19.37: the card currently selected in the trunk (right panel). A plain
     *  tap selects it; only the add gesture (double tap, the Android
     *  equivalent of the original's Ctrl+click) moves it into the deck pile.
     */
    private var selectedCardId: Int? = null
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
    /**
     * L165 trunk mode: false = collapsed (mini + ATK/DEF, the original's
     * default), true = expanded by the swap arrows (column 100px left, name,
     * stats and icons per row, plus the card-kind filter and sort button).
     */
    private var trunkExpanded = false
    private var page = 0
    /** L165 the expanded trunk's card-kind filter (`filter_mini.bmp`). */
    private var kindFilter = DeckCategory.TODAS
    /** L167 the trunk's sort mode (`icon_sort.bmp`); NAME by default: the original's trunk opens alphabetical. */
    private var trunkSort = TrunkSort.NAME
    private lateinit var filterMiniView: ImageView
    private val filterHitViews = mutableListOf<View>()
    private lateinit var sortIconView: ImageView

    // ------------------------------------------------------------- frame views
    private lateinit var frameContainer: FrameLayout
    private lateinit var wallpaper: ImageView
    private lateinit var kabanArt: ImageView
    /** S19.17 blue `right.bmp` strip at the far right edge. */
    private lateinit var rightScrollbarView: ImageView
    private lateinit var headerTitle: TextView
    private lateinit var deckListScroll: ScrollView
    private lateinit var deckListContent: LinearLayout
    private lateinit var browserHost: SwipeHost
    /** S19.29 pink swap double-arrows (`kaban.bmp` top-left crop). */
    private lateinit var swapArrowView: ImageView
    private var swapArrowBm: Bitmap? = null
    private lateinit var pageLabel: TextView
    private lateinit var pagePrev: TextView
    private lateinit var pageNext: TextView
    private lateinit var exportBtn: TextView
    private lateinit var importBtn: TextView
    private lateinit var backBtn: TextView

    /** S19.11 left counter strip: one row per category + total (tap = filter). */
    private val counterHosts = mutableListOf<FrameLayout>()
    private val counterCounts = mutableListOf<TextView>()
    private lateinit var counterTotalHost: FrameLayout
    private lateinit var counterTotalView: TextView
    private lateinit var lateralBtn: TextView
    private lateinit var sideCountView: TextView
    private lateinit var fusionCountView: TextView
    private lateinit var fusionMiniView: ImageView

    /** S19.15 left-panel selected-card detail (replaces the list while open). */
    private lateinit var detailPanel: LinearLayout
    /** Close button floating on the card art's top-right corner (window X). */
    private var detailCloseView: TextView? = null
    private lateinit var detailNameView: TextView
    private lateinit var detailArtView: ImageView
    private lateinit var detailTypeView: TextView
    private lateinit var detailDescScroll: ScrollView
    private lateinit var detailDescView: TextView
    /** S19.35: thumb of the original's brown-panel mini-scrollbar. */
    private lateinit var descThumbView: View
    /** S19.35: the whole mini-scrollbar strip; hidden when the text fits. */
    private var descStripView: FrameLayout? = null
    private lateinit var detailStatsView: TextView
    /** The card the left panel shows (or is flipping to); null = card back. */
    private var shownDetailId: Int? = null
    /** L173: the magnifier on the detail art (same lens as the card list). */
    private var detailMagnifier: ImageView? = null
    /** L170: the card image that follows the finger during a drag. */
    private var dragGhost: ImageView? = null
    /** The left panel's flip/typewriter animation (shared with the card list). */
    private var cardFlip: CardFlip? = null
    /** The card back (vortex) the first flip starts from. */
    private var cardBackBm: Bitmap? = null

    /** S19.12 right detail stat column: scrollable deck rows + bar scrollbar. */
    private lateinit var detailScroll: ScrollView
    private lateinit var detailContent: LinearLayout
    private lateinit var detailTrackView: ImageView
    private lateinit var detailThumbView: ImageView
    private lateinit var detailScrollUpBtn: TextView
    private lateinit var detailScrollDownBtn: TextView

    /**
     * Txx: the original's right column = kaban.bmp blitted 1:1 fixed at
     * (680,0), plus the top zone (the row above the viewport: the item at
     * first-1 with its ATK/DEF digits, or the face-down placeholder at first=0).
     */
    private lateinit var kabanColumnView: ImageView
    private lateinit var kabanKageView: ImageView
    private lateinit var detailTopZone: FrameLayout
    private var kabanColumnBm: Bitmap? = null
    /** The current trunk ids (filtered/sorted) for the top-zone peek. */
    private var detailIds: List<Int> = emptyList()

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

    /** L165 expanded-row icon strips (race, spell/trap subtype, level star) and sort modes. */
    private var syuzokuStrip: Bitmap? = null
    private var mahouwanaStrip: Bitmap? = null
    private var starBm: Bitmap? = null
    private var sortStrip: Bitmap? = null
    private val stripIconCache = HashMap<Pair<Bitmap, Int>, Bitmap>()

    /** A keyed 16px icon at [x] of [strip], cached. */
    private fun stripIcon(strip: Bitmap?, x: Int): Bitmap? {
        if (strip == null || x < 0 || x + 16 > strip.width || strip.height < 16) return null
        return stripIconCache.getOrPut(strip to x) {
            ChromeArt.chromaGreen(Bitmap.createBitmap(strip, x, 0, 16, 16))
        }
    }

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
        // deck_editor.gd: kaban / m_kaban music; card_move on an edit, decide/unable on save.
        useScreenAudio(game, if (game == "yugi") "kaban" else "m_kaban")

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
                .setTitle(tr("Content pack faltante"))
                .setMessage(e.message)
                .setPositiveButton(tr("Salir")) { _, _ -> finish() }
                .setCancelable(false)
                .showThemed(this, game)
            return
        }

        deckStore = DeckStore.forApp(filesDir)
        cardArt = CardArt(listOf(repo.packDir(game)))
        // ChromeArt wants the PACK dir's chrome/<y|k|j> tree (L30 lesson).
        chromeArt = ChromeArt(listOf(repo.packDir(game)), Games.chromeDir(game))
        maskById = PackRepository.poolsMasks(pack.poolsBin)
        poolIds = maskById.keys.toList()
        names = pack.catalog.associate { it.id to (it.nameEs.ifBlank { it.name }) }
        typeById = pack.catalog.associate { it.id to it.typeCode }
        subTypeById = pack.catalog.associate { it.id to it.subType }
        atkById = pack.catalog.associate { it.id to it.atk }
        defById = pack.catalog.associate { it.id to it.def }
        levelById = pack.catalog.associate { it.id to it.level }
        spellTrapById = pack.catalog.associate { it.id to it.spellTrapType }
        attrById = pack.catalog.associate { it.id to it.attribute }
        descById = pack.catalog.associate { it.id to it.description }
        owned = collection.copiesById()
        loadWorkingDeck()
        topUpCollectionWithStarter()

        renderAll()
        maybeShowCrossGameDialog()

        // Original chrome bitmaps decoded off the UI thread, posted back.
        executor.execute { loadChromeArt() }
    }

    override fun onDestroy() {
        super.onDestroy()
        cardFlip?.stop()
        executor.shutdownNow()
        if (::collection.isInitialized) collection.close()
    }

    // ---------------------------------------------------------------- data

    /**
     * Loads the saved deck, or seeds the game's own starter when nothing is
     * saved (S19.3).
     *
     * The starter is the pack's `player.ydc` → byte-identical to the
     * installed `Deck.ydc` → so it carries both blocks: 40 main ids and the
     * game's own Fusion Deck. Without this seeding a fresh install opened
     * the editor on an empty deck while the launcher said "Sin mazo".
     */
    private fun loadWorkingDeck() {
        val result = deckStore.load(game)
        if (result is LoadResult.Loaded) {
            loadedDeck = result.deck
            // Grouped by id (the duel shuffles decks → order is cosmetic).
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
    }

    /**
     * S19.3/L170: the player always owns this game's STARTER deck, like the
     * original's trunk on a new game. Tops the shared collection up to the
     * pack starter's copy counts on every open, whether or not a deck was
     * saved (the old version only ran on a fresh install and topped up the
     * WORKING deck, so a reset collection stayed empty and any deck edit
     * could grant cards). Strictly additive: existing copies are never
     * removed or reduced, and a second run writes nothing.
     */
    private fun topUpCollectionWithStarter() {
        val starter = pack.playerDeck?.let { DeckBytes.decode(NativeEngine, it) } ?: return
        val wanted = LinkedHashMap<Int, Int>()
        starter.first.toList().groupingBy { it }.eachCount().forEach { (id, count) -> wanted[id] = count }
        starter.second.toList().groupingBy { it }.eachCount().forEach { (id, count) ->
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
            append(tr("Este mazo está guardado para %s.", Games.label(deck.game)))
            if (validation.ok && sideValidation.ok) {
                append(tr("\n\nTodas sus cartas son legales en %s, así que se cargó tal cual.", Games.label(game)))
            } else {
                append(tr("\n\nEs ilegal en %s:", Games.label(game)))
                if (!validation.ok) append("\n\n${validation.message}")
                if (!sideValidation.ok) append("\n\n${sideValidation.message}")
            }
        }
        AlertDialog.Builder(this)
            .setTitle(tr("Mazo de otro juego"))
            .setMessage(message)
            .setPositiveButton(tr("Usar mazo"), null)
            .setNegativeButton(tr("Descartar mazo")) { _, _ ->
                deckCounts = emptyMap()
                fusionCounts = emptyMap()
                sideCounts = emptyMap()
                loadedDeck = null
                renderAll()
            }
            .setCancelable(false)
            .showThemed(this, game)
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
        // S19.30: the gold scrollbar with its up/down triangles is already
        // painted in `kabegami_l_?.bmp`; the old `kaban_bar_long` tile
        // (multicolour gems) was the kaban-list strip and does not go here.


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
        // S19.15/S19.33 left-panel selected-card detail (replaces the list
        // while open). S19.33: matches the original's always-on panel →
        // BIG card (full art, panel width, no letterbox bars) on top and a
        // brown info panel below: yellow name (title case), green Spanish
        // type, white description, yellow ATK/DEF pinned at the bottom.
        // No "Detalle" title (the original has none); the ✕ only closes.
        detailPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(0, 0, 0, 0)
            // Transparent: the existing panel art (vortex + brown panel)
            // shows through, like the original's kaban detail overlay.
            setBackgroundColor(0x00000000)
        }
        // S19.33: below the card sits the brown info panel → yellow name
        // (title case), green Spanish type, white description, yellow
        // ATK/DEF at the bottom (the card art already carries name/level).
        detailArtView = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            // Full card image stretched to fill the vortex area width.
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, DETAIL_ART_H,
            )
        }
        detailPanel.addView(detailArtView)
        // The close button sits next to the card name (not in a separate
        // header row) so it does not push the art/info down.
        val detailNameRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        detailPanel.addView(detailNameRow)
        detailNameView = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_PX, 13f)
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
            setTextColor(0xFFFFD24A.toInt())
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            setLetterSpacing(-0.02f)
            gravity = Gravity.LEFT or Gravity.CENTER_VERTICAL
            setPadding(10, 2, 10, 2)
            layoutParams = LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
            )
        }
        detailNameRow.addView(detailNameView)
        detailTypeView = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_PX, 12f)
            typeface = Typeface.create(Typeface.SERIF, Typeface.NORMAL)
            setTextColor(0xFF33D933.toInt())
            setPadding(10, 0, 10, 2)
        }
        detailPanel.addView(detailTypeView)
        detailDescScroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            // The text box spans the whole brown box.
            isFillViewport = true
        }
        detailDescView = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_PX, 12f)
            typeface = Typeface.create(Typeface.SERIF, Typeface.NORMAL)
            setTextColor(0xFFFFFFFF.toInt())
            setPadding(8, 4, 4, 4)
            // Measured on the original: small white text from the top-left
            // corner, lines 19px apart, wrapping across the whole box.
            if (android.os.Build.VERSION.SDK_INT >= 28) lineHeight = 19 else setLineSpacing(5f, 1f)
            gravity = Gravity.TOP or Gravity.START
        }
        detailDescScroll.addView(detailDescView)
        // S19.35: the original's brown panel shows its own mini-scrollbar
        // (gold arrows + track + thumb) for long descriptions: a 16px
        // strip on the right of the description text.
        val descStrip = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(16, LinearLayout.LayoutParams.MATCH_PARENT)
        }
        descStripView = descStrip
        fun descArrow(text: String, atBottom: Boolean, delta: Int) = TextView(this).apply {
            this.text = text
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_PX, 10f)
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
            setTextColor(0xFFFFD24A.toInt())
            setOnClickListener { detailDescScroll.scrollBy(0, delta) }
            contentDescription = if (delta < 0) tr("Subir descripción") else tr("Bajar descripción")
            layoutParams = FrameLayout.LayoutParams(16, 14).apply {
                gravity = if (atBottom) Gravity.BOTTOM else Gravity.TOP
            }
        }
        descStrip.addView(descArrow("▲", false, -20))
        descStrip.addView(
            View(this).apply {
                setBackgroundColor(0x59000000)
                layoutParams = FrameLayout.LayoutParams(16, FrameLayout.LayoutParams.MATCH_PARENT).apply {
                    topMargin = 14
                    bottomMargin = 14
                }
            },
        )
        descThumbView = View(this).apply {
            background = GradientDrawable().apply {
                setColor(0xFFC8A040.toInt())
                cornerRadius = 4f
            }
            layoutParams = FrameLayout.LayoutParams(13, 15).apply {
                leftMargin = 1
                topMargin = 14
            }
        }
        descStrip.addView(descThumbView)
        descStrip.addView(descArrow("▼", true, 20))
        detailDescScroll.setOnScrollChangeListener { _, _, scrollY, _, _ ->
            updateDescThumb(scrollY)
        }
        val descRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        descRow.addView(
            detailDescScroll,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f),
        )
        descRow.addView(descStrip)
        detailPanel.addView(
            descRow,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f),
        )
        detailDescView.post { updateDescThumb() }
        detailStatsView = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_PX, 15f)
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
            setTextColor(0xFFFFD24A.toInt())
        }
        detailPanel.addView(detailStatsView)
        clip.addView(detailPanel, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        // Close button floating on the card art's top-right corner (window X),
        // visible only while the detail panel is shown.
        detailCloseView = TextView(this).apply {
            text = "X"
            visibility = View.GONE
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_PX, 20f)
            setTextColor(0xFFFFD24A.toInt())
            setPadding(2, 0, 2, 0)
            setShadowLayer(2f, 1f, 1f, 0xFF000000.toInt())
            setOnClickListener {
                detailCardId = null
                selectedCardId = null
                renderAll()
            }
            contentDescription = tr("Cerrar detalle")
        }
        clip.addView(
            detailCloseView,
            frameLayoutParams(DeckEditorFrame.listContent.width - 30f, 2f, 28f, 26f),
        )
        // L173: the same magnifier as the card list, on the art's bottom-right
        // corner: the shown card in a large view with its full text.
        detailMagnifier = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            setImageBitmap(CardMagnifier.icon())
            visibility = View.GONE
            isClickable = true
            contentDescription = tr("Ver la carta en grande")
            setOnClickListener { showBigCard() }
        }
        clip.addView(
            detailMagnifier,
            frameLayoutParams(DeckEditorFrame.listContent.width - 30f, DETAIL_ART_H - 30f, 26f, 26f),
        )
        detailMagnifier?.let { lockAspect(it) }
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
            text = tr("Construcción de Deck")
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
        exportBtn = navButton(tr("Exportar"), 95, 28) { launchExport() }
        frameContainer.addView(
            exportBtn,
            frameLayoutParams(btns.exportX.toFloat(), btns.exportY.toFloat(), 95f, 28f),
        )
        importBtn = navButton(tr("Importar"), 95, 28) { launchImport() }
        frameContainer.addView(
            importBtn,
            frameLayoutParams(btns.importX.toFloat(), btns.importY.toFloat(), 95f, 28f),
        )
        backBtn = navButton(tr("Atrás"), 95, 39) { finishSaving() }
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
        lateralBtn = styledButton(tr("Lateral"), DeckEditorFrame.lateralToggle) {
            trunkExpanded = !trunkExpanded
            applyTrunkMode()
        }

        // L165: the trunk's card-kind filter belongs to the expanded trunk
        // column → see the detail column below (S11Frame.filterMini).

        // Pager on the right edge (vertical, like the original scrollbar)
        // plus GUARDAR stacked above Atrás on the left panel, and the
        // side/fusion counts over the wallpaper's painted labels.
        pagePrev = pagerButton("▲") { changePage(-1) }
        frameContainer.addView(pagePrev, frameLayoutParams(DeckEditorFrame.pagePrev))
        lockAspect(pagePrev)
        pageLabel = TextView(this).apply {
            gravity = Gravity.CENTER
            setTextColor(0xFF3A1004.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_PX, 10f)
            typeface = Typeface.DEFAULT_BOLD
            background = buttonDrawable()
        }
        frameContainer.addView(pageLabel, frameLayoutParams(DeckEditorFrame.pageLabel))
        lockAspect(pageLabel)
        pageNext = pagerButton("▼") { changePage(1) }
        frameContainer.addView(pageNext, frameLayoutParams(DeckEditorFrame.pageNext))
        lockAspect(pageNext)

        // S19.28: no GUARDAR button (the original's brown panel is
        // empty) - Atrás persists the deck like the original return.

        sideCountView = TextView(this).apply {
            gravity = Gravity.CENTER
            setTextColor(0xFFFFFFFF.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_PX, 14f)
            typeface = Typeface.DEFAULT_BOLD
            setShadowLayer(2f, 1f, 1f, 0xFF000000.toInt())
            setOnClickListener {
                if (!sideMode) {
                    sideMode = true
                    page = 0
                    renderAll()
                }
            }
            contentDescription = tr("Editar mazo lateral")
        }
        frameContainer.addView(sideCountView, frameLayoutParams(DeckEditorFrame.sideCount))
        lockAspect(sideCountView)
        fusionCountView = TextView(this).apply {
            gravity = Gravity.CENTER
            setTextColor(0xFFFFFFFF.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_PX, 14f)
            typeface = Typeface.DEFAULT_BOLD
            setShadowLayer(2f, 1f, 1f, 0xFF000000.toInt())
        }
        frameContainer.addView(fusionCountView, frameLayoutParams(DeckEditorFrame.fusionCount))
        lockAspect(fusionCountView)
        fusionMiniView = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            visibility = View.GONE
        }
        frameContainer.addView(fusionMiniView, frameLayoutParams(DeckEditorFrame.fusionMini))

        // Txx: the original's right column = kaban.bmp blitted 1:1 FIXED at
        // (680,0) (measured: byte-identical to the kaban sheet in every scroll
        // state). The rows scroll OVER it; no per-row slot backgrounds.
        kabanColumnView = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_XY
        }
        frameContainer.addView(kabanColumnView, frameLayoutParams(DeckEditorFrame.kabanColumn))
        kabanKageView = ImageView(this).apply { scaleType = ImageView.ScaleType.FIT_XY }
        frameContainer.addView(kabanKageView, frameLayoutParams(766f, 0f, 4f, 600f))
        // Txx: the top zone above the rows' viewport (fy 32..88): the row above
        // the viewport (item first-1) with its ATK/DEF digits, or the face-down
        // placeholder card at first=0.
        detailTopZone = FrameLayout(this).apply {
            clipChildren = false
        }
        frameContainer.addView(detailTopZone, frameLayoutParams(DeckEditorFrame.detailTopZone))
        // L171: the trunk moves in whole rows (no free scroll, no fling).
        detailScroll = RowSnapScrollView(this, DeckEditorFrame.DETAIL_ROW_PITCH.toInt()).apply {
            isVerticalScrollBarEnabled = false
            background = null
        }
        detailContent = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = null
            clipChildren = false
        }
        detailScroll.addView(
            detailContent,
            FrameLayout.LayoutParams(
                DeckEditorFrame.detailScrollBox.width.toInt(),
                FrameLayout.LayoutParams.WRAP_CONTENT,
            ),
        )
        frameContainer.addView(detailScroll, frameLayoutParams(DeckEditorFrame.detailScrollBox))
        // L165: the expanded trunk's filter (`filter_mini.bmp`, card kinds)
        // and its sort button. Both exist only while the trunk is expanded,
        // like the original; the collapsed column has neither.
        filterMiniView = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            visibility = View.GONE
        }
        frameContainer.addView(filterMiniView, frameLayoutParams(DeckEditorFrame.filterMini))
        filterHitViews.clear()
        for ((kind, rect) in DeckEditorFrame.filterMiniHits) {
            val hit = View(this).apply {
                isClickable = true
                visibility = View.GONE
                contentDescription = "Filtrar: ${kind.label}"
                setOnClickListener {
                    kindFilter = kind
                    renderDetails()
                    detailScroll.scrollTo(0, 0)
                }
            }
            filterHitViews += hit
            frameContainer.addView(hit, frameLayoutParams(rect))
        }
        sortIconView = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            visibility = View.GONE
            isClickable = true
            contentDescription = tr("Cambiar el orden")
            setOnClickListener {
                trunkSort = trunkSort.next()
                renderDetails()
                detailScroll.scrollTo(0, 0)
            }
        }
        frameContainer.addView(sortIconView, frameLayoutParams(DeckEditorFrame.sortIcon))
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
            frameLayoutParams(DeckEditorFrame.detailThumbRect.left, DeckEditorFrame.detailThumbRect.top,
                DeckEditorFrame.detailThumbRect.width, 68f),
        )
        detailScroll.setOnScrollChangeListener { _, _, scrollY, _, _ -> updateDetailThumb(scrollY) }
        // Txx: the original's arrow buttons step 15 items (measured: the thumb
        // advances ~99px per click == 15 rows of 6.6px); a wheel notch steps
        // one page (9 items). The down arrow dims at the list end (first=45).
        detailScrollUpBtn = styledButton("▲", DeckEditorFrame.detailScrollUp) {
            detailScroll.scrollBy(0, -(15 * DeckEditorFrame.DETAIL_ROW_PITCH.toInt()))
        }
        detailScrollDownBtn = styledButton("▼", DeckEditorFrame.detailScrollDown) {
            detailScroll.scrollBy(0, 15 * DeckEditorFrame.DETAIL_ROW_PITCH.toInt())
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
        lastTrunkTap = 0
        renderDeckList()
        renderBrowser()
        renderCounters()
        renderDetails()
    }

    private fun renderDeckList() {
        pruneLocks(deckListContent)
        // S19.15: while a card detail is open, the list hides (the detail
        // panel sits in the same clip, like the original's kaban detail).
        // S19.37: selecting a trunk row (selectedCardId) shows the same
        // detail, like the original's click-to-inspect.
        val showDetail = detailCardId ?: selectedCardId
        if (showDetail != null) {
            deckListScroll.visibility = View.GONE
            // The flip shows the panel art behind the card, not the vortex.
            vortexView.visibility = View.INVISIBLE
            detailPanel.visibility = View.VISIBLE
            detailCloseView?.visibility = View.VISIBLE
            detailMagnifier?.visibility = View.VISIBLE
            renderCardDetail(showDetail)
            return
        }
        // S19.17 idle parity: the original shows the vortex card back +
        // empty brown panel, not a text list over the vortex. The deck
        // list remains available in the right detail column (tap removes).
        deckListScroll.visibility = View.GONE
        detailPanel.visibility = View.GONE
        detailCloseView?.visibility = View.GONE
        detailMagnifier?.visibility = View.GONE
        vortexView.visibility = View.VISIBLE
        if (shownDetailId != null) {
            stopCardFlip()
            shownDetailId = null
        }
        deckListContent.removeAllViews()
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
        counterCounts.clear()
        val cats = listOf(
            DeckCategory.NORMAL, DeckCategory.EFECTO, DeckCategory.MAGIA,
            DeckCategory.TRAMPA, DeckCategory.RITUAL,
        )
        cats.forEachIndexed { i, cat ->
            val host = FrameLayout(this)
            val count = TextView(this).apply {
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_PX, 16f)
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(0xFFFFFFFF.toInt())
                setShadowLayer(2f, 1f, 1f, 0xFF000000.toInt())
            }
            // S19.31: the capsule (gem + number plate) is PAINTED in
            // `kabegami_c`; the port only writes the count on its plate
            // (art y 75 + 47i), never a second gem on top.
            val plate = DeckEditorFrame.counterPlate(i)
            host.addView(
                count,
                frameLayoutParams(
                    0f,
                    plate.top - DeckEditorFrame.counterRow(i).top,
                    DeckEditorFrame.COUNTER_X1 - DeckEditorFrame.COUNTER_X0,
                    DeckEditorFrame.COUNTER_PLATE_H,
                ),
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
            // S19.30: the capsule is art + chip; locking the host shrank the
            // 34px capsule to 20px and left gaps. Only the numeral locks.
            lockAspect(count)
            counterHosts += host
            counterCounts += count
        }
        counterTotalHost = FrameLayout(this)
        counterTotalView = TextView(this).apply {
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_PX, 18f)
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(0xFFFFFFFF.toInt())
            setShadowLayer(2f, 1f, 1f, 0xFF000000.toInt())
        }
        counterTotalHost.addView(
            counterTotalView,
            frameLayoutParams(
                0f,
                DeckEditorFrame.counterTotalPlate.top - DeckEditorFrame.counterTotal.top,
                DeckEditorFrame.COUNTER_X1 - DeckEditorFrame.COUNTER_X0,
                DeckEditorFrame.COUNTER_PLATE_H,
            ),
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
        lockAspect(counterTotalView)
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
     * S19.37: the original's right-side list IS the trunk (owned cards
     * from `\system.dat`, counts up to x7 in the video - impossible in a
     * 40-card deck). The gems (TODOS + 6 attributes) filter it instantly
     * by attribute and ABC sorts it by (Spanish) name; the default
     * order is ATK descending (video: 2500/1200 before 2500/2100, then
     * 1850, 1700, ...). Tapping a row adds one copy to the deck pile
     * (with the 3-copy cap and owned-count rules); long-press shows the
     * card's left-panel detail.
     */
    /**
     * L165: switches the trunk between collapsed and expanded like the
     * original's swap arrows. The kaban column, its top zone, the arrows and
     * the rows slide [DeckEditorFrame.TRUNK_EXPAND_DX] px; the rows' viewport
     * widens by the same amount (the scrollbar strip stays put and is drawn
     * on top); the filter and sort button appear only while expanded.
     */
    private fun applyTrunkMode() {
        val dx = if (trunkExpanded) DeckEditorFrame.TRUNK_EXPAND_DX else 0f
        listOf(kabanColumnView, swapArrowView, lateralBtn).forEach { it.translationX = dx }
        val zone = DeckEditorFrame.detailTopZone
        detailTopZone.layoutParams = frameLayoutParams(zone.left + dx, zone.top, zone.width - dx, zone.height)
        val box = DeckEditorFrame.detailScrollBox
        val width = (box.width - dx).toInt()
        detailScroll.layoutParams = frameLayoutParams(box.left + dx, box.top, box.width - dx, box.height)
        detailContent.layoutParams = FrameLayout.LayoutParams(width, FrameLayout.LayoutParams.WRAP_CONTENT)
        val filterVisibility = if (trunkExpanded) View.VISIBLE else View.GONE
        filterMiniView.visibility = filterVisibility
        sortIconView.visibility = filterVisibility
        filterHitViews.forEach { it.visibility = filterVisibility }
        renderDetails()
    }

    private fun renderDetails() {
        pruneLocks(detailContent)
        detailContent.removeAllViews()
        val trunkIds = DeckEditorPresenter.trunkIds(poolIds, owned, maskById, gameBit)
        var ids = trunkIds.filter {
            DeckEditorPresenter.matchesKind(kindFilter, typeById[it], subTypeById[it])
        }
        ids = DeckEditorPresenter.sortTrunk(ids, trunkSort, names, atkById, defById, levelById, attrById, typeById)
        detailIds = ids
        sortStrip?.let { strip ->
            // icon_sort.bmp: one 30x31 idle icon per mode, in TrunkSort order.
            val mode = trunkSort.iconIndex
            if (strip.width >= (mode + 1) * 30 && strip.height >= 31) {
                sortIconView.setImageBitmap(Bitmap.createBitmap(strip, mode * 30, 0, 30, 31))
            }
            sortIconView.contentDescription = "Orden: ${trunkSort.label}"
        }
        if (ids.isEmpty()) {
            detailContent.addView(
                rowText(tr("Sin cartas"), bold = false, 9f).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, DeckEditorFrame.DETAIL_ROW_H.toInt(),
                    )
                },
            )
            updateDetailThumb()
            return
        }
        // L165: the first item lives in the top row slot (updateTopZone).
        for (id in ids.drop(1)) {
            detailContent.addView(detailRowView(trunkRow(id), id == selectedCardId))
        }
        updateDetailThumb()
    }

    private fun trunkRow(id: Int) = DeckEditorPresenter.DetailRow(
        id = id,
        name = names[id] ?: tr("Carta #%s", id),
        atk = atkById[id] ?: 0,
        def = defById[id] ?: 0,
        count = owned[id] ?: 0,
        iconX = DeckEditorPresenter.detailIconX(attrById[id] ?: "", typeById[id] ?: ""),
    )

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

    /** Timestamp of the last trunk-row tap, used to detect double-tap (the
     *  Android equivalent of the original's Ctrl+click = add). */
    private var lastTrunkTap = 0L

    private fun detailRowView(row: DeckEditorPresenter.DetailRow, isSelected: Boolean): View {
        val host = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, DeckEditorFrame.DETAIL_ROW_H.toInt(),
            )
            clipChildren = false
            // Txx: transparent so the fixed kaban.bmp shows through (the original
            // rows carry no slot backgrounds and no parchment fill).
            setBackgroundColor(0x00000000)
            // Visual selection: the selected trunk row gets a gold outline
            // (like the original's highlight), unselected rows stay plain.
            if (isSelected) {
                setBackgroundResource(0)
                val sel = android.graphics.drawable.GradientDrawable().apply {
                    setColor(0x30FFD24A.toInt())
                    setStroke(2, 0xFFFFD24A.toInt())
                    cornerRadius = 4f
                }
                background = sel
            }
            isClickable = true
            // Plain tap = select the row in the trunk (like the original's
            // plain click, which only stores the selection index). Double
            // tap = add one copy to the deck pile (the original's Ctrl+click).
            setOnClickListener {
                val now = System.currentTimeMillis()
                if (now - lastTrunkTap < 300) {
                    lastTrunkTap = 0
                    onCardTapped(row.id)
                } else {
                    lastTrunkTap = now
                    selectedCardId = row.id
                    // Show the card detail in the left panel (like the
                    // original's click-to-inspect) and re-render the trunk
                    // so the selection highlight updates.
                    renderAll()
                }
            }
            // Long-press opens the card detail in the left panel.
            setOnLongClickListener {
                detailCardId = row.id
                selectedCardId = null
                renderAll()
                true
            }
            contentDescription = if (isSelected) "Seleccionada: ${row.name}" else tr("Tocar para seleccionar %s", row.name)
        }
        // L170: drag the row onto the deck to put a copy in (vertical moves still scroll).
        attachCardDrag(host, row.id, DropZone.TRUNK, horizontalOnly = true)
        // The original's trunk rows carry the card mini plus dark-red ATK/DEF
        // digits for monsters (no slot backgrounds, no separators - the fixed
        // kaban.bmp column shows through). The mini sits at fx 687..721,
        // row+7..+57 (35x50); faded while the deck uses the card (L168).
        host.addView(
            ImageView(this).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                layoutParams = frameLayoutParams(
                    DeckEditorFrame.rowMini.left, DeckEditorFrame.rowMini.top,
                    DeckEditorFrame.rowMini.width, DeckEditorFrame.rowMini.height,
                )
                setImageBitmap(cardArt.mini(row.id))
                val inDeck = (deckCounts[row.id] ?: 0) + (fusionCounts[row.id] ?: 0) + (sideCounts[row.id] ?: 0)
                alpha = DeckEditorPresenter.trunkMiniAlpha(owned[row.id] ?: 0, inDeck)
            },
        )
        if (trunkExpanded) {
            addExpandedRowPieces(host, row)
        } else {
            DeckEditorPresenter.rowStats(row)?.let { (atk, def) ->
                host.addView(statDigits(atk, DeckEditorFrame.rowAtk))
                host.addView(statDigits(def, DeckEditorFrame.rowDef))
            }
        }
        return host
    }

    /**
     * L165: the expanded row (measured on the original): Spanish name in
     * dark purple, then ATK / DEF in dark red, the attribute icon, the race
     * icon and the level star with its number; spells and traps show their
     * attribute icon plus the subtype icon (none for normal ones).
     */
    private fun addExpandedRowPieces(host: FrameLayout, row: DeckEditorPresenter.DetailRow) {
        host.addView(
            TextView(this).apply {
                text = row.name
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                includeFontPadding = false
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                setTextSize(TypedValue.COMPLEX_UNIT_PX, 15f)
                typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
                setTextColor(0xFF2A0035.toInt())
                textScaleX = aspectCounter
                layoutParams = frameLayoutParams(DeckEditorFrame.rowNameWide)
            },
        )
        fun icon(bm: Bitmap?, rect: FrameRect) {
            if (bm == null) return
            host.addView(
                ImageView(this).apply {
                    scaleType = ImageView.ScaleType.FIT_XY
                    setImageBitmap(bm)
                    layoutParams = frameLayoutParams(rect)
                },
            )
        }
        icon(zokuseiIcon(row.iconX), DeckEditorFrame.rowAttrIcon)
        val type = typeById[row.id] ?: ""
        val stats = DeckEditorPresenter.rowStats(row)
        if (type == "Spell" || type == "Trap") {
            icon(stripIcon(mahouwanaStrip, DeckEditorPresenter.mahouwanaIconX(spellTrapById[row.id] ?: "")), DeckEditorFrame.rowRaceIcon)
            return
        }
        if (stats != null) {
            host.addView(statDigits(stats.first, DeckEditorFrame.rowAtkWide))
            host.addView(statDigits("/", DeckEditorFrame.rowSlashWide))
            host.addView(statDigits(stats.second, DeckEditorFrame.rowDefWide))
        }
        icon(stripIcon(syuzokuStrip, DeckEditorPresenter.syuzokuIconX(type)), DeckEditorFrame.rowRaceIcon)
        val level = levelById[row.id] ?: 0
        if (level > 0) {
            icon(starBm, DeckEditorFrame.rowStar)
            host.addView(
                TextView(this).apply {
                    text = level.toString()
                    includeFontPadding = false
                    gravity = Gravity.START or Gravity.CENTER_VERTICAL
                    setTextSize(TypedValue.COMPLEX_UNIT_PX, 16f)
                    typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD_ITALIC)
                    setTextColor(0xFF6B3A1A.toInt())
                    textScaleX = aspectCounter
                    layoutParams = frameLayoutParams(DeckEditorFrame.rowLevel)
                },
            )
        }
    }

    /**
     * Txx: position the thumb by the scroll offset. The original's thumb top
     * is LINEAR in the first visible item: top = 63 + 6.6 * first (measured:
     * S0=63, S1=122, S2=182, S5=261, S6=360 for first=0,9,18,30,45), with a
     * fixed 68px height. The down arrow dims at the list end (first = N-10:
     * the top slot plus the 9 viewport rows show the last 10 items).
     */
    private fun updateDetailThumb(scrollY: Int = detailScroll.scrollY) {
        if (!::detailThumbView.isInitialized) return
        val track = DeckEditorFrame.detailTrack
        val pitch = DeckEditorFrame.DETAIL_ROW_PITCH
        val maxFirst = (detailIds.size - 10).coerceAtLeast(0)
        val first = (scrollY.toFloat() / pitch).coerceIn(0f, maxFirst.toFloat())
        // fixed gold-oval thumb (kaban_bar native 18x68).
        val thumbH = 68f
        val y = track.top + 6.6f * first
        detailThumbView.layoutParams = frameLayoutParams(
            DeckEditorFrame.detailThumbRect.left, y,
            DeckEditorFrame.detailThumbRect.width, thumbH)
        detailScrollDownBtn.alpha = if (first >= maxFirst) 0.45f else 1f
        updateTopZone(first.toInt())
    }

    /**
     * L165: the top row slot (fy 32..88) shows the item at [first] as an
     * ordinary row; the viewport below starts at first+1. (An earlier
     * reading took this slot for a face-down placeholder: it was the first
     * card's own faded mini.)
     */
    private fun updateTopZone(first: Int) {
        if (!::detailTopZone.isInitialized) return
        pruneLocks(detailTopZone)
        detailTopZone.removeAllViews()
        val id = detailIds.getOrNull(first) ?: return
        detailTopZone.addView(
            detailRowView(trunkRow(id), id == selectedCardId),
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, DeckEditorFrame.DETAIL_ROW_H.toInt()),
        )
    }

    /**
     * Dark-red right-aligned ATK or DEF digits of a trunk row. [rect] is the
     * measured glyph box (13px tall digits, right edge fixed); the view is
     * padded around it so four digits never clip, and the narrow bold serif
     * matches the original's condensed numerals.
     */
    private fun statDigits(value: String, rect: FrameRect): TextView = TextView(this).apply {
        text = value
        gravity = Gravity.END or Gravity.CENTER_VERTICAL
        includeFontPadding = false
        maxLines = 1
        setTextSize(TypedValue.COMPLEX_UNIT_PX, 17f)
        textScaleX = 0.78f
        typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        setTextColor(0xFF6B0F0F.toInt())
        layoutParams = frameLayoutParams(rect.left - 12f, rect.top - 3f, rect.width + 12f, rect.height + 6f)
        // Aspect lock compresses around the right edge, where the digits align.
        addOnLayoutChangeListener { v, l, _, r, _, _, _, _, _ -> v.pivotX = (r - l).toFloat() }
        lockAspect(this)
    }

    /**
     * S19.35: position the description mini-thumb by scroll ratio, like
     * the original's brown-panel scrollbar (visible arrows + groove; the
     * thumb only appears when the text overflows the row).
     */
    private fun updateDescThumb(scrollY: Int = detailDescScroll.scrollY) {
        if (!::descThumbView.isInitialized) return
        val contentH = detailDescView.height
        val viewportH = detailDescScroll.height
        val maxScroll = (contentH - viewportH).coerceAtLeast(1)
        if (viewportH <= 0 || contentH <= viewportH) {
            descThumbView.visibility = View.GONE
            // INVISIBLE, not GONE: the text must never run under the panel's
            // painted scrollbar column.
            descStripView?.visibility = View.INVISIBLE
            return
        }
        descStripView?.visibility = View.VISIBLE
        descThumbView.visibility = View.VISIBLE
        val trackH = (viewportH - 28).coerceAtLeast(10)
        val ratio = (scrollY.toFloat() / maxScroll).coerceIn(0f, 1f)
        val thumbH = (trackH * viewportH / contentH).coerceIn(10, trackH).toFloat()
        val y = 14 + ratio * (trackH - thumbH)
        descThumbView.layoutParams = FrameLayout.LayoutParams(13, thumbH.toInt()).apply {
            leftMargin = 1
            topMargin = y.toInt()
        }
    }

    /**
     * The original's card change (60 fps recording): the old card narrows and
     * fades out, the new one widens and fades in ([DeckEditorPresenter.flipFrame]),
     * while the name, type and description type out one after the other
     * ([DeckEditorPresenter.typedLengths]). Both run on one 60 fps clock.
     */
    private fun startCardFlip(oldArt: Bitmap?, newArt: Bitmap?, name: String, type: String, desc: String) {
        val flip = cardFlip ?: CardFlip(
            mainHandler, detailArtView, detailNameView, detailTypeView, detailDescView,
        ) { detailDescView.post { updateDescThumb() } }.also { cardFlip = it }
        flip.start(oldArt, newArt, name, type, desc)
    }

    /** L173: the magnifier's large view of the card the panel shows. */
    private fun showBigCard() {
        val id = shownDetailId ?: return
        val info = DeckEditorPresenter.detailInfo(
            id, names, typeById, subTypeById, atkById, defById, levelById, descById,
        )
        val monster = typeById[id].let { it != "Spell" && it != "Trap" }
        val inDeck = (deckCounts[id] ?: 0) + (fusionCounts[id] ?: 0) + (sideCounts[id] ?: 0)
        CardMagnifier.show(
            this, cardArt.full(id), info, monster,
            tr("Poseídas: %s · En el mazo: %s", owned[id] ?: 0, inDeck),
        )
    }

    /** Cancels a running flip and leaves the art at rest. */
    private fun stopCardFlip() {
        cardFlip?.stop()
    }

    /**
     * S19.15/S19.33: fills the left-panel detail like the original's kaban
     * panel → big card (full art) on top, brown info panel below with
     * yellow name (title case), green Spanish type, white description and
     * yellow ATK/DEF pinned at the bottom.
     */
    private fun renderCardDetail(id: Int) {
        // Re-renders of the same card change nothing (and must not restart
        // a running flip); only a new card flips and types out.
        if (id == shownDetailId) return
        val info = DeckEditorPresenter.detailInfo(
            id, names, typeById, subTypeById, atkById, defById, levelById, descById,
        )
        val oldArt = if (shownDetailId == null) cardBackBm else cardArt.full(shownDetailId!!)
        shownDetailId = id
        val newArt = cardArt.full(info.id)
        detailStatsView.text = if (info.atk > 0 || info.def > 0) {
            "ATK/${info.atk}  DEF/${info.def}"
        } else {
            ""
        }
        detailDescScroll.scrollTo(0, 0)
        startCardFlip(oldArt, newArt, info.name, info.typeLabel, info.description)
        // Counter the frame stretch on the glyphs only (textScaleX), not on
        // the views: a view scaleX shrinks the text box around its centre and
        // leaves empty bands on both sides of the brown box.
        listOf(detailNameView, detailTypeView, detailDescView, detailStatsView)
            .forEach { it.textScaleX = aspectCounter }
    }

    /**
     * S19.37 (video + REA evidence, user-verified): the original's
     * construction screen puts the CURRENT DECK in the centre grid (40
     * tiles: the deck's cards in deck order, no paging) and the TRUNK
     * (owned cards) in the right-side list filtered by the attribute
     * gems. The earlier "browser" model showed the pool here instead,
     * which is why the deck read as "completely wrong". Tiles are the
     * deck's cards; tapping one shows its left-panel detail (like the
     * video); long-pressing removes one copy.
     */
    private fun renderBrowser() {
        pruneLocks(browserHost)
        browserHost.removeAllViews()
        val counts = browserCounts()
        // Deck order preserved (groupingBy keeps first occurrence).
        val ordered = counts.flatMap { (id, count) -> List(count) { id } }
        // Fusion cards never go to the main grid (they have their own
        // pile); side mode shows the side pile instead.
        val mainOrdered = if (sideMode) {
            ordered
        } else {
            ordered.filter { DeckEditorPresenter.sectionOf(typeById[it], subTypeById[it]) != DeckSection.FUSION }
        }
        val pages = DeckEditorPresenter.pageCount(mainOrdered.size, DeckEditorFrame.PAGE_SIZE)
        page = page.coerceIn(0, pages - 1)
        pageLabel.text = "${page + 1} / $pages"
        // Measured: the original shows no pager under a one-page (40-card) deck.
        val pagerVisibility = if (DeckEditorPresenter.showPager(pages)) View.VISIBLE else View.GONE
        listOf(pagePrev, pageLabel, pageNext).forEach { it.visibility = pagerVisibility }
        if (mainOrdered.isEmpty()) {
            val empty = TextView(this).apply {
                text = if (sideMode) tr("Mazo lateral vacío.") else tr("El mazo está vacío: toca una carta del baúl para agregarla.")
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
            return
        }
        val pageCards = DeckEditorPresenter.pageSlice(mainOrdered, page, DeckEditorFrame.PAGE_SIZE)
        for ((index, id) in pageCards.withIndex()) {
            val col = index % DeckEditorFrame.GRID_COLS
            val rowIdx = index / DeckEditorFrame.GRID_COLS
            browserHost.addView(deckTileView(id, col, rowIdx))
        }
    }

    /**
     * S19.37 one deck-grid tile: the FULL card art. Tap shows the card's
     * left-panel detail (like the video); dragging a card toward the right
     * edge removes one copy from its pile (the original's deck-to-strip
     * drag gesture, proven by REA: 40→39, monsters 27→26, grid re-flows).
     */
    private fun deckTileView(id: Int, col: Int, rowIdx: Int): View {
        val rect = DeckEditorFrame.tileRect(col, rowIdx)
        val host = FrameLayout(this).apply {
            layoutParams = frameLayoutParams(rect.left, rect.top, DeckEditorFrame.TILE_W, DeckEditorFrame.TILE_H)
            isClickable = true
        }
        val mini = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            setBackgroundColor(0xFF16100A.toInt())
            layoutParams = frameLayoutParams(0f, 0f, DeckEditorFrame.TILE_W, DeckEditorFrame.TILE_H)
            setImageBitmap(cardArt.full(id) ?: cardArt.mini(id))
        }
        host.addView(mini)
        // S12: the shipped NUEVO stamp over a card won this session.
        if (NewCardBadge.has(id)) {
            host.addView(ImageView(this).apply {
                scaleType = ImageView.ScaleType.FIT_XY
                layoutParams = frameLayoutParams(
                    0f, DeckEditorFrame.TILE_H - DeckEditorFrame.TILE_W * 45f / 139f,
                    DeckEditorFrame.TILE_W.toFloat(), DeckEditorFrame.TILE_W * 45f / 139f,
                )
                setImageBitmap(chromeArt.load("duel/get/card_new_s"))
            })
        }
        // L170: drag the card onto the trunk to take it out of the deck.
        attachCardDrag(host, id, DropZone.DECK, horizontalOnly = false)
        host.setOnClickListener {
            NewCardBadge.seen(id)
            detailCardId = id
            renderAll()
        }
        host.contentDescription = tr("Ver %s (arrastrala al baúl para quitarla)", names[id] ?: "Carta #$id")
        return host
    }

    /**
     * L170: drag and drop like the original (user recording: a card is
     * dragged from the deck to the trunk to take it out, and back to put it
     * in). A press that moves past the touch slop lifts a ghost of the card
     * that follows the finger; releasing it applies
     * [DeckEditorPresenter.dragAction] for the zone under the finger. Short
     * taps and long presses keep their own listeners. [horizontalOnly] lets
     * vertical moves keep scrolling the trunk.
     */
    private fun attachCardDrag(view: View, id: Int, from: DropZone, horizontalOnly: Boolean) {
        val slop = ViewConfiguration.get(this).scaledTouchSlop
        var downX = 0f
        var downY = 0f
        var active = false
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    active = false
                    // Deck tiles: the grid must not take the move as a page swipe.
                    if (!horizontalOnly) v.parent?.requestDisallowInterceptTouchEvent(true)
                    false
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!active) {
                        val dx = event.rawX - downX
                        val dy = event.rawY - downY
                        val far = dx * dx + dy * dy > slop * slop
                        if (far && (!horizontalOnly || kotlin.math.abs(dx) > kotlin.math.abs(dy))) {
                            active = true
                            v.cancelLongPress()
                            v.isPressed = false
                            v.parent?.requestDisallowInterceptTouchEvent(true)
                            showDragGhost(id)
                        }
                    }
                    if (active) moveDragGhost(event.rawX, event.rawY)
                    active
                }
                MotionEvent.ACTION_UP -> {
                    if (!active) return@setOnTouchListener false
                    active = false
                    hideDragGhost()
                    val (fx, fy) = toFrame(event.rawX, event.rawY)
                    val zone = DeckEditorPresenter.dropZone(fx, fy, trunkLeft())
                    when (DeckEditorPresenter.dragAction(from, zone)) {
                        DragAction.ADD -> onCardTapped(id)
                        DragAction.REMOVE -> removeFromDeck(id)
                        DragAction.NONE -> Unit
                    }
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    val was = active
                    active = false
                    if (was) hideDragGhost()
                    was
                }
                else -> active
            }
        }
    }

    /** Screen (raw) coordinates -> 800x600 frame coordinates. */
    private fun toFrame(rawX: Float, rawY: Float): Pair<Float, Float> {
        val loc = IntArray(2)
        frameContainer.getLocationOnScreen(loc)
        val sx = frameContainer.scaleX.takeIf { it > 0f } ?: 1f
        val sy = frameContainer.scaleY.takeIf { it > 0f } ?: 1f
        return (rawX - loc[0]) / sx to (rawY - loc[1]) / sy
    }

    /** Left edge of the trunk column (it slides left while expanded). */
    private fun trunkLeft(): Float =
        DeckEditorFrame.detailScrollBox.left + if (trunkExpanded) DeckEditorFrame.TRUNK_EXPAND_DX else 0f

    private fun showDragGhost(id: Int) {
        val ghost = dragGhost ?: ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            alpha = 0.85f
            isClickable = false
            frameContainer.addView(
                this, frameLayoutParams(0f, 0f, DeckEditorFrame.TILE_W, DeckEditorFrame.TILE_H),
            )
            dragGhost = this
        }
        ghost.setImageBitmap(cardArt.full(id) ?: cardArt.mini(id))
        ghost.bringToFront()
        ghost.visibility = View.VISIBLE
    }

    private fun moveDragGhost(rawX: Float, rawY: Float) {
        val ghost = dragGhost ?: return
        val (fx, fy) = toFrame(rawX, rawY)
        ghost.translationX = fx - DeckEditorFrame.TILE_W / 2f
        ghost.translationY = fy - DeckEditorFrame.TILE_H / 2f
    }

    private fun hideDragGhost() {
        dragGhost?.visibility = View.GONE
    }

    private fun removeFromDeck(id: Int) {
        screenAudio?.ui("card_move")
        when {
            sideMode -> sideCounts = DeckEditorPresenter.remove(sideCounts, id)
            DeckEditorPresenter.sectionOf(typeById[id], subTypeById[id]) == DeckSection.FUSION ->
                fusionCounts = DeckEditorPresenter.remove(fusionCounts, id)
            else -> deckCounts = DeckEditorPresenter.remove(deckCounts, id)
        }
        renderAll()
    }

    /**
     * One browse tile: the FULL card (name + art + text box), no frame
     * overlay and no count strip → measured on the original capture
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
                    lockAspect(this)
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
            host.contentDescription = tr("No posees %s", row.name)
        }
        // S19.30: the tile is pure art (full card, FIT_XY) and must fill its
        // 39x68 frame slot like the original's touching cards; the 0.6
        // counter-scale belongs to text leaves only (count badge above).
        return host
    }

    private fun onCardTapped(id: Int) {
        val counts = browserCounts()
        when (val result = DeckEditorPresenter.add(counts, owned, id)) {
            is AddResult.Added -> {
                screenAudio?.ui("card_move")
                selectedCardId = null
                lastTrunkTap = 0
                when {
                    sideMode -> sideCounts = result.deckCounts
                    // A Fusion monster tapped in the trunk lands in the
                    // fusion pile (its own section), like the original
                    // routes by card type.
                    DeckEditorPresenter.sectionOf(typeById[id], subTypeById[id]) ==
                        DeckSection.FUSION -> fusionCounts = result.deckCounts
                    else -> deckCounts = result.deckCounts
                }
                renderAll()
            }
            is AddResult.Rejected -> {
                screenAudio?.ui("unable")
                Toast.makeText(this, result.message, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun changePage(delta: Int) {
        // S19.37: the centre grid is the deck itself; pages split its own
        // 40..60 cards across the 10x4 grid (the original's deck is 40,
        // so page 1 of 1 is the common case).
        val counts = browserCounts()
        val ordered = counts.flatMap { (id, count) -> List(count) { id } }
        val total = if (sideMode) ordered.size else ordered.filter {
            DeckEditorPresenter.sectionOf(typeById[it], subTypeById[it]) != DeckSection.FUSION
        }.size
        val pages = DeckEditorPresenter.pageCount(total, DeckEditorFrame.PAGE_SIZE)
        val next = (page + delta).coerceIn(0, pages - 1)
        if (next != page) {
            screenAudio?.ui("cursor")
            page = next
            renderBrowser()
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

    /** Localized windows/panels, keyed only on their own corner matte. */
    private fun chromePlain(base: String): Bitmap? {
        for (candidate in localized(base)) {
            chromeArt.loadCornerKeyed(candidate)?.let { return it }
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
            // Chrome buttons only (EXPORTAR/IMPORTAR/ATRúS idle+push, T13):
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
        val kabanRaw = chromeArt.loadKeyed("deck_c/kabegami/kaban", ICON_MATTE)
        // Txx: the kaban sheet itself is the right column's fixed background.
        kabanColumnBm = kabanRaw
        val kabanKageBm = chromeArt.load("deck_c/kabegami/kaban_kage")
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
        // The icon strips ship on a (85,255,0) matte, not #00FF00 (see ICON_MATTE).
        val zokuseiBm = chromeArt.loadKeyed("deck_c/icon/icon_zokusei", ICON_MATTE)
        // L165: the expanded trunk's filter, sort modes and row icons.
        val filterMiniBm = chromeArt.loadColorKey("deck_c/kabegami/filter_mini")
        val sortBm = chromeArt.loadKeyed("deck_c/icon/icon_sort", ICON_MATTE)
        val syuzokuBm = chromeArt.loadKeyed("deck_c/icon/icon_syuzoku", ICON_MATTE)
        val mahouwanaBm = chromeArt.loadKeyed("deck_c/icon/icon_mahouwana", ICON_MATTE)
        val starIconBm = chromeArt.loadKeyed("deck_c/icon/icon_star", ICON_MATTE)
        // S19.17: right edge strip = blue `right.bmp` (the left panel's
        // scrollbar is painted in `kabegami_l_?.bmp`, S19.30).
        val rightScrollbarBm = chromeArt.loadColorKey("deck_c/kabegami/right")
        val exportIdle = chromeAny("deck_c/kabegami/export_1_{l}")
        val exportPush = chromeAny("deck_c/kabegami/export_2_{l}")
        val importIdle = chromeAny("deck_c/kabegami/import_1_{l}")
        val importPush = chromeAny("deck_c/kabegami/import_2_{l}")
        val backIdle = chromeAny("deck_c/kabegami/back_1_{l}")
        val backPush = chromeAny("deck_c/kabegami/back_2_{l}")
        // S19.29: the original filter modal (`w_filter_small.bmp` 385x121)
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
        val vortexFile = PackRepository.findCardBack(listOf(repo.packDir(game).parentFile ?: repo.packDir(game)), game, mini = false)
        var vortexBm: Bitmap? = null
        if (vortexFile != null && vortexFile.isFile) {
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
            filterMiniBm?.let { filterMiniView.setImageBitmap(it) }
            sortStrip = sortBm
            syuzokuStrip = syuzokuBm
            mahouwanaStrip = mahouwanaBm
            starBm = starIconBm
            // Rows built before the slot loaded keep the flat fill:
            // rebuild them so the oval texture shows.
            renderDetails()
            swapArrowBm?.let {
                swapArrowView.setImageBitmap(it)
                swapArrowView.visibility = View.VISIBLE
                lateralBtn.text = ""
                lateralBtn.background = null
            }
            rightScrollbarBm?.let { rightScrollbarView.setImageBitmap(it) }
            kabanColumnBm?.let { kabanColumnView.setImageBitmap(it) }
            kabanKageBm?.let { kabanKageView.setImageBitmap(it) }
            vortexBm?.let {
                vortexView.setImageBitmap(it)
                cardBackBm = it
            }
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
                text = tr("Guardar igual")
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
            if (PortSettings.originalAspect) {
                minOf(resources.displayMetrics.widthPixels, resources.displayMetrics.heightPixels * 4 / 3)
            } else {
                resources.displayMetrics.widthPixels
            },
            resources.displayMetrics.heightPixels,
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
        Toast.makeText(this, tr("Mazo guardado."), Toast.LENGTH_SHORT).show()
        after()
    }

    private fun legacyWarning(message: String, withForceSave: Boolean, onForce: () -> Unit) {
        val builder = AlertDialog.Builder(this)
            .setTitle(tr("Mazo inválido"))
            .setMessage(message)
        if (withForceSave) {
            builder.setNegativeButton(tr("Guardar igual")) { _, _ -> onForce() }
        }
        builder.setPositiveButton(tr("Corregir"), null)
        builder.showThemed(this, game)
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
            screenAudio?.ui("decide")
            persist(cards, fusion, side)
            return
        }
        screenAudio?.ui("unable")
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
            Toast.makeText(this, tr("No se pudo exportar: %s", e.message), Toast.LENGTH_SHORT).show()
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
                showWarningDialog(tr("Archivo no válido: no se pudo leer el mazo."), withForceSave = false)
                return
            }
            deckCounts = decoded.first.toList().groupingBy { it }.eachCount()
            fusionCounts = decoded.second.toList().groupingBy { it }.eachCount()
            sideCounts = emptyMap()
            loadedDeck = null
            renderAll()
            showSuccessDialog {}
        } catch (e: Exception) {
            Toast.makeText(this, tr("No se pudo importar: %s", e.message), Toast.LENGTH_SHORT).show()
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

        /** Card art height: 280 like the vortex (the original's card ends at fy ~380). */
        private const val DETAIL_ART_H = 280

        /**
         * Matte of the `deck_c/icon` strips: (85,255,0) in the files, which
         * ChromeArt's RGB_565 decode turns into (82,255,0).
         */
        private const val ICON_MATTE = 0x52FF00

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
    /**
     * L171: the trunk's scroll view. The original moves its list in whole
     * rows, so every row sits on a slot of the fixed kaban background (user
     * recording); a finger drag here jumps row by row
     * ([DeckEditorPresenter.snapTrunkScroll]) instead of sliding freely, and
     * a mouse wheel notch moves one row. Child rows still get horizontal
     * drags (they ask the parent not to intercept).
     */
    private class RowSnapScrollView(context: Context, private val pitch: Int) : ScrollView(context) {

        private val slop = ViewConfiguration.get(context).scaledTouchSlop
        private var downY = 0f
        private var startScroll = 0
        private var dragging = false

        private fun maxScroll(): Int = ((getChildAt(0)?.height ?: 0) - height).coerceAtLeast(0)

        override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downY = ev.y
                    startScroll = scrollY
                    dragging = false
                }
                MotionEvent.ACTION_MOVE -> {
                    if (kotlin.math.abs(ev.y - downY) > slop) {
                        dragging = true
                        return true
                    }
                }
            }
            return false
        }

        @android.annotation.SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(ev: MotionEvent): Boolean {
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downY = ev.y
                    startScroll = scrollY
                    dragging = true
                }
                MotionEvent.ACTION_MOVE -> if (dragging) {
                    val target = DeckEditorPresenter.snapTrunkScroll(startScroll, ev.y - downY, pitch, maxScroll())
                    if (target != scrollY) scrollTo(0, target)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> dragging = false
            }
            return true
        }

        override fun onGenericMotionEvent(event: MotionEvent): Boolean {
            if (event.actionMasked == MotionEvent.ACTION_SCROLL) {
                val notch = event.getAxisValue(MotionEvent.AXIS_VSCROLL)
                if (notch != 0f) {
                    val step = if (notch > 0f) -pitch else pitch
                    scrollTo(0, (scrollY + step).coerceIn(0, (maxScroll() / pitch) * pitch))
                    return true
                }
            }
            return super.onGenericMotionEvent(event)
        }
    }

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

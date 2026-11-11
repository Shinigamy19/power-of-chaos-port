package com.reaprojects.poc.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.reaprojects.poc.data.CollectionStore
import com.reaprojects.poc.data.PackMissingException
import com.reaprojects.poc.data.PackRepository
import com.reaprojects.poc.engine.NativeEngine
import java.io.File
import java.util.concurrent.Executors

/**
 * Card list screen (S11.5, T11d re-skin, T16 fixes): composes in the
 * virtual 800x600 frame under the L38 full-bleed per-axis transform
 * (same policy as the duel screen). The original `list/list_bg.bmp`
 * IS the whole screen - its cells are PAINTED (9x5 grid measured at
 * (230,108), 50x71 cells, 55x87 pitch) - so tiles land on them like
 * the duel field: owned cards show mini art, unowned pool cards show
 * the pack's REAL mini card back (T11e - `cards/back_mini.bmp`, the
 * official card_ura.bmp; the older "no original back bitmap exists"
 * note was wrong) dimmed as the S10 lock affordance. The procedural
 * spiral remains only as fallback for pre-T11e bundles. The header
 * counter "NN / MMM" and "Página X / Y" digits render with the
 * original strips (get_font / page_font, chroma keyed per strip by
 * corner majority - T16: green/red/light-blue backgrounds differ per
 * game, a hardcoded green key left kaiba/joey strips on solid
 * plates); slices are uniform width/10 cells, which the T16 PIL probe
 * verified against every strip's glyph ink runs (span tables pinned
 * in CollectionPresenterTest). Page digits CENTER on their
 * `list_scene.txt` anchor y ([CollectionPresenter.digitTop]) so they
 * land inside the painted page boxes; the page-box slash is PAINTED
 * in list_bg, while the counter's slash is matched text (documented:
 * the get_symbol strip anchors point at the detail area, not the
 * counter, so it is not the slash source).
 *
 * T16 title/back layering: `list_bg` BAKES an English "CARD LIST"
 * title and "Back" button into yugi's background, and the Spanish
 * `list_name_s` / `back_on_s` plates cover them ONLY when both layers
 * share the same per-axis full-bleed transform - the aspect-locked
 * (uniform-scale) plates rendered ~1.67x narrower at 2400x1080 and
 * let the painted English art peek out beside them (the reported
 * duplicate title). Title and back therefore take the background's
 * FIT_XY mapping (native-size rect at the scene anchor, no aspect
 * lock), exactly like the original 800x600 composition under one
 * transform; kaiba/joey have no baked title under their plates but
 * follow the same rule so their chrome stays seam-free.
 *
 * Nav = the original back_on/off and pe_yaji art at their
 * `list_scene.txt` coordinates (Spanish `_s` first) plus horizontal
 * swipe; the S10 "other games" section stays reachable via a restyled
 * toggle (concatenated pagination keeps the existing semantics: pool
 * rows, then foreign rows when enabled).
 *
 * List building lives in [CollectionPresenter] (JVM-tested); this class
 * wires Views only. Tapping a card keeps the exact existing dialog.
 */
class CollectionActivity : Activity() {

    private lateinit var repo: PackRepository
    private lateinit var pack: PackRepository.Pack
    private lateinit var collection: CollectionStore
    private lateinit var cardArt: CardArt
    private lateinit var chromeArt: ChromeArt
    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    private lateinit var game: String
    private var gameBit = 1
    private var maskById: Map<Int, Int> = emptyMap()
    private var poolIds: List<Int> = emptyList()
    private var names: Map<Int, String> = emptyMap()
    private var owned: Map<Int, Int> = emptyMap()
    private var foreignOn = false

    /** Page inside the concatenated pool(+foreign) list; selected card id. */
    private var pageIndex = 0
    private var selectedId: Int? = null

    // ------------------------------------------------------------- frame views
    private lateinit var frameContainer: FrameLayout
    private lateinit var bg: ImageView
    private lateinit var gridHost: SwipeHost
    private lateinit var titleView: ImageView
    private lateinit var backView: ImageView
    private lateinit var detailArt: ImageView
    private lateinit var detailName: TextView
    private lateinit var detailType: TextView
    private lateinit var detailDesc: TextView
    private lateinit var detailDescScroll: android.widget.ScrollView
    private lateinit var detailStats: TextView
    private lateinit var magnifier: ImageView
    private lateinit var counterRow: LinearLayout
    private lateinit var counterFallback: TextView
    private lateinit var pageCurRow: LinearLayout
    private lateinit var pageCurFallback: TextView
    private lateinit var pageTotalRow: LinearLayout
    private lateinit var foreignToggle: TextView
    private lateinit var prevButton: TextView
    private lateinit var nextButton: TextView

    /** Original digit strips (green-keyed), decoded off-thread. */
    private var counterStrip: Bitmap? = null
    /** L172: the counter's "/", "." and "%" glyphs (get_symbol / perce_symbol). */
    private var symbolStrip: Bitmap? = null

    /** L172: card data for the detail box (union of the installed catalogs). */
    private var typeById: Map<Int, String> = emptyMap()
    private var subTypeById: Map<Int, String> = emptyMap()
    private var atkById: Map<Int, Int> = emptyMap()
    private var defById: Map<Int, Int> = emptyMap()
    private var levelById: Map<Int, Int> = emptyMap()
    private var descById: Map<Int, String> = emptyMap()

    /** L172: the card the left panel shows (null = card back) and its flip. */
    private var shownId: Int? = null
    private var lastRows: List<CollectionRow> = emptyList()
    private var detailStatsReady = false
    private var cardFlip: CardFlip? = null
    private var cachedFullBack: Bitmap? = null
    private var fullBackLoaded = false

    /** L172: the counter alternates "N/M" and "P%" like the original. */
    private var counterTexts = "" to ""
    private var showPercent = false
    private val counterSwap = object : Runnable {
        override fun run() {
            showPercent = !showPercent
            renderCounter(if (showPercent) counterTexts.second else counterTexts.first)
            mainHandler.postDelayed(this, CollectionPresenter.COUNTER_SWAP_MS)
        }
    }
    private var pageStrip: Bitmap? = null

    private var transformedForWidth = -1
    private var transformedForHeight = -1
    private val aspectLocked = mutableListOf<View>()
    private var aspectCounter = 1f

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        game = intent.getStringExtra(EXTRA_GAME) ?: "yugi"
        gameBit = Games.bit(game)

        // L35 rule: the window first - no I/O, no decode before this line.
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

        // Foreign-card masks/names come from the UNION of every installed
        // pack: each pack's pools.bin only holds its own pool.
        val installed = Games.ALL.mapNotNull { (id, _) ->
            runCatching { repo.load(id) }.getOrNull()
        }
        maskById = PackRepository.unionMasks(installed.map { PackRepository.poolsMasks(it.poolsBin) })
        // S19.35: Spanish display names like the original (fallback English).
        val catalog = installed.flatMap { it.catalog }
        // L172: the same id appears in several packs; a pack without the
        // Spanish name (or description) must not override one that has it.
        val byId = catalog.groupBy { it.id }
        names = byId.mapValues { (_, cards) ->
            cards.firstOrNull { it.nameEs.isNotBlank() }?.nameEs ?: cards.first().name
        }
        descById = byId.mapValues { (_, cards) ->
            cards.firstOrNull { it.description.isNotBlank() }?.description ?: ""
        }
        typeById = catalog.associate { it.id to it.typeCode }
        subTypeById = catalog.associate { it.id to it.subType }
        atkById = catalog.associate { it.id to it.atk }
        defById = catalog.associate { it.id to it.def }
        levelById = catalog.associate { it.id to it.level }
        poolIds = PackRepository.poolsMasks(pack.poolsBin).keys.toList()
        owned = collection.copiesById()
        cardArt = CardArt(installed.map { repo.packDir(it.game) })
        chromeArt = ChromeArt(listOf(repo.packDir(pack.game)), Games.chromeDir(pack.game))

        render()
        executor.execute { loadChromeArt() }
        mainHandler.postDelayed(counterSwap, CollectionPresenter.COUNTER_SWAP_MS)
    }

    override fun onDestroy() {
        super.onDestroy()
        mainHandler.removeCallbacks(counterSwap)
        cardFlip?.stop()
        executor.shutdownNow()
        if (::collection.isInitialized) collection.close()
    }

    // --------------------------------------------------------------- layout

    private fun buildUi() {
        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        frameContainer = FrameLayout(this)
        root.addView(
            frameContainer,
            frameLayoutParams(0f, 0f, FrameMapper.FRAME_WIDTH.toFloat(), FrameMapper.FRAME_HEIGHT.toFloat()),
        )

        // Full-bleed background (placeholder until loadChromeArt decodes it).
        bg = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            setBackgroundColor(0xFFEFE0BC.toInt())
        }
        frameContainer.addView(
            bg,
            frameLayoutParams(0f, 0f, FrameMapper.FRAME_WIDTH.toFloat(), FrameMapper.FRAME_HEIGHT.toFloat()),
        )

        // Grid host BELOW the chrome: cells take taps, chrome stays on top.
        gridHost = SwipeHost(this) { delta -> changePage(delta) }
        frameContainer.addView(
            gridHost,
            frameLayoutParams(0f, 0f, FrameMapper.FRAME_WIDTH.toFloat(), FrameMapper.FRAME_HEIGHT.toFloat()),
        )

        val chrome = Games.listChrome(game)

        // Title art (list_name / cardlistmoji) - painted bg shows until
        // it loads. T16: shares the background's per-axis FIT_XY mapping
        // (no aspect lock) so it COVERS the English "CARD LIST" that
        // yugi's list_bg bakes in - both layers then transform
        // identically, like the original 800x600 composition.
        titleView = ImageView(this).apply { scaleType = ImageView.ScaleType.FIT_XY }
        frameContainer.addView(
            titleView,
            frameLayoutParams(chrome.titleX.toFloat(), chrome.titleY.toFloat(), 1f, 1f),
        )

        // Back button: painted until the off/on art loads; click always
        // live. Same per-axis mapping as the title (T16): it covers the
        // English "Back" painted into yugi's list_bg.
        backView = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            isClickable = true
            setOnClickListener { finish() }
        }
        frameContainer.addView(backView, frameLayoutParams(CollectionFrame.backButton(game)))

        // L172 detail panel like the original: the card (back when idle) in
        // the art box, and the parchment text box below with black name,
        // type label and description, ATK/DEF right-aligned at the bottom.
        detailArt = ImageView(this).apply { scaleType = ImageView.ScaleType.FIT_XY }
        frameContainer.addView(detailArt, frameLayoutParams(CollectionFrame.detailArt))
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(2, 2, 2, 2)
        }
        fun boxText(bold: Boolean) = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_PX, 12f)
            typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            setTextColor(0xFF000000.toInt())
            includeFontPadding = false
        }
        detailName = boxText(bold = true).apply {
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(0, 2, 0, 4)
        }
        detailType = boxText(bold = false).apply { setPadding(0, 2, 0, 4) }
        detailDesc = boxText(bold = false).apply {
            // Measured on the original: lines 19px apart.
            if (android.os.Build.VERSION.SDK_INT >= 28) lineHeight = 19 else setLineSpacing(5f, 1f)
        }
        detailDescScroll = android.widget.ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            addView(detailDesc)
        }
        detailStats = boxText(bold = false).apply {
            gravity = Gravity.END
            setPadding(0, 0, 4, 2)
        }
        box.addView(detailName)
        box.addView(detailType)
        box.addView(detailDescScroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        box.addView(detailStats)
        frameContainer.addView(box, frameLayoutParams(CollectionFrame.detailText))
        // Magnifier on the art's bottom-right corner: the card in a large dialog.
        magnifier = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            setImageBitmap(magnifierIcon())
            visibility = View.GONE
            isClickable = true
            contentDescription = "Ver la carta en grande"
            setOnClickListener { showBigCard() }
        }
        frameContainer.addView(
            magnifier,
            frameLayoutParams(CollectionFrame.detailArt.right - 30f, CollectionFrame.detailArt.bottom - 30f, 26f, 26f),
        )
        lockAspect(magnifier)

        // Owned counter "NN / MMM": text fallback until the strip loads.
        // END gravity right-aligns whatever mode renders inside the
        // fixed-width row placed at counterRight - width.
        counterRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            // Digits and the taller symbol glyphs share their baseline.
            gravity = Gravity.END or Gravity.BOTTOM
        }
        counterFallback = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_PX, 13f)
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(0xFFB03A10.toInt())
            setShadowLayer(1f, 1f, 1f, 0xFFFFF0C8.toInt())
        }
        counterRow.addView(counterFallback)
        frameContainer.addView(counterRow, frameLayoutParams(0f, 0f, 10f, 10f))
        lockAspect(counterRow)

        // "Other games" toggle (S10), restyled as a compact parchment chip.
        foreignToggle = TextView(this).apply {
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_PX, 10f)
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(0xFF4A120A.toInt())
            background = chipDrawable()
            setOnClickListener {
                foreignOn = !foreignOn
                pageIndex = 0
                selectedId = null
                render()
            }
        }
        frameContainer.addView(foreignToggle, frameLayoutParams(CollectionFrame.foreignToggle))
        lockAspect(foreignToggle)

        // Page digits ("Página X / Y" as text until page_font loads; the
        // "/" of the box is painted in list_bg, so digit mode draws none).
        pageCurRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        pageCurFallback = pageFallback()
        pageCurRow.addView(pageCurFallback)
        frameContainer.addView(
            pageCurRow,
            frameLayoutParams(chrome.pageCurrentX.toFloat(), chrome.pageY.toFloat(), 40f, 20f),
        )
        lockAspect(pageCurRow)
        pageTotalRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        frameContainer.addView(
            pageTotalRow,
            frameLayoutParams(chrome.pageTotalX.toFloat(), chrome.pageY.toFloat(), 20f, 20f),
        )
        lockAspect(pageTotalRow)

        // Page arrows: styled fallback, original pe_yaji art when it loads.
        prevButton = pagerButton("‹") { changePage(-1) }
        frameContainer.addView(prevButton, frameLayoutParams(CollectionFrame.pagePrev))
        lockAspect(prevButton)
        nextButton = pagerButton("›") { changePage(1) }
        frameContainer.addView(nextButton, frameLayoutParams(CollectionFrame.pageNext))
        lockAspect(nextButton)

        root.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
            if (v === root) applyFrameTransform(root)
        }
        setContentView(root)
    }

    private fun pageFallback() = TextView(this).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_PX, 14f)
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(0xFF6B3A12.toInt())
        gravity = Gravity.CENTER_VERTICAL
        setShadowLayer(1f, 1f, 1f, 0xFFFFF0C8.toInt())
    }

    private fun pagerButton(glyph: String, action: () -> Unit): TextView =
        TextView(this).apply {
            text = glyph
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_PX, 22f)
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(0xFF7A1E0A.toInt())
            setShadowLayer(1f, 1f, 1f, 0xFFFFF0C8.toInt())
            setOnClickListener { action() }
        }

    private fun chipDrawable() = GradientDrawable().apply {
        setColor(0xE8C89A5C.toInt())
        setStroke(2, 0xFF6B3A12.toInt())
        cornerRadius = 6f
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

    /** L38 aspect lock: net uniform scale at sy, pivot centered. */
    private fun lockAspect(view: View, register: Boolean = true) {
        if (register && view !in aspectLocked) aspectLocked += view
        view.scaleX = aspectCounter
        view.scaleY = 1f
    }

    /** Frame placement: position PLUS size in frame px (never right/bottom). */
    private fun frameLayoutParams(left: Float, top: Float, width: Float, height: Float) =
        FrameLayout.LayoutParams(width.toInt().coerceAtLeast(1), height.toInt().coerceAtLeast(1)).apply {
            leftMargin = left.toInt()
            topMargin = top.toInt()
        }

    private fun frameLayoutParams(rect: FrameRect) =
        frameLayoutParams(rect.left, rect.top, rect.width, rect.height)

    /** Drop lock registrations of cells a re-render already replaced. */
    private fun pruneLocks(subtree: ViewGroup) {
        aspectLocked.removeAll { subtree.indexOfChild(it) >= 0 }
    }

    // ------------------------------------------------------------- rendering

    private fun render() {
        val poolRows = CollectionPresenter.rows(poolIds, owned, maskById, gameBit, names)
        val foreignRows =
            if (foreignOn) CollectionPresenter.foreignRows(owned, maskById, gameBit, names)
            else emptyList()
        val all = poolRows + foreignRows
        lastRows = all
        val ownedInPool = poolRows.count { it.owned }

        // Header counter: owned / pool total (S11.5), independent of page.
        counterTexts = CollectionPresenter.counterText(ownedInPool, poolIds.size) to
            CollectionPresenter.percentText(ownedInPool, poolIds.size)
        renderCounter(if (showPercent) counterTexts.second else counterTexts.first)

        // Detail panel: flips only when the shown card changes.
        updateDetail(poolRows + foreignRows)

        // Pagination math over the concatenated list (existing S10 semantics).
        val pages = CollectionPresenter.pageCount(all.size, CollectionPresenter.PAGE_SIZE)
        pageIndex = pageIndex.coerceIn(0, pages - 1)
        val pageRows = CollectionPresenter.pageSlice(all, pageIndex, CollectionPresenter.PAGE_SIZE)
        renderPageDigits(pageIndex + 1, pages)
        foreignToggle.text = "Otros juegos: ${if (foreignOn) "sí" else "no"}"

        // Grid cells on the painted list_bg slots.
        pruneLocks(gridHost)
        gridHost.removeAllViews()
        for ((index, row) in pageRows.withIndex()) {
            val col = index % CollectionFrame.GRID_COLS
            val rowIdx = index / CollectionFrame.GRID_COLS
            gridHost.addView(cellView(row, col, rowIdx))
        }
        // Selection frame over the selected cell when it is on this page.
        val selected = selectedId
        if (selected != null) {
            val visibleIndex = pageRows.indexOfFirst { it.id == selected }
            if (visibleIndex >= 0) {
                val frame = ImageView(this).apply {
                    scaleType = ImageView.ScaleType.FIT_XY
                    isClickable = false
                    setImageBitmap(chromeArt.loadColorKey("list/card_waku_s"))
                }
                gridHost.addView(frame, frameLayoutParams(CollectionFrame.selectionFrame(visibleIndex)))
                lockAspect(frame)
            }
        }
    }

    private fun cellView(row: CollectionRow, col: Int, rowIdx: Int): View {
        val rect = CollectionFrame.cellRect(col, rowIdx)
        val host = FrameLayout(this).apply {
            layoutParams = frameLayoutParams(rect)
            // L172: unowned slots are plain card backs, like the original.
            isClickable = true
            contentDescription = if (row.owned) row.name else "Carta no obtenida"
            setOnClickListener {
                // Owned: show it in the left panel; unowned: back to the card back.
                selectedId = if (row.owned) row.id else null
                render()
            }
        }
        val image = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            layoutParams = frameLayoutParams(0f, 0f, CollectionFrame.CELL_W, CollectionFrame.CELL_H)
            setImageBitmap(if (row.owned) cardArt.mini(row.id) else cardBack())
        }
        host.addView(image)
        return host
    }

    private fun renderCounter(text: String) {
        counterRow.removeAllViews()
        val strip = counterStrip
        val usable = strip != null && strip.width >= 10 && strip.width % 10 == 0
        if (!usable) {
            counterFallback.text = text
            counterRow.addView(counterFallback)
            placeCounter(text.length * 14)
            return
        }
        val cellW = CollectionPresenter.digitCellWidth(strip.width)
        val cellH = strip.height
        val chrome = Games.listChrome(game)
        val slashColor = chrome.counterSlashColor
        val symbols = symbolStrip
        var width = 0
        for (ch in text) {
            val span = CollectionPresenter.symbolSpan(ch, chrome.symbolWidths)
            if (symbols != null && span != null && span.first + span.second <= symbols.width) {
                // L172: the original's own "/", "." and "%" glyphs.
                counterRow.addView(
                    ImageView(this).apply {
                        scaleType = ImageView.ScaleType.FIT_XY
                        setImageBitmap(Bitmap.createBitmap(symbols, span.first, 0, span.second, symbols.height))
                    },
                    LinearLayout.LayoutParams(span.second, symbols.height),
                )
                width += span.second
                continue
            }
            val lp = LinearLayout.LayoutParams(cellW, cellH)
            width += cellW
            when {
                ch.isDigit() -> counterRow.addView(digitView(strip, ch - '0', cellW, cellH), lp)
                ch == ' ' -> counterRow.addView(View(this), lp)
                else -> counterRow.addView(
                    // Matched to the strip's ink color (see ListChrome):
                    // the get_symbol strip is not the counter's slash
                    // source (its anchors point at the detail area).
                    TextView(this).apply {
                        setText(ch.toString())
                        gravity = Gravity.CENTER
                        setTextSize(TypedValue.COMPLEX_UNIT_PX, cellH * 0.9f)
                        setTextColor(slashColor)
                    },
                    lp,
                )
            }
        }
        placeCounter(width)
    }

    /**
     * Right-align the counter to the per-game anchor: the list_scene
     * "収集率フォント, 表示右上位置" coord is the counter's TOP-RIGHT
     * corner (T16 - yugi `get_font 761080`, kaiba `perce_font 790050`,
     * joey `get_font 697030`), so the row is placed with its right edge
     * at [Games.ListChrome.counterRight] and its top at counterY (the
     * top-edge model: kaiba's back art ends at y=48, its counter starts
     * at y=50 - centering would overlap the art). The yugi strip at the
     * true edge 761 spans x677..761, under the Atrás art, exactly where
     * the original draws it; the pre-T16 invented edge 786 pushed the
     * counter 25px off-anchor toward the screen corner.
     */
    private fun placeCounter(width: Int) {
        val chrome = Games.listChrome(game)
        val lp = frameLayoutParams(
            (chrome.counterRight - width).toFloat(), chrome.counterY.toFloat(),
            width.toFloat(), 1f,
        )
        lp.height = ViewGroup.LayoutParams.WRAP_CONTENT
        counterRow.layoutParams = lp
    }

    private fun renderPageDigits(current: Int, pages: Int) {
        val chrome = Games.listChrome(game)
        val strip = pageStrip
        val usable = strip != null && strip.width >= 10 && strip.width % 10 == 0
        if (!usable) {
            // Text fallback carries the whole "Página X / Y" label.
            pageTotalRow.visibility = View.GONE
            pageCurRow.visibility = View.VISIBLE
            pageCurFallback.text = "Página $current / $pages"
            val lp = frameLayoutParams(
                chrome.pageCurrentX.toFloat(), chrome.pageY.toFloat(),
                40f, 20f,
            )
            lp.width = ViewGroup.LayoutParams.WRAP_CONTENT
            lp.height = ViewGroup.LayoutParams.WRAP_CONTENT
            pageCurRow.layoutParams = lp
            return
        }
        pageCurRow.visibility = View.VISIBLE
        pageTotalRow.visibility = View.VISIBLE
        fillPageSlot(pageCurRow, current.toString(), strip)
        fillPageSlot(pageTotalRow, pages.toString(), strip)
        anchorPageSlot(pageCurRow, chrome.pageCurrentX)
        anchorPageSlot(pageTotalRow, chrome.pageTotalX)
    }

    private fun fillPageSlot(row: LinearLayout, text: String, strip: Bitmap) {
        row.removeAllViews()
        val cellW = CollectionPresenter.digitCellWidth(strip.width)
        val cellH = strip.height
        for (ch in text) {
            if (ch.isDigit()) {
                row.addView(
                    digitView(strip, ch - '0', cellW, cellH),
                    LinearLayout.LayoutParams(cellW, cellH),
                )
            }
        }
    }

    private fun anchorPageSlot(row: LinearLayout, anchorX: Int) {
        val chrome = Games.listChrome(game)
        val strip = pageStrip
        // T16: anchor y is the strip's vertical CENTER (painted page
        // boxes fit only under this model - see digitTop); width follows
        // the uniform width/10 cells.
        val top = CollectionPresenter.digitTop(chrome.pageY, strip?.height ?: 0)
        val width = (row.childCount * (strip?.let { CollectionPresenter.digitCellWidth(it.width) } ?: 15)).toFloat()
        val lp = frameLayoutParams(anchorX.toFloat(), top.toFloat(), width, 20f)
        lp.height = ViewGroup.LayoutParams.WRAP_CONTENT
        row.layoutParams = lp
    }

    private fun digitView(strip: Bitmap, digit: Int, cellW: Int, cellH: Int): ImageView =
        ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            setImageBitmap(Bitmap.createBitmap(strip, digit * cellW, 0, cellW, cellH))
        }

    /**
     * L172: the left panel like the original card list (recording): idle it
     * shows the card back and an empty box; an owned card flips in with its
     * name, type and description typing out in black on the parchment and
     * ATK/DEF right-aligned at the bottom; an unowned slot flips back to the
     * card back. The magnifier opens the same card in a large dialog.
     */
    private fun updateDetail(rows: List<CollectionRow>) {
        val row = rows.firstOrNull { it.id == selectedId && it.owned }
        val wanted = row?.id
        if (wanted == shownId && detailStatsReady) return
        detailStatsReady = true
        val oldArt = shownId?.let { cardArt.full(it) } ?: fullBack()
        shownId = wanted
        val flip = cardFlip ?: CardFlip(mainHandler, detailArt, detailName, detailType, detailDesc)
            .also { cardFlip = it }
        listOf(detailName, detailType, detailDesc, detailStats).forEach { it.textScaleX = aspectCounter }
        detailDescScroll.scrollTo(0, 0)
        if (row == null) {
            detailStats.text = ""
            magnifier.visibility = View.GONE
            val note = if (foreignOn) foreignNote(rows) else ""
            flip.start(oldArt, fullBack(), "", "", note)
            return
        }
        val info = DeckEditorPresenter.detailInfo(
            row.id, names, typeById, subTypeById, atkById, defById, levelById, descById,
        )
        val monster = typeById[row.id].let { it != "Spell" && it != "Trap" }
        detailStats.text = if (monster) CollectionPresenter.statsLine(info.atk, info.def) else ""
        magnifier.visibility = View.VISIBLE
        flip.start(oldArt, cardArt.full(row.id), info.name, info.typeLabel, info.description)
    }

    private fun foreignNote(rows: List<CollectionRow>): String {
        val foreign = rows.any { it.owned && !it.availableHere }
        return if (foreign) {
            "${CollectionPresenter.FOREIGN_SECTION} (poseídas fuera de ${Games.label(game)})"
        } else {
            "${CollectionPresenter.FOREIGN_SECTION}: ninguna poseída"
        }
    }

    /** The full-size card back for the idle left panel. */
    private fun fullBack(): Bitmap? {
        if (!fullBackLoaded) {
            fullBackLoaded = true
            cachedFullBack = repo.cardBackFile(game, mini = false)
                ?.let { BitmapFactory.decodeFile(it.absolutePath) }
        }
        return cachedFullBack ?: cardBack()
    }

    /** A drawn magnifier icon (lens + handle) on a parchment disc. */
    private fun magnifierIcon(): Bitmap {
        val size = 64
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val disc = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xE6F4E4BE.toInt() }
        canvas.drawCircle(size / 2f, size / 2f, size / 2f - 1f, disc)
        val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
            color = 0xFF6B3A1A.toInt()
        }
        canvas.drawCircle(size / 2f, size / 2f, size / 2f - 2.5f, ring)
        val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 6f
            strokeCap = Paint.Cap.ROUND
            color = 0xFF2A1408.toInt()
        }
        canvas.drawCircle(27f, 27f, 12f, ink)
        canvas.drawLine(36f, 36f, 47f, 47f, ink.apply { strokeWidth = 8f })
        return bitmap
    }

    private fun changePage(delta: Int) {
        val poolRows = CollectionPresenter.rows(poolIds, owned, maskById, gameBit, names)
        val foreignRows =
            if (foreignOn) CollectionPresenter.foreignRows(owned, maskById, gameBit, names)
            else emptyList()
        val pages = CollectionPresenter.pageCount(
            poolRows.size + foreignRows.size, CollectionPresenter.PAGE_SIZE,
        )
        val next = (pageIndex + delta).coerceIn(0, pages - 1)
        if (next != pageIndex) {
            pageIndex = next
            selectedId = null
            render()
        }
    }

    // ---------------------------------------------------------------- chrome

    /**
     * T11e: the pack's REAL mini card back (`cards/back_mini.bmp`, the
     * official card_ura.bmp) shown for unowned pool tiles, decoded once.
     * Falls back to the procedural vortex ONLY when no installed bundle
     * ships a back (pre-T11e bundle — documented).
     */
    private var cachedBack: Bitmap? = null

    private fun cardBack(): Bitmap {
        cachedBack?.let { return it }
        val real = repo.cardBackFile(game, mini = true)
            ?.let { BitmapFactory.decodeFile(it.absolutePath) }
        val bitmap = real ?: proceduralBack()
        cachedBack = bitmap
        return bitmap
    }

    /** Procedural fallback (pre-T11e bundles): mirrors the duel screen's vortex. */
    private fun proceduralBack(): Bitmap {
        val width = CollectionFrame.CELL_W.toInt()
        val height = CollectionFrame.CELL_H.toInt()
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.rgb(58, 12, 18))
        val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f
            color = Color.rgb(196, 120, 40)
        }
        canvas.drawRect(3f, 3f, width - 3f, height - 4f, border)
        val inner = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.5f
            color = Color.rgb(140, 40, 30)
        }
        val cx = width / 2f
        val cy = height / 2f
        for (r in listOf(6f, 10f, 14f, 18f)) canvas.drawCircle(cx, cy, r, inner)
        return bitmap
    }

    /** Language-suffixed candidates: Spanish art first (port renders es).
     *  `{l}` carries its own position: `back_on_{l}` -> `back_on_s`,
     *  `{l}_back1` -> `s_back1` (joey names the language as a prefix). */
    private fun localized(base: String): List<String> =
        listOf(base.replace("{l}", "s"), base.replace("{l}", ""), base.replace("{l}", "e"))

    private fun chromeAny(vararg paths: String, keyed: Boolean = false): Bitmap? {
        for (path in paths) for (candidate in localized(path)) {
            val art = if (keyed) chromeArt.loadAutoKeyed(candidate) else chromeArt.load(candidate)
            art?.let { return it }
        }
        return null
    }

    /** Decoded off the UI thread (L35), applied on the main thread. */
    private fun loadChromeArt() {
        val chrome = Games.listChrome(game)
        val bgBm = chromeAny("list/list_bg", "list/list_bg#s0", "list/list_bg#e0")
        val titleBm = chromeAny(chrome.titlePath)
        val backOff = chromeAny(chrome.backOffPath, keyed = true)
        val backOn = chromeAny(chrome.backOnPath, keyed = true)
        val prevIdle = chromeAny("${chrome.prevPath}1", chrome.prevPath, keyed = true)
        val prevPush = chromeAny("${chrome.prevPath}2", keyed = true)
        val nextIdle = chromeAny("${chrome.nextPath}1", chrome.nextPath, keyed = true)
        val nextPush = chromeAny("${chrome.nextPath}2", keyed = true)
        val pageBm = chromeAny(chrome.pageFontPath)?.let { keyStrip(it) }
        val counterBm = chromeAny(chrome.counterPath)?.let { keyStrip(it) }
        val symbolBm = chromeAny(chrome.symbolPath)?.let { keyStrip(it) }
        mainHandler.post {
            if (isFinishing || isDestroyed) return@post
            bgBm?.let { bg.setImageBitmap(it) }
            titleBm?.let {
                titleView.setImageBitmap(it)
                val lp = titleView.layoutParams as FrameLayout.LayoutParams
                lp.width = it.width
                lp.height = it.height
                titleView.layoutParams = lp
            }
            pageStrip = pageBm
            counterStrip = counterBm
            symbolStrip = symbolBm
            backOff?.let { off ->
                backView.setImageBitmap(off)
                val lp = backView.layoutParams as FrameLayout.LayoutParams
                lp.width = off.width
                lp.height = off.height
                backView.layoutParams = lp
                val on = backOn
                if (on != null) {
                    backView.setOnTouchListener { _, event ->
                        when (event.actionMasked) {
                            MotionEvent.ACTION_DOWN -> backView.setImageBitmap(on)
                            MotionEvent.ACTION_UP -> {
                                backView.setImageBitmap(off)
                                backView.performClick()
                            }
                            MotionEvent.ACTION_CANCEL -> backView.setImageBitmap(off)
                        }
                        true
                    }
                }
            }
            prevIdle?.let { applyArrowArt(prevButton, it, prevPush) }
            nextIdle?.let { applyArrowArt(nextButton, it, nextPush) }
            render()   // digits + selection frame pick up the loaded art
        }
    }

    /**
     * T16: keys each digit strip's FLAT chroma background by corner
     * majority ([CollectionPresenter.stripKey] over
     * [ChromeArt.cornerSamples]) instead of a hardcoded green key -
     * the six strips ship on green (#00FF00), red (#FF0000 / #E40000)
     * and light-blue (#8DD4FF) backgrounds per game, and only the
     * keyed copies sit cleanly over the painted chrome. No majority ->
     * the strip stays plain (documented fallback).
     */
    private fun keyStrip(source: Bitmap): Bitmap {
        val pixels = IntArray(source.width * source.height)
        source.getPixels(pixels, 0, source.width, 0, 0, source.width, source.height)
        val key = CollectionPresenter.stripKey(
            ChromeArt.cornerSamples(pixels, source.width, source.height),
        ) ?: return source
        return ChromeArt.chromaKey(source, key)
    }

    private fun applyArrowArt(view: TextView, idle: Bitmap, pressed: Bitmap?) {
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

    // ---------------------------------------------------------------- dialog

    /**
     * L172: the magnifier's large view of the shown card - the full card
     * image at a readable size plus its name, type, description, ATK/DEF
     * and the S10 ownership facts (copies, games it can be used in), which
     * the old tap dialog showed as plain text.
     */
    private fun showBigCard() {
        val id = shownId ?: return
        val row = lastRows.firstOrNull { it.id == id } ?: return
        val info = DeckEditorPresenter.detailInfo(
            id, names, typeById, subTypeById, atkById, defById, levelById, descById,
        )
        val density = resources.displayMetrics.density
        fun px(dp: Int) = (dp * density).toInt()
        // Landscape: the card on the left, its text beside it (readable
        // without scrolling past the picture).
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(px(20), px(16), px(20), px(8))
        }
        val screenH = resources.displayMetrics.heightPixels
        val artH = (screenH * 0.70f).toInt()
        root.addView(
            ImageView(this).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                adjustViewBounds = true
                setImageBitmap(cardArt.full(id))
            },
            LinearLayout.LayoutParams((artH * 200 / 290), artH),
        )
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(20), 0, 0, 0)
        }
        root.addView(
            android.widget.ScrollView(this).apply { addView(content) },
            LinearLayout.LayoutParams(0, artH, 1f),
        )
        fun line(text: String, sp: Float, bold: Boolean = false) {
            if (text.isBlank()) return
            content.addView(
                TextView(this).apply {
                    this.text = text
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
                    typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                    setPadding(0, px(6), 0, 0)
                },
            )
        }
        val monster = typeById[id].let { it != "Spell" && it != "Trap" }
        line(info.name, 22f, bold = true)
        line(info.typeLabel, 17f)
        line(info.description, 17f)
        if (monster) line(CollectionPresenter.statsLine(info.atk, info.def), 17f, bold = true)
        val usable = if (row.usableGames.isEmpty()) "Ningún juego conocido" else row.usableGames.joinToString(", ")
        val unavailable = if (!row.availableHere) " · No disponible en ${Games.label(game)}" else ""
        line("Poseídas: ${row.copies}$unavailable · Disponible en: $usable", 14f)
        AlertDialog.Builder(this)
            .setView(root)
            .setPositiveButton("Cerrar", null)
            .show()
    }

    /**
     * Full-frame host that pages the grid on clear horizontal drags while
     * taps keep reaching the cells (intercept only past touch slop with
     * |dx|>|dy| - the child click is then cancelled, so swipes never
     * select a card).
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

    companion object {
        const val EXTRA_GAME = "game"

        fun start(context: android.content.Context, game: String) {
            context.startActivity(
                Intent(context, CollectionActivity::class.java).putExtra(EXTRA_GAME, game),
            )
        }
    }
}

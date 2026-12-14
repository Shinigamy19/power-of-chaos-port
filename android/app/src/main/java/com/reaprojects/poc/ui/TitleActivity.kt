package com.reaprojects.poc.ui


import com.reaprojects.poc.data.GameText.tr
import com.reaprojects.poc.data.Match
import com.reaprojects.poc.engine.NativeEngine
import com.reaprojects.poc.data.PackRepository
import com.reaprojects.poc.audio.SoundBank
import com.reaprojects.poc.audio.AudioDirector
import java.io.File
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.CheckBox
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import kotlin.math.roundToInt

/**
 * Per-game TITLE/MENU screen (S11.1/T11b, art fidelity T12, duel
 * submenu T14): the original chrome art from the content bundle
 * (fullscreen landscape) with the five original menu entries.
 * Navigation mapping lives in [TitlePresenter] (JVM-tested); this class
 * renders and wires it.
 *
 * Chrome art used per game (verified against the bundle title folders):
 * - background: yugi `title/title2e.bmp` (the full English title screen:
 *   background + logo baked in, per title.txt "jump" entry), kaiba
 *   `title/title_e.bmp`, joey `title/title_1_e.bmp` (all 800x600 24bpp,
 *   stretched to fill - documented simplification of the original 4:3
 *   fullscreen).
 * - logo overlay (top-center, layered over the background), drawn ONLY
 *   where the pack's background art carries no painted name (user rule
 *   "no duplicar el logo", [TitlePresenter.titleLogoOverlay]): kaiba
 *   `title/titlelogo_e.png` (RGBA alpha) - its `title_e` background has
 *   no name at all; joey's `title_1_e` bakes the whole "POWER OF CHAOS /
 *   JOEY THE PASSION" sign (user capture, confirmed on the background)
 *   and yugi's `title2g` bakes its own, so those two packs draw NO
 *   overlay (previously joey doubled its name: painted sign plus the
 *   green-keyed `title/joey_logo.bmp` through [ChromeArt.loadColorKey]).
 *   The overlay's size and placement are unchanged.
 * - menu (T12): ONE original block image `title/menu_s_ani0` with all
 *   five Spanish labels baked in (yugi/kaiba 347x240, joey 400x250;
 *   `menu_e_ani0` as pack fallback) stretched onto the background's
 *   baked square with [TitlePresenter.canvasRect] - the SAME per-axis
 *   transform the background's `FIT_XY` uses, so the block fills its
 *   whole title.txt rect (the square `title_e` bakes at 227,330 +
 *   347x240) on every aspect (user report: "adapta el menu a que use
 *   todo el cuadrado"); the original ships no per-entry art, so each
 *   entry owns a transparent
 *   hit row over the block sized by [TitlePresenter.rowFor] (measured
 *   text bands), keeping `contentDescription = entry.label` for
 *   accessibility/uiautomator. Press shows the `ani1` glow frame as an
 *   OVERLAY at [TitlePresenter.menuGlowRect] (T16: yugi's/kaiba's
 *   `ani1` frames are smaller than the block and anchored by title.txt
 *   â€” swapping the whole image letterboxed them over the block, the
 *   click artifact the user reported; joey's frame is full-size). When
 *   no block resolves, the previous styled text-button column is kept
 *   as fallback.
 * - background animations (S11.1, user report "pone las animaciones en
 *   el background como el original"): [TitleMenuView] draws kaiba's
 *   eleven `ti_ef_*` effect families (CP932 `title.txt` anchors, packed
 *   frame counts, see [TitlePresenter.titleEffects]) over the background
 *   and under the logo/menu, cycling each family's frames at
 *   [TITLE_EFFECT_FPS]; yugi and joey ship no `ti_ef_*` files and get no
 *   layer. The layer is attached between the background and the logo in
 *   [buildUi].
 * - duel submenu (T14): clicking MODO DUELO does NOT jump to the RPS â€”
 *   the original opens its duel-mode submenu, so the block swaps in
 *   place to `title/menu_s_duel` (yugi/kaiba) or `title/menu_s_d_ani0`
 *   (joey â€” its rest frame, no `_duel` file) with the same
 *   whole-square placement mechanics (see [placeBlock]). Its rows carry `contentDescription =
 *   DuelEntry.label`; press swaps in the `menu_s_d_ani1` glow, placed
 *   over the rest art at [TitlePresenter.duelGlowRect] (yugi/kaiba
 *   glow frames are SMALLER overlays per title.txt anchors; joey's are
 *   full frames). "Duelo Individual" fires the unchanged RPS intent;
 *   Torneo / Modo RepeticiÃ³n / Tutorial / Duelo LAN show the honest
 *   "PrÃ³ximamente" dialog ([TitlePresenter.soonMessage] names the
 *   missing engine-scope feature: tournament ladder, replay recording,
 *   scripted tutorial, LAN play). The system back (gesture or
 *   KEYCODE_BACK) inside the submenu returns to the main block; no
 *   painted "AtrÃ¡s" affordance exists in the three submenu arts, so
 *   back-gesture only (documented in the presenter's back contract).
 *   Joey's baked copper "Rango del Duelista" plate is a rank display
 *   (not a row) and gets no hit slice.
 *
 * Layout note (T15/L38, revised by the whole-square rule): the block is
 * ANCHORED at its original title.txt coords - [TitlePresenter.blockOrigin]
 * / [TitlePresenter.duelBlockOrigin], the block's true top-left on the
 * 800x600 canvas - and mapped PER-AXIS onto the view through
 * [TitlePresenter.canvasRect] (x*viewW/800, y*viewH/600, size the same
 * way): the exact transform the fullscreen background's FIT_XY applies,
 * so the block covers the background's baked square edge to edge on
 * EVERY aspect (user report "adapta el menu a que use todo el cuadrado";
 * kaiba's `title_e` bakes the empty square at exactly 227,330 + 347x240
 * - measured dense-blue interior 229..571 x 333..565 - and
 * `menu_s_ani0` IS that rect). The previous T15 placement preserved the
 * block's aspect and capped it to the height budget from the anchor to
 * the screen bottom: on 16:9 that shrank the block OUT of the square
 * (the reported narrow panel beside the empty square), and it was
 * computed from `displayMetrics` instead of the view it is drawn in, so
 * a window that differs from the display pushed it further off the
 * square. The mapping now runs in VIEW space (re-measured by the layout
 * listener in [buildUi]; `displayMetrics` only before the first layout).
 * The block stays in the LOWER half (y 320-343), below the logo
 * ("título arriba y menú abajo", the user's report against the original
 * screenshots) - the T15 centered-column fix still holds because the
 * anchor itself does not move. Row fractions, glow mechanics and
 * contentDescription are unchanged. The styled text-button FALLBACK
 * column is anchored at the same origin (clamped up only when it would
 * fall off the view bottom; the fallback never triggers with the real
 * bundles, which always ship `menu_s_ani0`).
 *
 * "Duelo Individual" goes through the RPS flow (S11.6) with the
 * persisted options (Opciones: AI difficulty 1..9, Joey-only Full
 * Deck, master mute note wired to the same `poc_audio` key the duel
 * screen uses).
 */
class TitleActivity : PortActivity() {

    private lateinit var game: String
    private lateinit var presenter: TitlePresenter
    private lateinit var options: GameOptions
    private lateinit var chrome: ChromeArt

    /** Holds whichever block is visible (main menu or duel submenu). */
    private lateinit var stage: android.widget.FrameLayout

    /** View size the current stage was placed for (whole-square mapping). */
    private var renderedWidth = 0
    private var renderedHeight = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        game = intent.getStringExtra(EXTRA_GAME) ?: "yugi"
        presenter = TitlePresenter(game)
        options = gameOptions()
        chrome = ChromeArt(
            listOfNotNull(getExternalFilesDir(null), filesDir).map { File(it, game) },
            Games.chromeDir(game),
        )
        buildUi()
    }

    // ----------------------------------------------------------- layout

    private var music: AudioDirector? = null

    override fun onResume() {
        super.onResume()
        Match.clear()  // back on the title: any unfinished match is over
        val director = AudioDirector(SoundBank(File(PackRepository(listOfNotNull(getExternalFilesDir(null), filesDir), NativeEngine).packDir(game), "audio/$game"), game))
        director.setMuted(getSharedPreferences(DuelActivity.PREFS_AUDIO, MODE_PRIVATE).getBoolean(DuelActivity.KEY_MUTED, false))
        director.onTitle()
        music = director
    }

    override fun onPause() {
        music?.releaseSoon()
        music = null
        super.onPause()
    }

    private fun buildUi() {
        val root = FrameLayout(this)

        // Background: the original fullscreen title art (stretched).
        val background = chrome.load(TITLE_BACKGROUND[game] ?: "")
        root.addView(ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            if (background != null) {
                setImageBitmap(background)
            } else {
                setBackgroundColor(0xFF1A1410.toInt())
            }
        })

        // Background animations (S11.1): kaiba's ti_ef_* effect families
        // cycling over the background, UNDER the logo and the menu; the
        // view attaches only for packs that ship them (kaiba only).
        if (presenter.titleEffects().isNotEmpty()) {
            root.addView(
                TitleMenuView(this, presenter, chrome),
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT,
                ),
            )
        }

        // Logo overlay (top-center) layered over the background, drawn
        // ONLY where the background carries no painted name (user rule
        // "no duplicar el logo" - see [TitlePresenter.titleLogoOverlay]):
        // kaiba has none painted, joey/yugi bake theirs. It no longer
        // pushes a centered column: the block anchors at its own
        // title.txt origin below it (T15).
        val logoPath = presenter.titleLogoOverlay()
        val logo = logoPath?.let { chrome.loadColorKey(it) }
        if (logo != null) {
            root.addView(ImageView(this).apply {
                layoutParams = FrameLayout.LayoutParams(
                    dp(320),
                    dp(180),
                    Gravity.TOP or Gravity.CENTER_HORIZONTAL,
                ).apply { topMargin = dp(8) }
                scaleType = ImageView.ScaleType.FIT_CENTER
                setImageBitmap(logo)
            })
        }

        // Block stage: main menu or duel submenu (T14), swapped in
        // place; ANCHORED at the block's title.txt origin (T15) instead
        // of the T12 centered column â€” see [anchorStage].
        stage = android.widget.FrameLayout(this)
        root.addView(
            stage,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
            ),
        )
        // The stage is first built against the display metrics; the layout
        // listener below re-places it if the view actually lays out to a
        // different size (whole-square placement runs in VIEW space).
        val metrics = resources.displayMetrics
        renderedWidth = metrics.widthPixels
        renderedHeight = metrics.heightPixels
        renderStage()
        setContentView(root)
        // Re-place the block whenever the laid-out size differs from the
        // one the current stage was built for, so the block always shares
        // the background's FIT_XY mapping - even when the window is not
        // the full display (the reported right-edge panel).
        root.addOnLayoutChangeListener { _, l, t, r, b, _, _, _, _ ->
            val w = r - l
            val h = b - t
            if (w > 0 && h > 0 && (w != renderedWidth || h != renderedHeight)) {
                renderedWidth = w
                renderedHeight = h
                renderStage()
            }
        }
    }

    /**
     * (Re)builds the visible block: the duel submenu when
     * [TitlePresenter.submenuOpen], else the main menu block (or the
     * styled fallback columns when a pack ships no block art â€” see the
     * class doc).
     */
    private fun renderStage() {
        stage.removeAllViews()
        if (presenter.submenuOpen) {
            val block = presenter.duelBlock().firstNotNullOfOrNull { chrome.load(it) }
            val origin = presenter.duelBlockOrigin()
            if (block != null) {
                val placement = placeBlock(block, origin)
                stage.addView(duelBlockView(block, placement))
                anchorStage(placement)
            } else {
                for (entry in presenter.duelEntries) {
                    stage.addView(duelMenuView(entry))
                }
                anchorStage(fallbackPlacement(origin))
            }
        } else {
            val block = presenter.menuBlock().firstNotNullOfOrNull { chrome.load(it) }
            val origin = presenter.blockOrigin()
            if (block != null) {
                val placement = placeBlock(block, origin)
                stage.addView(blockView(block, placement))
                anchorStage(placement)
            } else {
                for (entry in presenter.entries) {
                    stage.addView(menuView(entry))
                }
                anchorStage(fallbackPlacement(origin))
            }
        }
    }

    /**
     * The original menu block: one container sized to the background's
     * baked square (whole-square placement, see [placeBlock]) holding the
     * art stretched with it, plus one transparent hit row per entry
     * (fractions measured from the art's own text bands - see
     * [TitlePresenter]). While a row is pressed the `ani1` glow frame
     * shows as an OVERLAY at [TitlePresenter.menuGlowRect] (T16 - the
     * same mechanism as the duel submenu: yugi's/kaiba's glow frames
     * are smaller overlays anchored by title.txt, joey's is a
     * full-frame replacement); releasing hides it and fires the row's
     * click. The pre-T16 full-image swap replaced the whole block with
     * the smaller glow frame (letterboxed and re-centered) - the click
     * artifact the user reported in all three games.
     */
    private fun blockView(art: Bitmap, placement: BlockPlacement): android.view.View {
        val glow = presenter.menuBlockPressed().firstNotNullOfOrNull { chrome.load(it) }
        val (width, height) = placement.width to placement.height

        val image = ImageView(this).apply {
            // FIT_XY: the container IS the background's square rect, so
            // the art stretches with the square exactly like the
            // background does (whole-square rule).
            scaleType = ImageView.ScaleType.FIT_XY
            setImageBitmap(art)
        }
        val container = FrameLayout(this).apply {
            // Kaiba's glow frame bleeds 3 frame px past the block edges
            // (title.txt 224350 vs 227330 - same in the original).
            clipChildren = false
            layoutParams = FrameLayout.LayoutParams(width, height)
            addView(
                image,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT,
                ),
            )
        }

        for (entry in presenter.entries) {
            val row = presenter.rowFor(entry)
            val topPx = (row.top * height).roundToInt()
            val bottomPx = (row.bottom * height).roundToInt()
            // T18: only THIS row's band of the glow frame, so pressing one
            // entry no longer lights all five (the reported bug).
            val rowGlow = glow?.let { glowBitmap ->
                addRowGlow(
                    container, glowBitmap, presenter.menuGlowSlice(entry),
                    presenter.menuGlowRect(), width, height,
                )
            }
            container.addView(
                rowView(entry, rowGlow),
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    bottomPx - topPx,
                    Gravity.TOP,
                ).apply { topMargin = topPx },
            )
        }
        return container
    }

    /**
     * The duel-submenu block (T14): same whole-square container as the
     * main block (see [placeBlock]), rows from
     * [TitlePresenter.duelRowFor], and the `d_ani1` glow frame as an
     * OVERLAY positioned by [TitlePresenter.duelGlowRect] (yugi's
     * and kaiba's glow frames are smaller than the rest block per the
     * title.txt anchors; joey's rect covers the whole block, i.e. a
     * full replacement). A press shows the overlay, release restores
     * and fires the row's click.
     */
    private fun duelBlockView(art: Bitmap, placement: BlockPlacement): android.view.View {
        val glow = presenter.duelBlockPressed().firstNotNullOfOrNull { chrome.load(it) }
        val (width, height) = placement.width to placement.height

        val image = ImageView(this).apply {
            // FIT_XY: stretched with the background's square, like the
            // main block (whole-square rule).
            scaleType = ImageView.ScaleType.FIT_XY
            setImageBitmap(art)
        }
        val container = FrameLayout(this).apply {
            // Kaiba's glow frame bleeds 3 frame px past the block edges
            // (title.txt 224350 vs 227330 - same in the original).
            clipChildren = false
            layoutParams = FrameLayout.LayoutParams(width, height)
            addView(
                image,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT,
                ),
            )
        }

        for (entry in presenter.duelEntries) {
            val row = presenter.duelRowFor(entry)
            val topPx = (row.top * height).roundToInt()
            val bottomPx = (row.bottom * height).roundToInt()
            val rowGlow = glow?.let { glowBitmap ->
                addRowGlow(
                    container, glowBitmap, presenter.duelGlowSlice(entry),
                    presenter.duelGlowRect(), width, height,
                )
            }
            container.addView(
                duelRowView(entry, rowGlow),
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    bottomPx - topPx,
                    Gravity.TOP,
                ).apply { topMargin = topPx },
            )
        }
        return container
    }

    /** Pixel rect of a block on the fullscreen-stretched title canvas. */
    private data class BlockPlacement(val left: Int, val top: Int, val width: Int, val height: Int)

    /**
     * T18: invisible press-glow overlay for ONE menu row â€” the [slice] of
     * [glowBitmap] that belongs to that row, cropped out of the frame and
     * placed at its [rect] slot (a negative left margin is how kaiba's
     * 3px overhang renders outside the block, like the original). The
     * crop is what keeps a press from lighting every row: the packed
     * `ani1` frames paint all five bands at once.
     */
    private fun addRowGlow(
        container: FrameLayout,
        glowBitmap: Bitmap,
        slice: TitlePresenter.GlowSlice,
        rect: DuelGlowRect,
        width: Int,
        height: Int,
    ): android.view.View? {
        val srcH = glowBitmap.height
        val sy0 = (slice.source.top * srcH).toInt().coerceIn(0, srcH - 1)
        val sy1 = (slice.source.bottom * srcH).roundToInt().coerceIn(sy0 + 1, srcH)
        val glowH = ((slice.destination.bottom - slice.destination.top) * height).roundToInt()
        if (glowH <= 0) return null
        val crop = Bitmap.createBitmap(glowBitmap, 0, sy0, glowBitmap.width, sy1 - sy0)
        val left = (rect.left * width).roundToInt()
        val glowW = ((rect.right - rect.left) * width).roundToInt()
        val top = (slice.destination.top * height).roundToInt()
        return ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            setImageBitmap(crop)
            visibility = android.view.View.INVISIBLE
        }.also {
            container.addView(
                it,
                FrameLayout.LayoutParams(glowW, glowH, Gravity.TOP or Gravity.START).apply {
                    leftMargin = left
                    topMargin = top
                },
            )
        }
    }

    /**
     * Whole-square placement (user report "adapta el menu a que use todo
     * el cuadrado"), shared by the main block and the duel submenu: the
     * block's title.txt origin AND native size are mapped PER-AXIS onto
     * the current view through [TitlePresenter.canvasRect] - the exact
     * transform the fullscreen background's FIT_XY applies - so the block
     * covers the background's baked square edge to edge on every aspect
     * (kaiba `title_e`'s square == `menu_s_ani0`'s 347x240 rect ==
     * title.txt `227330`). The pre-fix T15 math (aspect preserved + a
     * height cap + `displayMetrics`) shrank the block OUT of that square
     * on 16:9 - the reported narrow panel beside the empty square - and
     * could place it off the square whenever the window was not the
     * display. [renderedWidth]/[renderedHeight] hold the size the stage
     * is placed for (display metrics until the first layout, then the
     * view itself - see [buildUi]).
     */
    private fun placeBlock(art: Bitmap, origin: Games.BlockOrigin): BlockPlacement {
        val rect = presenter.canvasRect(
            origin.x, origin.y, art.width, art.height, renderedWidth, renderedHeight,
        )
        return BlockPlacement(
            rect.left.roundToInt(),
            rect.top.roundToInt(),
            rect.width.roundToInt(),
            rect.height.roundToInt(),
        )
    }

    /**
     * T15 fallback placement (no block art resolves): the styled text
     * column is anchored at the SAME title.txt origin, so it also sits
     * below the logo; clamped up only when the column would fall off
     * the screen bottom (never triggers with the real bundles, which
     * always ship `menu_s_ani0`).
     */
    private fun fallbackPlacement(origin: Games.BlockOrigin): BlockPlacement {
        // Styled buttons: dp(240) wide + dp(10) side margins, dp(60)
        // tall + dp(4) top/bottom margins (see menuView/duelMenuView).
        // Left/top use the SAME view-space canvas mapping as the block.
        val rows = if (presenter.submenuOpen) presenter.duelEntries.size else presenter.entries.size
        val columnH = rows * dp(68)
        val top = (origin.y * renderedHeight / 600f).roundToInt()
            .coerceAtMost(renderedHeight - columnH - dp(12))
            .coerceAtLeast(0)
        val left = (origin.x * renderedWidth / 800f).roundToInt()
        return BlockPlacement(left, top, dp(260), columnH)
    }

    /** Moves [stage] to the block's title.txt anchor (T15). */
    private fun anchorStage(placement: BlockPlacement) {
        val lp = stage.layoutParams as FrameLayout.LayoutParams
        lp.leftMargin = placement.left
        lp.topMargin = placement.top
        stage.layoutParams = lp
    }

    /**
     * Invisible hit target of one menu entry: the text label lives in
     * the block art itself, so the label travels as `contentDescription`
     * (accessibility + uiautomator taps by description, verified in T11b
     * device runs). Press toggles the `ani1` glow overlay (T16, same
     * mechanism as [duelRowView]); release hides it and fires the click.
     */
    @Suppress("ClickableViewAccessibility") // click goes through setOnClickListener
    private fun rowView(
        entry: TitleEntry,
        glowView: android.view.View?,
    ): android.view.View {
        val onClick = android.view.View.OnClickListener { onEntry(entry) }
        return android.view.View(this).apply {
            contentDescription = entry.label
            isClickable = true
            isFocusable = true
            setOnClickListener(onClick)
            if (glowView != null) {
                setOnTouchListener { _, event ->
                    when (event.actionMasked) {
                        android.view.MotionEvent.ACTION_DOWN -> {
                            music?.ui("cursor")
                            glowView.visibility = android.view.View.VISIBLE
                        }
                        android.view.MotionEvent.ACTION_UP,
                        android.view.MotionEvent.ACTION_CANCEL,
                        -> glowView.visibility = android.view.View.INVISIBLE
                    }
                    // false: the view itself keeps the gesture, so the
                    // click listener still fires on ACTION_UP.
                    false
                }
            }
        }
    }

    /**
     * Invisible hit target of one duel-submenu row (T14): label as
     * `contentDescription`; press toggles the `d_ani1` glow overlay
     * (INVISIBLE <-> VISIBLE), release restores it and fires the click.
     */
    @Suppress("ClickableViewAccessibility") // click goes through setOnClickListener
    private fun duelRowView(
        entry: DuelEntry,
        glowView: android.view.View?,
    ): android.view.View {
        val onClick = android.view.View.OnClickListener { onDuelEntry(entry) }
        return android.view.View(this).apply {
            contentDescription = entry.label
            isClickable = true
            isFocusable = true
            setOnClickListener(onClick)
            if (glowView != null) {
                setOnTouchListener { _, event ->
                    when (event.actionMasked) {
                        android.view.MotionEvent.ACTION_DOWN -> {
                            music?.ui("cursor")
                            glowView.visibility = android.view.View.VISIBLE
                        }
                        android.view.MotionEvent.ACTION_UP,
                        android.view.MotionEvent.ACTION_CANCEL,
                        -> glowView.visibility = android.view.View.INVISIBLE
                    }
                    // false: the view itself keeps the gesture, so the
                    // click listener still fires on ACTION_UP.
                    false
                }
            }
        }
    }

    /** Styled text-button column: fallback when no block art resolves. */
    private fun menuView(entry: TitleEntry): android.view.View {
        return Button(this).apply {
            text = entry.label
            textSize = 18f
            minHeight = dp(56)
            layoutParams = LinearLayout.LayoutParams(dp(240), dp(60)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                setMargins(dp(10), dp(4), dp(10), dp(4))
            }
            setOnClickListener(android.view.View.OnClickListener { onEntry(entry) })
        }
    }

    /** Styled fallback column of the duel submenu (no block art). */
    private fun duelMenuView(entry: DuelEntry): android.view.View {
        return Button(this).apply {
            text = entry.label
            textSize = 18f
            minHeight = dp(56)
            layoutParams = LinearLayout.LayoutParams(dp(240), dp(60)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                setMargins(dp(10), dp(4), dp(10), dp(4))
            }
            setOnClickListener(android.view.View.OnClickListener { onDuelEntry(entry) })
        }
    }

    // ------------------------------------------------------- navigation

    private fun onEntry(entry: TitleEntry) {
        val launch = options.launchFor(game)
        val chosen = presenter.targetFor(entry)
        // title_screen.gd: Exit asks for return.wav, every other entry decide.wav.
        music?.ui(if (chosen == TitleTarget.Exit) "return" else "decide")
        when (val target = chosen) {
            is TitleTarget.OpenDuelSubmenu -> {
                presenter.openDuelSubmenu()
                renderStage()
            }
            is TitleTarget.StartRps ->
                StartActivity.start(this, target.game, launch.aiLevel, launch.fullDeck)
            is TitleTarget.DeckEditor -> DeckEditorActivity.start(this, target.game)
            is TitleTarget.Collection -> CollectionActivity.start(this, target.game)
            // S11.1/T82: the original's OPTIONS screen with its own chrome
            // (`title/op_s_*`) replaces the AlertDialog gap.
            is TitleTarget.Options -> OptionsActivity.start(this, target.game)
            is TitleTarget.ComingSoon ->
                error("$target no sale del menÃº principal")
            is TitleTarget.OpenLanLobby ->
                error("Duelo LAN sale del submenÃº de duelo, no del menÃº principal")
            is TitleTarget.OpenReplay ->
                error("Replay sale del submen\u00fa de duelo, no del men\u00fa principal")
            is TitleTarget.OpenTutorial ->
                error("Tutorial sale del submen\u00fa de duelo, no del men\u00fa principal")
            TitleTarget.Exit -> finish()
        }
    }

    /**
     * Duel-submenu row click (T14): Duelo Individual now opens the
     * pre-duel speech (T25/S12.3 - the original's bust-up scene) which
     * itself hands off to the unchanged RPS intent; the unbuilt modes
     * show the honest "PrÃ³ximamente" dialog naming the missing feature.
     */
    private fun onDuelEntry(entry: DuelEntry) {
        val launch = options.launchFor(game)
        music?.ui(if (presenter.duelTargetFor(entry) is TitleTarget.ComingSoon) "unable" else "decide")
        when (val target = presenter.duelTargetFor(entry)) {
            is TitleTarget.StartRps -> {
                if (target.tournament) Match.start(target.game)
                StartActivity.start(this, target.game, launch.aiLevel, launch.fullDeck)
            }
            is TitleTarget.OpenLanLobby -> LanLobbyActivity.start(this, target.game)
            is TitleTarget.OpenReplay -> ReplayActivity.start(this, target.game)
            is TitleTarget.OpenTutorial -> TutorialActivity.start(this, target.game)
            is TitleTarget.ComingSoon -> showComingSoonDialog(entry)
            else -> error("$target no sale del submenÃº de duelo")
        }
    }

    /** System back (gesture or button): close the submenu first (T14). */
    override fun onKeyDown(keyCode: Int, event: android.view.KeyEvent?): Boolean {
        if (keyCode == android.view.KeyEvent.KEYCODE_BACK && presenter.onBack()) {
            renderStage()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    /**
     * Honest "PrÃ³ximamente" dialog (T14) for the modes that are engine
     * scope not yet built: the body names the exact missing feature
     * (see [TitlePresenter.soonMessage]) instead of dead navigation.
     */
    private fun showComingSoonDialog(entry: DuelEntry) {
        AlertDialog.Builder(this)
            .setTitle(tr("Próximamente"))
            .setMessage(presenter.soonMessage(entry))
            .setPositiveButton(tr("Cerrar"), null)
            .showThemed(this, game)
    }

    // -------------------------------------------------------- Opciones

    /**
     * Opciones dialog (S11.1): the original Joey-only "Full Deck" toggle and the master
     * mute note wired to the SAME `poc_audio`/`muted` key the duel screen
     * persists (S7/T7).
     */
    private fun showOptionsDialog() {
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(12), dp(24), dp(12))
        }

        // S10 "Full Deck": the original option exists for Joey only.
        if (game == "joey") {
            content.addView(CheckBox(this).apply {
                text = tr("Full Deck (cartas de los 3 juegos)")
                textSize = 14f
                isChecked = options.fullDeck()
                setOnCheckedChangeListener { _, checked -> options.setFullDeck(checked) }
            })
        }

        // Master mute note: same persisted key the duel screen toggles.
        val audioPrefs = getSharedPreferences(DuelActivity.PREFS_AUDIO, MODE_PRIVATE)
        content.addView(CheckBox(this).apply {
            text = tr("Silenciar sonido (aplica en los duelos)")
            textSize = 14f
            isChecked = audioPrefs.getBoolean(DuelActivity.KEY_MUTED, false)
            setOnCheckedChangeListener { _, checked ->
                audioPrefs.edit().putBoolean(DuelActivity.KEY_MUTED, checked).apply()
            }
        })

        AlertDialog.Builder(this)
            .setTitle(tr("Opciones"))
            .setView(content)
            .setPositiveButton(tr("Cerrar"), null)
            .showThemed(this, game)
    }

    // ------------------------------------------------------------- misc

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        const val EXTRA_GAME = "game"

        fun start(context: Context, game: String) {
            context.startActivity(
                Intent(context, TitleActivity::class.java).putExtra(EXTRA_GAME, game),
            )
        }

        /** Fullscreen title backgrounds, relative to chrome/<y|k|j>/ (see the class doc). */
        // T37 (S13.6): DuelActivity reuses the same wall for the duel-end reveal.
        // Yugi draws the RETAIL picture (`title2g`, byte-identical to `title2f`),
        // not `title2e`, the Shonen Jump promo edition that adds a "SHONEN JUMP'S"
        // caption. Measured against the installed original through the GDI hook:
        // the logo strip matches title2g exactly and title2e by ~21% (parity L161).
        val TITLE_BACKGROUND = mapOf(
            "yugi" to "title/title2g",
            "kaiba" to "title/title_e",
            "joey" to "title/title_1_e",
        )

        // The logo overlay moved to [TitlePresenter.titleLogoOverlay]
        // (the "no duplicar el logo" rule is per pack and JVM-tested).
    }
}

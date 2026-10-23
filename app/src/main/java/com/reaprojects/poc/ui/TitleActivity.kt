package com.reaprojects.poc.ui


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
 * - logo overlay (top-center, layered over the background): kaiba
 *   `title/titlelogo_e.png` (RGBA alpha) and joey `title/joey_logo.bmp`
 *   (24bpp green-screen, `#00FF00` keyed out through
 *   [ChromeArt.loadColorKey]); yugi needs no overlay because its logo is
 *   already part of `title2e.bmp`.
 * - menu (T12): ONE original block image `title/menu_s_ani0` with all
 *   five Spanish labels baked in (yugi/kaiba 347x240, joey 400x250;
 *   `menu_e_ani0` as pack fallback) rendered at NATIVE aspect - the
 *   original ships no per-entry art, so each entry owns a transparent
 *   hit row over the block sized by [TitlePresenter.rowFor] (measured
 *   text bands), keeping `contentDescription = entry.label` for
 *   accessibility/uiautomator. Press shows the `ani1` glow frame. When
 *   no block resolves, the previous styled text-button column is kept
 *   as fallback.
 * - duel submenu (T14): clicking MODO DUELO does NOT jump to the RPS —
 *   the original opens its duel-mode submenu, so the block swaps in
 *   place to `title/menu_s_duel` (yugi/kaiba) or `title/menu_s_d_ani0`
 *   (joey — its rest frame, no `_duel` file) with the same
 *   placement/aspect mechanics. Its rows carry `contentDescription =
 *   DuelEntry.label`; press swaps in the `menu_s_d_ani1` glow, placed
 *   over the rest art at [TitlePresenter.duelGlowRect] (yugi/kaiba
 *   glow frames are SMALLER overlays per title.txt anchors; joey's are
 *   full frames). "Duelo Individual" fires the unchanged RPS intent;
 *   Torneo / Modo Repetición / Tutorial / Duelo LAN show the honest
 *   "Próximamente" dialog ([TitlePresenter.soonMessage] names the
 *   missing engine-scope feature: tournament ladder, replay recording,
 *   scripted tutorial, LAN play). The system back (gesture or
 *   KEYCODE_BACK) inside the submenu returns to the main block; no
 *   painted "Atrás" affordance exists in the three submenu arts, so
 *   back-gesture only (documented in the presenter's back contract).
 *   Joey's baked copper "Rango del Duelista" plate is a rank display
 *   (not a row) and gets no hit slice.
 *
 * Layout note (L38 aspect policy): the title screen has no per-axis
 * container transform (only the background is FIT_XY), so aspect-lock
 * = the block container is sized to the bitmap's native ratio and the
 * row views are laid out inside it; no counter-scale is needed. The
 * block keeps the ORIGINAL horizontal proportion of the 800x600 canvas
 * (347/800, 400/800), capped to the height budget left under the logo
 * so the centered column never clips on 16:9 screens.
 *
 * "Duelo Individual" goes through the RPS flow (S11.6) with the
 * persisted options (Opciones: AI difficulty 1..9, Joey-only Full
 * Deck, master mute note wired to the same `poc_audio` key the duel
 * screen uses).
 */
class TitleActivity : Activity() {

    private lateinit var game: String
    private lateinit var presenter: TitlePresenter
    private lateinit var options: GameOptions
    private lateinit var chrome: ChromeArt

    /** dp height the logo overlay occupies in the column (0 when absent). */
    private var logoSpacePx = 0

    /** Holds whichever block is visible (main menu or duel submenu). */
    private lateinit var stage: android.widget.FrameLayout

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

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }

        // Logo overlay (top-center) layered over the background where it
        // is not already baked in (yugi has none).
        val logoPath = TITLE_LOGO[game]
        val logo = logoPath?.let { chrome.loadColorKey(it) }
        if (logo != null) {
            logoSpacePx = dp(180) + dp(8)
            column.addView(ImageView(this@TitleActivity).apply {
                layoutParams = LinearLayout.LayoutParams(dp(320), dp(180)).apply {
                    gravity = Gravity.CENTER_HORIZONTAL
                    topMargin = dp(8)
                }
                scaleType = ImageView.ScaleType.FIT_CENTER
                setImageBitmap(logo)
            })
        }

        // Block stage: main menu or duel submenu (T14), swapped in
        // place with the same placement/aspect mechanics.
        stage = android.widget.FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { gravity = Gravity.CENTER_HORIZONTAL }
        }
        column.addView(stage)
        renderStage()

        root.addView(
            column,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER,
            ),
        )
        setContentView(root)
    }

    /**
     * (Re)builds the visible block: the duel submenu when
     * [TitlePresenter.submenuOpen], else the main menu block (or the
     * styled fallback columns when a pack ships no block art — see the
     * class doc).
     */
    private fun renderStage() {
        stage.removeAllViews()
        if (presenter.submenuOpen) {
            val block = presenter.duelBlock().firstNotNullOfOrNull { chrome.load(it) }
            if (block != null) {
                stage.addView(duelBlockView(block))
            } else {
                for (entry in presenter.duelEntries) {
                    stage.addView(duelMenuView(entry))
                }
            }
        } else {
            val block = presenter.menuBlock().firstNotNullOfOrNull { chrome.load(it) }
            if (block != null) {
                stage.addView(blockView(block))
            } else {
                for (entry in presenter.entries) {
                    stage.addView(menuView(entry))
                }
            }
        }
    }

    /**
     * The original menu block: one bitmap-sized container at native
     * aspect holding the art plus one transparent hit row per entry
     * (fractions measured from the art's own text bands - see
     * [TitlePresenter]). While a row is pressed the container swaps to
     * the `ani1` glow frame of the same block; releasing restores the
     * static frame and fires the row's click.
     */
    private fun blockView(art: Bitmap): android.view.View {
        val glow = presenter.menuBlockPressed().firstNotNullOfOrNull { chrome.load(it) }
        val (width, height) = blockSize(art)

        val image = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setImageBitmap(art)
        }
        val container = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(width, height).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                setMargins(0, dp(6), 0, dp(6))
            }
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
            container.addView(
                rowView(entry, image, art, glow),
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
     * The duel-submenu block (T14): same native-aspect container, rows
     * from [TitlePresenter.duelRowFor], and the `d_ani1` glow frame as
     * an OVERLAY positioned by [TitlePresenter.duelGlowRect] (yugi's
     * and kaiba's glow frames are smaller than the rest block per the
     * title.txt anchors; joey's rect covers the whole block, i.e. a
     * full replacement). A press shows the overlay, release restores
     * and fires the row's click.
     */
    private fun duelBlockView(art: Bitmap): android.view.View {
        val glow = presenter.duelBlockPressed().firstNotNullOfOrNull { chrome.load(it) }
        val (width, height) = blockSize(art)

        val image = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setImageBitmap(art)
        }
        val container = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(width, height).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                setMargins(0, dp(6), 0, dp(6))
            }
            addView(
                image,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT,
                ),
            )
        }

        // Glow overlay at the title.txt-measured rect (INVISIBLE until press).
        val glowView = glow?.let { glowBitmap ->
            val rect = presenter.duelGlowRect()
            val left = (rect.left * width).roundToInt()
            val top = (rect.top * height).roundToInt()
            val glowW = ((rect.right - rect.left) * width).roundToInt()
            val glowH = ((rect.bottom - rect.top) * height).roundToInt()
            ImageView(this).apply {
                scaleType = ImageView.ScaleType.FIT_XY
                setImageBitmap(glowBitmap)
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

        for (entry in presenter.duelEntries) {
            val row = presenter.duelRowFor(entry)
            val topPx = (row.top * height).roundToInt()
            val bottomPx = (row.bottom * height).roundToInt()
            container.addView(
                duelRowView(entry, glowView),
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
     * Original horizontal proportion of the 800x600 canvas, native
     * aspect kept, capped to the height budget left in the column.
     * Shared by the main block and the duel submenu (T14 - same
     * placement mechanics per title.txt anchors).
     */
    private fun blockSize(art: Bitmap): Pair<Int, Int> {
        val dm = resources.displayMetrics
        var width = dm.widthPixels * art.width / 800f
        var height = width * art.height / art.width
        val budget = dm.heightPixels - logoSpacePx - dp(24)
        if (budget > 0 && height > budget) {
            height = budget.toFloat()
            width = height * art.width / art.height
        }
        return width.roundToInt() to height.roundToInt()
    }

    /**
     * Invisible hit target of one menu entry: the text label lives in
     * the block art itself, so the label travels as `contentDescription`
     * (accessibility + uiautomator taps by description, verified in T11b
     * device runs).
     */
    @Suppress("ClickableViewAccessibility") // click goes through setOnClickListener
    private fun rowView(
        entry: TitleEntry,
        image: ImageView,
        art: Bitmap,
        glow: Bitmap?,
    ): android.view.View {
        val onClick = android.view.View.OnClickListener { onEntry(entry) }
        return android.view.View(this).apply {
            contentDescription = entry.label
            isClickable = true
            isFocusable = true
            setOnClickListener(onClick)
            if (glow != null) {
                setOnTouchListener { _, event ->
                    when (event.actionMasked) {
                        android.view.MotionEvent.ACTION_DOWN -> image.setImageBitmap(glow)
                        android.view.MotionEvent.ACTION_UP,
                        android.view.MotionEvent.ACTION_CANCEL,
                        -> image.setImageBitmap(art)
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
                        android.view.MotionEvent.ACTION_DOWN ->
                            glowView.visibility = android.view.View.VISIBLE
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
        when (val target = presenter.targetFor(entry)) {
            is TitleTarget.OpenDuelSubmenu -> {
                presenter.openDuelSubmenu()
                renderStage()
            }
            is TitleTarget.StartRps ->
                RpsActivity.start(this, target.game, launch.aiLevel, launch.fullDeck)
            is TitleTarget.DeckEditor -> DeckEditorActivity.start(this, target.game)
            is TitleTarget.Collection -> CollectionActivity.start(this, target.game)
            is TitleTarget.Options -> showOptionsDialog()
            is TitleTarget.ComingSoon ->
                error("$target no sale del menú principal")
            TitleTarget.Exit -> finish()
        }
    }

    /**
     * Duel-submenu row click (T14): Duelo Individual fires the
     * unchanged RPS intent; the unbuilt modes show the honest
     * "Próximamente" dialog naming the missing feature.
     */
    private fun onDuelEntry(entry: DuelEntry) {
        val launch = options.launchFor(game)
        when (val target = presenter.duelTargetFor(entry)) {
            is TitleTarget.StartRps ->
                RpsActivity.start(this, target.game, launch.aiLevel, launch.fullDeck)
            is TitleTarget.ComingSoon -> showComingSoonDialog(entry)
            else -> error("$target no sale del submenú de duelo")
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
     * Honest "Próximamente" dialog (T14) for the modes that are engine
     * scope not yet built: the body names the exact missing feature
     * (see [TitlePresenter.soonMessage]) instead of dead navigation.
     */
    private fun showComingSoonDialog(entry: DuelEntry) {
        AlertDialog.Builder(this)
            .setTitle("Próximamente")
            .setMessage(presenter.soonMessage(entry))
            .setPositiveButton("Cerrar", null)
            .show()
    }

    // -------------------------------------------------------- Opciones

    /**
     * Opciones dialog (S11.1): AI difficulty SeekBar 1..9 persisted per
     * game, the original Joey-only "Full Deck" toggle and the master
     * mute note wired to the SAME `poc_audio`/`muted` key the duel screen
     * persists (S7/T7).
     */
    private fun showOptionsDialog() {
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(12), dp(24), dp(12))
        }

        val levelLabel = TextView(this).apply {
            text = "Dificultad IA: ${options.level(game)}"
            textSize = 16f
            gravity = Gravity.CENTER
        }
        content.addView(levelLabel)
        content.addView(SeekBar(this).apply {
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

        // S10 "Full Deck": the original option exists for Joey only.
        if (game == "joey") {
            content.addView(CheckBox(this).apply {
                text = "Full Deck (cartas de los 3 juegos)"
                textSize = 14f
                isChecked = options.fullDeck()
                setOnCheckedChangeListener { _, checked -> options.setFullDeck(checked) }
            })
        }

        // Master mute note: same persisted key the duel screen toggles.
        val audioPrefs = getSharedPreferences(DuelActivity.PREFS_AUDIO, MODE_PRIVATE)
        content.addView(CheckBox(this).apply {
            text = "Silenciar sonido (aplica en los duelos)"
            textSize = 14f
            isChecked = audioPrefs.getBoolean(DuelActivity.KEY_MUTED, false)
            setOnCheckedChangeListener { _, checked ->
                audioPrefs.edit().putBoolean(DuelActivity.KEY_MUTED, checked).apply()
            }
        })

        AlertDialog.Builder(this)
            .setTitle("Opciones")
            .setView(content)
            .setPositiveButton("Cerrar", null)
            .show()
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
        private val TITLE_BACKGROUND = mapOf(
            "yugi" to "title/title2e",
            "kaiba" to "title/title_e",
            "joey" to "title/title_1_e",
        )

        /** Logo overlays; yugi is absent (baked into its background). */
        private val TITLE_LOGO = mapOf(
            "kaiba" to "title/titlelogo_e",
            "joey" to "title/joey_logo",
        )
    }
}

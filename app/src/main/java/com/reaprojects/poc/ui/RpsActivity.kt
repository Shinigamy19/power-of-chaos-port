package com.reaprojects.poc.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import java.io.File
import java.util.Random

/**
 * Rock-paper-scissors first-player screen (S11.6/T11b, rebuilt in T19).
 *
 * Composed in the virtual 800x600 frame under the L38 full-bleed per-axis
 * transform, like the card list and the duel, so it can no longer clip:
 * the pre-T19 screen was a centred vertical LinearLayout (header + 3x170dp
 * hands + banner + result + button) that overflowed and cut the hand art
 * on real device sizes.
 *
 * Chrome art (all under `chrome/<y|k|j>/janken/`, sizes from the BMP
 * headers, layout in [RpsFrame]):
 * - background: the original wall tiles (yugi/kaiba: cap+body+base
 *   repeated three times on each side plus the 400-wide centre stage;
 *   joey: its own full-height `bg_l1`/`bg_r1` columns and kabe walls);
 * - prompt: "Selecciona tu mano" as literal art (`bg_mid_m2_s` strip, or
 *   kaiba's `jya_select2s` over the English strip) - the literal text
 *   stays as the fallback when a bundle lacks the art;
 * - hands: `jya_gu_1` / `jya_pa_1` / `jya_cyo_1` (200x200, one per
 *   [RpsPresenter.Hand]);
 * - opponent eye: `jya_eye_1..3` blink loop in the top frame;
 * - reveal: `jya_*_4` (player throw) and `jya_*_5` (opponent throw),
 *   the transparent cut-outs the original shows after both hands drop.
 *   T21 stacks them: the opponent's hangs from the TOP edge rotated 180
 *   degrees, the player's rises from the BOTTOM edge, so the owner of each
 *   hand is unmistakable;
 * - win: `jya_win_s` ("GANAS", Spanish per L27; `_e` fallback);
 * - turn order: the winner PLACES the duel start with the `start_first_*`
 *   and `start_second_*` 400x200 panels (`1` idle, `2` highlighted) -
 *   the choice the old port never offered (T19 bug report: "cuando ganas
 *   en el original te deja elegir si queres primero o segundo").
 *
 * Flow: pick a hand; a tie re-prompts without a result screen; on a win
 * the player chooses first/second; on a loss the AI decides (it opens)
 * and the highlighted panel shows its pick before the duel starts.
 */
class RpsActivity : Activity() {

    private enum class Phase { INTRO, PICK, REVEAL, CHOOSE, DONE }

    private lateinit var game: String
    private var aiLevel = DuelActivity.DEFAULT_AI_LEVEL
    private var fullDeck = false
    private lateinit var presenter: RpsPresenter
    private lateinit var chrome: ChromeArt

    private lateinit var root: FrameLayout
    private lateinit var frameContainer: FrameLayout
    private lateinit var eyeView: ImageView
    private var labelView: ImageView? = null
    private lateinit var handsRow: List<ImageView>
    /** T51: the ONE random hand shown before the pick row. */
    private lateinit var introView: ImageView
    private lateinit var playerReveal: ImageView
    private lateinit var aiReveal: ImageView
    private lateinit var winView: ImageView
    private lateinit var firstChoice: ImageView
    private lateinit var secondChoice: ImageView
    private lateinit var status: TextView

    private var phase = Phase.INTRO
    private var startingPlayer = -1

    private val mainHandler = Handler(Looper.getMainLooper())
    private var eyeStep = 0
    private val blink = object : Runnable {
        override fun run() {
            eyeStep = (eyeStep + 1) % EYE_LOOP.size
            chrome.load("janken/jya_eye_${EYE_LOOP[eyeStep]}")?.let(eyeView::setImageBitmap)
            mainHandler.postDelayed(this, EYE_PERIOD_MS)
        }
    }
    private val advance = Runnable { advanceToDuel() }
    private val showPick = Runnable { showPickScreen() }

    private var transformedForWidth = -1
    private var transformedForHeight = -1
    private val aspectLocked = mutableListOf<ImageView>()
    private var aspectCounter = 1f

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        game = intent.getStringExtra(EXTRA_GAME) ?: "yugi"
        aiLevel = intent.getIntExtra(EXTRA_AI_LEVEL, DuelActivity.DEFAULT_AI_LEVEL)
        fullDeck = intent.getBooleanExtra(EXTRA_FULL_DECK, false)
        presenter = RpsPresenter(Random(System.nanoTime()))
        chrome = ChromeArt(
            listOfNotNull(getExternalFilesDir(null), filesDir).map { File(it, game) },
            Games.chromeDir(game),
        )
        buildUi()
        startIntro()
        mainHandler.postDelayed(blink, EYE_PERIOD_MS)
    }

    override fun onDestroy() {
        super.onDestroy()
        mainHandler.removeCallbacks(blink)
        mainHandler.removeCallbacks(advance)
        mainHandler.removeCallbacks(showPick)
    }

    // ----------------------------------------------------------- layout

    private fun buildUi() {
        root = FrameLayout(this).apply { setBackgroundColor(BACKGROUND) }
        frameContainer = FrameLayout(this)
        root.addView(frameContainer, frameParams(0f, 0f, 800f, 600f))

        // Original wall + stage tiles, each in its own frame slot.
        for (tile in RpsFrame.backgroundTiles(game)) {
            val art = chrome.load(tile.path) ?: continue
            frameContainer.addView(
                ImageView(this).apply {
                    scaleType = ImageView.ScaleType.FIT_XY
                    setImageBitmap(art)
                },
                frameParams(tile.rect),
            )
        }
        // The prompt strip sits over the stage's own mid tile.
        RpsFrame.labelTile(game)?.let { tile ->
            chrome.load(tile.path)?.let { art ->
                labelView = ImageView(this).apply {
                    scaleType = ImageView.ScaleType.FIT_XY
                    setImageBitmap(art)
                    contentDescription = HEADER_TEXT
                }
                frameContainer.addView(labelView, frameParams(tile.rect))
            }
        }

        eyeView = aspectImage(RpsFrame.eye)
        eyeView.contentDescription = "Ojos del rival"
        chrome.load("janken/jya_eye_1")?.let(eyeView::setImageBitmap)

        introView = aspectImage(RpsFrame.introHand).apply {
            visibility = android.view.View.INVISIBLE
            contentDescription = "Mano del rival"
        }
        frameContainer.setOnClickListener {
            if (phase == Phase.INTRO) showPickScreen()
        }

        handsRow = RpsPresenter.Hand.values().mapIndexed { index, hand ->
            val slot = RpsFrame.hands[index]
            val art = chrome.load(HAND_ART.getValue(hand))
            val view = aspectImage(slot)
            view.contentDescription = handLabel(hand)
            view.isClickable = true
            if (art != null) {
                view.setImageBitmap(art)
            } else {
                view.setBackgroundColor(0xFF2E3B30.toInt())
            }
            view.setOnClickListener { onPick(hand) }
            view
        }

        playerReveal = aspectImage(RpsFrame.PLAYER_REVEAL).apply {
            visibility = android.view.View.INVISIBLE
            contentDescription = "Tu mano"
        }
        aiReveal = aspectImage(RpsFrame.AI_REVEAL).apply {
            visibility = android.view.View.INVISIBLE
            contentDescription = "Mano del rival"
            // T21: the rival's throw hangs from the top edge, upside down,
            // so the owner is unmistakable.
            rotation = RpsFrame.AI_REVEAL_ROTATION
        }

        winView = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            visibility = android.view.View.INVISIBLE
            contentDescription = "Ganaste"
        }
        frameContainer.addView(winView, frameParams(RpsFrame.winBanner))

        firstChoice = choicePanel(
            RpsFrame.firstChoice, "Primero", "janken/start_first_s1",
        ) { chooseFirst() }
        secondChoice = choicePanel(
            RpsFrame.secondChoice, "Segundo", "janken/start_second_s1",
        ) { chooseSecond() }
        firstChoice.visibility = android.view.View.INVISIBLE
        secondChoice.visibility = android.view.View.INVISIBLE

        status = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_PX, 22f)
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setTextColor(0xFFFFE9A8.toInt())
            gravity = android.view.Gravity.CENTER
            setShadowLayer(3f, 2f, 2f, Color.BLACK)
            contentDescription = "Estado"
        }
        frameContainer.addView(status, frameParams(RpsFrame.statusText))

        setContentView(root)
        root.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
            if (v === root) applyFrameTransform(root)
        }
    }

    /** Aspect-locked art view (sprites keep their proportions under L38). */
    private fun aspectImage(slot: FrameRect): ImageView {
        val view = ImageView(this).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
        frameContainer.addView(view, frameParams(slot))
        aspectLocked += view
        return view
    }

    /** Turn-order panel: 400x200 chrome that fills its frame band. */
    private fun choicePanel(
        slot: FrameRect,
        label: String,
        artPath: String,
        onClick: () -> Unit,
    ): ImageView {
        val view = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            isClickable = true
            contentDescription = label
            chrome.load(artPath)?.let(::setImageBitmap)
            setOnClickListener { onClick() }
        }
        frameContainer.addView(view, frameParams(slot))
        return view
    }

    // ------------------------------------------------------------- flow

    /**
     * T51: the original opens the janken scene with ONE random hand (its
     * "mode 6") and moves on by itself. The geometry is the measured one
     * ([RpsFrame.introHand], 1.4x); the beat lasts [INTRO_MS], the
     * `j_bm.wav` clip per the audio-is-the-clock rule - an assumption
     * recorded in odd/tasks/janken-intro.md. A tap on the frame skips it.
     *
     * If the throw art is missing from the bundle the intro is skipped
     * entirely instead of leaving the player on an empty screen.
     */
    private fun startIntro() {
        val intro = presenter.intro()
        val art = chrome.loadFloodKeyed(revealPath(intro.hand, intro.frame))
        if (art == null) {
            showPickScreen(force = true)
            return
        }
        phase = Phase.INTRO
        introView.setImageBitmap(art)
        introView.visibility = android.view.View.VISIBLE
        handsRow.forEach {
            it.visibility = android.view.View.INVISIBLE
            it.isClickable = false
        }
        labelView?.visibility = android.view.View.INVISIBLE
        status.text = ""
        mainHandler.removeCallbacks(showPick)
        mainHandler.postDelayed(showPick, INTRO_MS)
    }

    /** Shows the three-choice row, either after the intro or on a tap. */
    private fun showPickScreen(force: Boolean = false) {
        if (phase != Phase.INTRO && !force) return
        mainHandler.removeCallbacks(showPick)
        phase = Phase.PICK
        introView.visibility = android.view.View.GONE
        handsRow.forEach {
            it.visibility = android.view.View.VISIBLE
            it.isClickable = true
        }
        if (labelView != null) labelView?.visibility = android.view.View.VISIBLE
        else status.text = HEADER_TEXT
    }

    private fun onPick(hand: RpsPresenter.Hand) {
        if (phase != Phase.PICK) return
        when (val outcome = presenter.play(hand)) {
            is RpsPresenter.Outcome.Tie -> {
                // The original re-prompts on the same screen, no result art.
                status.text = "¡Empate! Elige de nuevo."
            }
            is RpsPresenter.Outcome.Decided -> showReveal(hand, outcome)
        }
    }

    private fun showReveal(player: RpsPresenter.Hand, outcome: RpsPresenter.Outcome.Decided) {
        phase = Phase.REVEAL
        status.text = if (outcome.playerWon) "¡Ganaste!" else "Perdiste."
        // The reveal cut-outs own the bottom band the hands sat on, and the
        // "Selecciona tu mano" prompt no longer applies.
        handsRow.forEach { it.visibility = android.view.View.INVISIBLE; it.isClickable = false }
        labelView?.visibility = android.view.View.INVISIBLE

        chrome.loadFloodKeyed(revealPath(player, 4))?.let {
            playerReveal.setImageBitmap(it)
            playerReveal.visibility = android.view.View.VISIBLE
        }
        chrome.loadFloodKeyed(revealPath(outcome.aiHand, 5))?.let {
            aiReveal.setImageBitmap(it)
            aiReveal.visibility = android.view.View.VISIBLE
        }
        if (outcome.playerWon) {
            chrome.load(WIN_ART)?.let {
                winView.setImageBitmap(it)
                winView.visibility = android.view.View.VISIBLE
            }
            mainHandler.postDelayed({ showChoice(true) }, CHOICE_DELAY_MS)
        } else {
            mainHandler.postDelayed({ showChoice(false) }, CHOICE_DELAY_MS)
        }
    }

    /**
     * The winner's turn-order screen. [playerChooses] true after a win;
     * false when the AI won, in which case it picks first (the original
     * lets the winner choose and the AI opens) and the highlight shows it.
     */
    private fun showChoice(playerChooses: Boolean) {
        phase = Phase.CHOOSE
        playerReveal.visibility = android.view.View.INVISIBLE
        aiReveal.visibility = android.view.View.INVISIBLE
        winView.visibility = android.view.View.INVISIBLE
        firstChoice.visibility = android.view.View.VISIBLE
        secondChoice.visibility = android.view.View.VISIBLE
        if (playerChooses) {
            status.text = "Elegí quién empieza."
        } else {
            chrome.load("janken/start_first_s2")?.let(firstChoice::setImageBitmap)
            status.text = "El rival eligió empezar."
            firstChoice.isClickable = false
            secondChoice.isClickable = false
            mainHandler.postDelayed({ decide(chooseFirst = true) }, AI_CHOICE_DELAY_MS)
        }
    }

    private fun chooseFirst() = decide(chooseFirst = true)

    private fun chooseSecond() = decide(chooseFirst = false)

    private fun decide(chooseFirst: Boolean) {
        if (phase != Phase.CHOOSE || startingPlayer >= 0) return
        phase = Phase.DONE
        startingPlayer = presenter.startingPlayer(chooseFirst)
        mainHandler.removeCallbacks(advance)
        if (chooseFirst) {
            chrome.load("janken/start_first_s2")?.let(firstChoice::setImageBitmap)
        } else {
            chrome.load("janken/start_second_s2")?.let(secondChoice::setImageBitmap)
        }
        status.text = if (chooseFirst) "Empezás vos." else "Empieza el rival."
        mainHandler.postDelayed(advance, ADVANCE_DELAY_MS)
    }

    private fun advanceToDuel() {
        if (startingPlayer < 0) return
        mainHandler.removeCallbacks(advance)
        DuelActivity.start(this, game, aiLevel, fullDeck, startingPlayer)
        finish()
    }

    // --------------------------------------------------------- transform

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

    private fun frameParams(rect: FrameRect) = frameParams(rect.left, rect.top, rect.width, rect.height)

    private fun frameParams(left: Float, top: Float, width: Float, height: Float) =
        FrameLayout.LayoutParams(width.toInt().coerceAtLeast(1), height.toInt().coerceAtLeast(1)).apply {
            leftMargin = left.toInt()
            topMargin = top.toInt()
        }

    // ------------------------------------------------------------ labels

    private fun handLabel(hand: RpsPresenter.Hand): String = when (hand) {
        RpsPresenter.Hand.ROCK -> "Piedra"
        RpsPresenter.Hand.PAPER -> "Papel"
        RpsPresenter.Hand.SCISSORS -> "Tijera"
    }

    /**
     * `jya_gu_4` / `jya_gu_5`: the player's throw is frame 4, the AI's 5
     * (see [RpsFrame.revealArt], which keeps the pack-relative path intact).
     */
    private fun revealPath(hand: RpsPresenter.Hand, frame: Int): String =
        RpsFrame.revealArt(HAND_ART.getValue(hand), frame)

    companion object {
        const val EXTRA_GAME = "game"
        const val EXTRA_AI_LEVEL = "ai_level"
        const val EXTRA_FULL_DECK = "full_deck"

        /** Pick-prompt literal; also the prompt art's contentDescription. */
        const val HEADER_TEXT = "Selecciona tu mano"

        /** Wall/void color behind the tiles on the side gaps. */
        private const val BACKGROUND = 0xFF141C16.toInt()

        /** Eye blink order over `jya_eye_1..3` (open, half, closed, half). */
        private val EYE_LOOP = intArrayOf(1, 1, 2, 3, 2)
        private const val EYE_PERIOD_MS = 280L

        /**
         * T51: how long the ONE-hand intro stays. Taken from `j_bm.wav`
         * (6.757 s = 203 frames at 30 fps), the janken clip, per the
         * "audio is the clock" rule (L84/L85). ASSUMPTION - see
         * odd/tasks/janken-intro.md; a tap skips it either way.
         */
        const val INTRO_MS = 6757L

        /** Time on the reveal before the turn-order screen. */
        private const val CHOICE_DELAY_MS = 2200L

        /** Time the AI's own pick stays highlighted before the duel. */
        private const val AI_CHOICE_DELAY_MS = 1200L

        /** Time the player's pick stays highlighted before the duel. */
        private const val ADVANCE_DELAY_MS = 700L

        const val WIN_ART = "janken/jya_win_s"

        val HAND_ART = mapOf(
            RpsPresenter.Hand.ROCK to "janken/jya_gu_1",
            RpsPresenter.Hand.PAPER to "janken/jya_pa_1",
            RpsPresenter.Hand.SCISSORS to "janken/jya_cyo_1",
        )

        fun start(context: Context, game: String, aiLevel: Int, fullDeck: Boolean) {
            context.startActivity(
                Intent(context, RpsActivity::class.java)
                    .putExtra(EXTRA_GAME, game)
                    .putExtra(EXTRA_AI_LEVEL, aiLevel)
                    .putExtra(EXTRA_FULL_DECK, fullDeck),
            )
        }
    }
}

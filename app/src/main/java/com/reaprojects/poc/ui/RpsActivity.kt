package com.reaprojects.poc.ui


import java.io.File
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Random
import kotlin.math.roundToInt

/**
 * Rock-paper-scissors first-player screen (S11.6/T11b), the original's
 * "Selecciona tu mano" flow: the player throws against the AI, the
 * WINNER GOES FIRST, and the result is shown with the original
 * `start_first_e1.bmp` / `start_second_e1.bmp` art ("Primero/Segundo en
 * jugar" - present in ALL THREE bundles' janken folders, so no text
 * fallback is needed for the result). A tie re-prompts without a result
 * screen ("Empate - elige de nuevo"), exactly like the original loop.
 *
 * Chrome art used per game (all under chrome/<y|k|j>/janken/):
 * - header (T12): "Selecciona tu mano" as LITERAL art - yugi/joey
 *   `bg_mid_m2_s.bmp` (400x100 strip, text baked in), kaiba
 *   `jya_select2s.png` (351x50, transparent; janken.txt "// SELECT
 *   YOUR HAND") - see [Games.rpsHeader]; the text header is the
 *   fallback when the art does not resolve.
 * - hands: `jya_gu_1.bmp` (piedra), `jya_pa_1.bmp` (papel),
 *   `jya_cyo_1.bmp` (tijera) - shipped by the 3 games (200x200/206x200
 *   24bpp); text buttons fall back if an art file is missing.
 * - background: the original stacks `bg_top`/`bg_mid`/`bg_bot` strips;
 *   this screen stretches `bg_top_m.bmp` (yugi, kaiba) or, where that
 *   file is absent, `bg_mid_m1.bmp` (joey) fullscreen - documented
 *   simplification; a flat dark color is the final fallback.
 * - result: `start_first_e1.bmp` (player won) / `start_second_e1.bmp`
 *   (player lost), plus the literal text.
 *
 * The AI hand comes from an injected [RpsPresenter] (java.util.Random
 * seeded with System.nanoTime() on screen, JVM-tested with scripted
 * Randoms). On "Continuar" (auto-advance ~1.5s or a tap) the duel starts
 * with game/level/fullDeck + startingPlayer (0 = the RPS winner-player
 * opens, 1 = the AI opens). Demo mode never reaches this screen: the
 * `demo` adb path starts DuelActivity directly.
 */
class RpsActivity : Activity() {

    private lateinit var game: String
    private var aiLevel = DuelActivity.DEFAULT_AI_LEVEL
    private var fullDeck = false
    private lateinit var presenter: RpsPresenter
    private lateinit var chrome: ChromeArt

    private lateinit var pickBar: LinearLayout
    private lateinit var header: View
    private lateinit var banner: TextView
    private lateinit var resultImage: ImageView
    private lateinit var continueButton: Button
    private var startingPlayer = -1
    private val mainHandler = Handler(Looper.getMainLooper())
    private val advance = Runnable { advanceToDuel() }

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
    }

    override fun onDestroy() {
        super.onDestroy()
        mainHandler.removeCallbacks(advance)
    }

    // ----------------------------------------------------------- layout

    private fun buildUi() {
        val root = FrameLayout(this)

        val background = chrome.load(BG_TOP_M) ?: chrome.load(BG_MID_M1)
        root.addView(ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            if (background != null) {
                setImageBitmap(background)
            } else {
                setBackgroundColor(0xFF242830.toInt())
            }
        })

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }

        // T12: the original ships "Selecciona tu mano" as LITERAL art in
        // every pack (yugi/joey bg_mid_m2_s strip, kaiba jya_select2s -
        // see Games.rpsHeader); the text header stays as fallback when
        // the art does not resolve. Aspect kept native (no container
        // transform here, so sizing the view to the bitmap ratio IS the
        // L38 aspect-lock), centered at the top of the column. Hidden
        // once the result shows: the prompt no longer applies and the
        // result art owns the column (keeps the stack inside 16:9).
        header = chrome.load(Games.rpsHeader(game))?.let { art ->
            val widthPx = resources.displayMetrics.widthPixels * art.width / 800f
            val heightPx = widthPx * art.height / art.width
            ImageView(this).apply {
                layoutParams = LinearLayout.LayoutParams(
                    widthPx.roundToInt(),
                    heightPx.roundToInt(),
                ).apply {
                    gravity = Gravity.CENTER_HORIZONTAL
                    topMargin = dp(8)
                }
                scaleType = ImageView.ScaleType.FIT_CENTER
                setImageBitmap(art)
                contentDescription = HEADER_TEXT
            }
        } ?: TextView(this).apply {
            text = HEADER_TEXT
            textSize = 28f
            setTextColor(0xFFFFFFFF.toInt())
            gravity = Gravity.CENTER
        }
        column.addView(header)

        pickBar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for (hand in RpsPresenter.Hand.values()) {
            pickBar.addView(handView(hand))
        }
        column.addView(pickBar)

        banner = TextView(this).apply {
            textSize = 18f
            setTextColor(0xFFFFD75A.toInt())
            gravity = Gravity.CENTER
            visibility = View.GONE
        }
        column.addView(banner)

        resultImage = ImageView(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(300), dp(150)).apply {
                gravity = Gravity.CENTER
            }
            scaleType = ImageView.ScaleType.FIT_CENTER
            visibility = View.GONE
        }
        column.addView(resultImage)

        continueButton = Button(this).apply {
            text = "Continuar"
            visibility = View.GONE
            setOnClickListener { advanceToDuel() }
        }
        column.addView(continueButton)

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

    private fun handView(hand: RpsPresenter.Hand): View {
        val art = chrome.load(HAND_ART.getValue(hand))
        val onClick = View.OnClickListener { onPick(hand) }
        return if (art != null) {
            ImageButton(this).apply {
                layoutParams = LinearLayout.LayoutParams(dp(170), dp(170)).apply {
                    setMargins(dp(8), dp(8), dp(8), dp(8))
                }
                scaleType = ImageView.ScaleType.FIT_CENTER
                setImageBitmap(art)
                contentDescription = handLabel(hand)
                setOnClickListener(onClick)
            }
        } else {
            // Text fallback when a bundle lacks the hand art.
            Button(this).apply {
                text = handLabel(hand)
                textSize = 18f
                minHeight = dp(120)
                setOnClickListener(onClick)
            }
        }
    }

    // ------------------------------------------------------------- flow

    private fun onPick(hand: RpsPresenter.Hand) {
        if (startingPlayer >= 0) return  // already decided; waiting for advance
        when (val outcome = presenter.play(hand)) {
            is RpsPresenter.Outcome.Tie -> {
                // No result screen: the player simply re-picks.
                banner.text = "¡Empate! Elige de nuevo."
                banner.visibility = View.VISIBLE
            }
            is RpsPresenter.Outcome.Decided -> {
                startingPlayer = outcome.startingPlayer
                showResult(outcome)
            }
        }
    }

    private fun showResult(outcome: RpsPresenter.Outcome.Decided) {
        for (i in 0 until pickBar.childCount) pickBar.getChildAt(i).isEnabled = false
        // The pick prompt no longer applies; the result art owns the
        // column from here (keeps header+hands+result inside 16:9).
        header.visibility = View.GONE
        val artPath = if (outcome.playerWon) RESULT_FIRST else RESULT_SECOND
        val art = chrome.load(artPath)
        if (art != null) {
            resultImage.setImageBitmap(art)
            resultImage.visibility = View.VISIBLE
        }
        banner.text = if (outcome.playerWon) {
            "¡Ganaste! Primero en jugar."
        } else {
            "Perdiste. Segundo en jugar."
        }
        banner.visibility = View.VISIBLE
        continueButton.visibility = View.VISIBLE
        // Auto-advance after ~1.5s; the Continuar button/tap skips the wait.
        mainHandler.postDelayed(advance, ADVANCE_DELAY_MS)
    }

    private fun advanceToDuel() {
        if (startingPlayer < 0) return
        mainHandler.removeCallbacks(advance)
        DuelActivity.start(this, game, aiLevel, fullDeck, startingPlayer)
        finish()
    }

    private fun handLabel(hand: RpsPresenter.Hand): String = when (hand) {
        RpsPresenter.Hand.ROCK -> "Piedra"
        RpsPresenter.Hand.PAPER -> "Papel"
        RpsPresenter.Hand.SCISSORS -> "Tijera"
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        const val EXTRA_GAME = "game"
        const val EXTRA_AI_LEVEL = "ai_level"
        const val EXTRA_FULL_DECK = "full_deck"

        /** Pick-prompt literal; also the header art's contentDescription. */
        const val HEADER_TEXT = "Selecciona tu mano"

        /** Auto-advance delay after the result art appears (T11b design). */
        const val ADVANCE_DELAY_MS = 1500L

        // Chrome paths relative to chrome/<y|k|j>/.
        const val BG_TOP_M = "janken/bg_top_m"
        const val BG_MID_M1 = "janken/bg_mid_m1"
        val HAND_ART = mapOf(
            RpsPresenter.Hand.ROCK to "janken/jya_gu_1",
            RpsPresenter.Hand.PAPER to "janken/jya_pa_1",
            RpsPresenter.Hand.SCISSORS to "janken/jya_cyo_1",
        )

        /** "Primero/Segundo en jugar" literal result art (all 3 games ship it). */
        const val RESULT_FIRST = "janken/start_first_e1"
        const val RESULT_SECOND = "janken/start_second_e1"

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

package com.reaprojects.poc.ui

import com.reaprojects.poc.data.PortSettings
import com.reaprojects.poc.data.GameClock
import com.reaprojects.poc.data.GameText.tr
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import java.io.File

/**
 * T25 (S12.3): the original's PRE-DUEL speech - "todo un discurso del
 * pj antes del piedra papel y tijeras" (user verbatim). When a duel
 * starts, the opponent's bust-up scene composes the layers of each
 * game's `bust_up/start.txt` script ([StartFrame]) - background, bust
 * (chroma green), talking eyes/mouth frames, and the Spanish dialogue
 * bubble - and every tap advances the three lines; after the last one
 * the activity hands off to [RpsActivity] with the same launch extras.
 *
 * Rendering: full-bleed per-axis like every screen (the scene is a
 * composition ON the 800x600 frame, so all layers stretch with it - no
 * aspect locks anywhere; the dialogue is baked art, same as the RPS
 * header). The face frames cycle on a timer (mouth always, eyes when
 * the game ships them) to read as talking - cadence is the same
 * 260 ms class the RPS eye blink uses (documented inference; the scene
 * scripts name the frames but no timing).
 */
class StartActivity : PortActivity() {

    private lateinit var game: String
    private var aiLevel = DuelActivity.DEFAULT_AI_LEVEL
    private var fullDeck = false

    private lateinit var chrome: ChromeArt
    private lateinit var root: FrameLayout
    private lateinit var frameContainer: FrameLayout
    private lateinit var bubbleView: ImageView
    private var eyeViews: List<ImageView> = emptyList()
    private var mouthViews: List<ImageView> = emptyList()

    private var line = StartTimeline.pickLine()
    private var talkStep = 0
    private var bustGroup: List<View> = emptyList()
    private var raysView: ImageView? = null
    private var sceneStart = 0L
    private var leaving = false

    private val mainHandler = Handler(Looper.getMainLooper())
    private val talk = object : Runnable {
        override fun run() {
            talkStep++
            applyFaceFrame()
            mainHandler.postDelayed(this, GameClock.delay(TALK_PERIOD_MS))
        }
    }

    private var transformedForWidth = -1
    private var transformedForHeight = -1

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        game = intent.getStringExtra(EXTRA_GAME) ?: "yugi"
        aiLevel = intent.getIntExtra(EXTRA_AI_LEVEL, DuelActivity.DEFAULT_AI_LEVEL)
        fullDeck = intent.getBooleanExtra(EXTRA_FULL_DECK, false)
        // Pack dirs, NOT roots (the L30 bug: ChromeArt expects
        // <root>/<game>, the same shape RpsActivity uses).
        chrome = ChromeArt(
            listOfNotNull(getExternalFilesDir(null), filesDir).map { File(it, game) },
            Games.chromeDir(game),
        )
        buildUi()
        sceneStart = GameClock.now()
        playEntrance()
        mainHandler.postDelayed(talk, GameClock.delay(TALK_PERIOD_MS))
        mainHandler.postDelayed(rays, GameClock.delay(StartTimeline.RAYS_FROM_MS))
        mainHandler.postDelayed({ advance() }, GameClock.delay(StartTimeline.TOTAL_MS))
    }

    /** The bust slides in from the right, then the bubble pops. */
    private fun playEntrance() {
        bustGroup.forEach {
            it.translationX = StartTimeline.SLIDE_TRAVEL
            it.animate().translationX(0f).setDuration(GameClock.delay(StartTimeline.SLIDE_MS))
                .setInterpolator(android.view.animation.DecelerateInterpolator()).start()
        }
        bubbleView.visibility = View.INVISIBLE
        mainHandler.postDelayed({ bubbleView.visibility = View.VISIBLE }, GameClock.delay(StartTimeline.BUBBLE_AT_MS))
    }

    /** Burst rays blink on/off at the end of the speech (measured cadence). */
    private val rays = object : Runnable {
        override fun run() {
            val elapsed = GameClock.now() - sceneStart
            raysView?.visibility = if (StartTimeline.raysOn(elapsed)) View.VISIBLE else View.INVISIBLE
            mainHandler.postDelayed(this, GameClock.delay(StartTimeline.RAY_HALF_PERIOD_MS))
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        mainHandler.removeCallbacks(talk)
        mainHandler.removeCallbacks(rays)
        mainHandler.removeCallbacksAndMessages(null)
    }

    // ------------------------------------------------------------ layout

    private fun buildUi() {
        root = FrameLayout(this).apply {
            setBackgroundColor(0xFF141C16.toInt())
            isClickable = true
            contentDescription = SPEECH_DESCRIPTION
            setOnClickListener { advance() }
        }
        frameContainer = FrameLayout(this)
        root.addView(frameContainer, frameParams(0f, 0f, 800f, 600f))

        // Script order: bg, bg2, bust, eyes, mouth, serifu (+ ready).
        addLayer(StartFrame.bg(game), null)
        raysView = StartFrame.bg2(game)?.let { addLayer(it, null) }?.also { if (game == "yugi") it.visibility = View.INVISIBLE }
        val bustView = addLayer(StartFrame.bust(game), StartFrame.bustKey(game))

        // ONE view per feature; the talk loop swaps its bitmap+rect per
        // frame (each script frame carries its own coords), so no stale
        // frame layer stays stacked.
        eyeViews = StartFrame.eyes(game).firstOrNull()?.let { listOf(addLayer(it, null)) } ?: emptyList()
        mouthViews = StartFrame.mouth(game).firstOrNull()
            ?.let { listOf(addLayer(it, if (game == "joey") StartFrame.bustKey(game) else null)) } ?: emptyList()

        bustGroup = listOf<View>(bustView) + eyeViews + mouthViews
        bubbleView = addLayer(StartFrame.bubble(game, line), ChromeArt.GREEN_KEY)
        StartFrame.ready(game)?.let { addLayer(it, null) }

        setContentView(root)
        root.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
            if (v === root) applyFrameTransform(root)
        }
    }

    /** Adds one scene layer (plain = baked art, [key] = chroma matte). */
    private fun addLayer(layer: StartFrame.Layer, key: Int?): ImageView {
        val art = if (key == null) chrome.load(layer.path) else chrome.loadKeyed(layer.path, key)
        return ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            if (art != null) {
                setImageBitmap(art)
            } else {
                setBackgroundColor(Color.TRANSPARENT)
            }
            frameContainer.addView(this, frameParams(layer.rect))
        }
    }

    /**
     * Swap the talking face to the current frame of the cycle (both the
     * bitmap and - for yugi's eyes - the position, because each frame
     * carries its own coords in the script).
     */
    private fun applyFaceFrame() {
        val eyes = StartFrame.eyes(game)
        if (eyes.isNotEmpty()) {
            val layer = eyes[talkStep % eyes.size]
            val art = chrome.load(layer.path)
            val view = eyeViews.firstOrNull() ?: return
            if (art != null) view.setImageBitmap(art)
            view.layoutParams = frameParams(layer.rect)
        }
        val mouth = StartFrame.mouth(game)
        if (mouth.isNotEmpty()) {
            val layer = mouth[talkStep % mouth.size]
            val art = if (game == "joey") chrome.loadKeyed(layer.path, StartFrame.bustKey(game)) else chrome.load(layer.path)
            val view = mouthViews.firstOrNull() ?: return
            if (art != null) view.setImageBitmap(art)
            view.layoutParams = frameParams(layer.rect)
        }
    }

    /** One speech only: when it ends (or on a tap) blinds dissolve into the janken. */
    private fun advance() {
        if (leaving) return
        leaving = true
        mainHandler.removeCallbacksAndMessages(null)
        BlindsTransition.hold(BlindsTransition.capture(root))
        RpsActivity.start(this, game, aiLevel, fullDeck)
        finish()
        overridePendingTransition(0, 0)
    }

    // --------------------------------------------------------- transform

    /** Full-bleed per-axis (L38): no aspect locks - the scene stretches. */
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
        transformedForWidth = w
        transformedForHeight = h
    }

    private fun frameParams(rect: FrameRect) = frameParams(rect.left, rect.top, rect.width, rect.height)

    private fun frameParams(left: Float, top: Float, width: Float, height: Float) =
        FrameLayout.LayoutParams(width.toInt().coerceAtLeast(1), height.toInt().coerceAtLeast(1)).apply {
            leftMargin = left.toInt()
            topMargin = top.toInt()
        }

    companion object {
        const val EXTRA_GAME = "game"
        const val EXTRA_AI_LEVEL = "ai_level"
        const val EXTRA_FULL_DECK = "full_deck"

        private const val TALK_PERIOD_MS = 260L
        private val SPEECH_DESCRIPTION: String get() = tr("Discurso del oponente; toca para continuar")

        fun start(context: Context, game: String, aiLevel: Int, fullDeck: Boolean) {
            // Quick play skips the opponent's speech.
            if (PortSettings.quickPlay) return RpsActivity.start(context, game, aiLevel, fullDeck)
            context.startActivity(
                Intent(context, StartActivity::class.java)
                    .putExtra(EXTRA_GAME, game)
                    .putExtra(EXTRA_AI_LEVEL, aiLevel)
                    .putExtra(EXTRA_FULL_DECK, fullDeck),
            )
        }
    }
}

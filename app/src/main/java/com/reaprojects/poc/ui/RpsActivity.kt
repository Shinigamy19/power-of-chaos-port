package com.reaprojects.poc.ui

import com.reaprojects.poc.data.Match
import com.reaprojects.poc.data.GameClock
import com.reaprojects.poc.data.GameText.tr
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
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
class RpsActivity : PortActivity() {

    private enum class Phase { PICK, REVEAL, CHOOSE, DONE }

    private lateinit var game: String
    private var aiLevel = DuelActivity.DEFAULT_AI_LEVEL
    private var fullDeck = false
    private lateinit var presenter: RpsPresenter
    private lateinit var chrome: ChromeArt

    private lateinit var root: FrameLayout
    private lateinit var frameContainer: FrameLayout
    private var eyeViews: List<ImageView> = emptyList()
    private var labelView: ImageView? = null
    private val belts = mutableListOf<Pair<ImageView, Int>>()
    private var beltArt: List<Bitmap> = emptyList()
    private var choiceExtras: List<ImageView> = emptyList()
    private lateinit var handsRow: List<ImageView>
    private val carousel = RpsCarousel()
    private var handArt: Map<RpsPresenter.Hand, List<Bitmap?>> = emptyMap()
    private var lastTick = 0L
    private var heldTile = -1
    private var pickedTile = -1
    private val tick = object : Runnable {
        override fun run() {
            val now = GameClock.now()
            if (lastTick != 0L) carousel.step((now - lastTick) / 1000f)
            lastTick = now
            layoutRows()
            mainHandler.postDelayed(this, GameClock.delay(TICK_MS))
        }
    }
    private lateinit var revealPanel: android.view.View
    private lateinit var playerReveal: ImageView
    private lateinit var aiReveal: ImageView
    private lateinit var winView: ImageView
    private lateinit var firstChoice: ImageView
    private lateinit var secondChoice: ImageView
    private lateinit var status: TextView

    private var phase = Phase.PICK

    /** S21.9/T80: janken audio (background + pick/outcome cues). */
    private var soundBank: com.reaprojects.poc.audio.SoundBank? = null
    private var bgmPlayer: android.media.MediaPlayer? = null
    private var startingPlayer = -1

    private val mainHandler = Handler(Looper.getMainLooper())
    private var eyeStep = 0
    private val blink = object : Runnable {
        override fun run() {
            eyeStep = (eyeStep + 1) % EYE_LOOP.size
            val art = chrome.load("janken/jya_eye_${EYE_LOOP[eyeStep]}")
            if (art != null) eyeViews.forEach { it.setImageBitmap(art) }
            mainHandler.postDelayed(this, GameClock.delay(EYE_PERIOD_MS))
        }
    }
    private val advance = Runnable { advanceToDuel() }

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
        // S21.9/T80: the pack's janken clips (no audio before this).
        for (root in listOfNotNull(getExternalFilesDir(null), filesDir)) {
            val audioDir = java.io.File(java.io.File(root, game), "audio/$game")
            if (audioDir.isDirectory) {
                soundBank = com.reaprojects.poc.audio.SoundBank(audioDir, game)
                break
            }
        }
        playJankenBgm()
        buildUi()
        // Coming from the speech: blinds dissolve (no-op otherwise).
        root.post { BlindsTransition.play(this) }
        mainHandler.postDelayed(tick, GameClock.delay(TICK_MS))
        // Match, second duel on: no hands, the loser of the last duel picks who starts.
        val previous = Match.previous
        if (Match.isFor(game) && (previous == 1 || previous == 2)) {
            phase = Phase.REVEAL
            mainHandler.postDelayed({ showChoice(previous == 2) }, GameClock.delay(PLATE_MS))
        }
    }

    override fun onPause() {
        bgmPlayer?.runCatching { if (isPlaying) pause() }
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        bgmPlayer?.runCatching { start() }
    }

    override fun onDestroy() {
        super.onDestroy()
        mainHandler.removeCallbacks(blink)
        mainHandler.removeCallbacks(tick)
        mainHandler.removeCallbacks(advance)
        bgmPlayer?.release()
        bgmPlayer = null
    }

    // ------------------------------------------------------------- audio

    /** Loops `j_bm.wav` behind the pick screen; silent when absent. */
    private fun playJankenBgm() {
        val file = soundBank?.resolve(JankenSound.bgm(game)) ?: return
        val player = android.media.MediaPlayer()
        try {
            player.setDataSource(file.absolutePath)
            player.isLooping = true
            player.setVolume(0.55f, 0.55f)
            player.prepare()
            player.start()
            bgmPlayer = player
        } catch (e: Exception) {
            player.release()
        }
    }

    /** One-shot cue resolved through the pack (missing clip = silence). */
    private fun playJankenCue(path: String) {
        val file = soundBank?.resolve(path) ?: return
        val player = android.media.MediaPlayer()
        try {
            player.setDataSource(file.absolutePath)
            player.prepare()
            player.start()
            player.setOnCompletionListener { it.release() }
        } catch (e: Exception) {
            player.release()
        }
    }

    // ----------------------------------------------------------- layout

    private fun buildUi() {
        root = FrameLayout(this).apply { setBackgroundColor(BACKGROUND) }
        frameContainer = FrameLayout(this)
        root.addView(frameContainer, frameParams(0f, 0f, 800f, 600f))

        // Original wall + stage tiles, each in its own frame slot.
        val tiles = RpsFrame.backgroundTiles(game)
        for (tile in tiles.filterNot { it.front }) {
            val view = addTile(tile) ?: continue
            if (tile.belt != 0) belts += view to tile.belt
        }
        if (belts.isNotEmpty()) beltArt = (1..6).mapNotNull { chrome.load("janken/belt$it") }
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

        // S21.10/T81: four eye slots, measured off the original's pick grid.
        eyeViews = (0 until ROW_TILES).map {
            val view = rowTile(RpsFrame.eyes[0])
            view.contentDescription = tr("Ojos del rival")
            chrome.load("janken/jya_eye_1")?.let(view::setImageBitmap)
            view
        }

        // The original's hand row is a CAROUSEL: tiles scroll left forever,
        // repeating paper / rock / scissors ([RpsCarousel]); the tile under the
        // finger lights up (`_2`) and a press (`_3`) picks its hand.
        handArt = mapOf(
            RpsPresenter.Hand.PAPER to HAND_ART_PA,
            RpsPresenter.Hand.ROCK to HAND_ART_GU,
            RpsPresenter.Hand.SCISSORS to HAND_ART_CYO,
        ).mapValues { (_, base) -> (1..3).map { chrome.load(base + it) } }
        handsRow = (0 until ROW_TILES).map { index ->
            val view = rowTile(RpsFrame.hands[0].let { it.copy(top = RpsFrame.handsTop(game), bottom = RpsFrame.handsTop(game) + it.height) })
            view.isClickable = true
            view.setOnTouchListener { _, ev -> onTileTouch(index, ev) }
            view.setOnHoverListener { _, ev -> onTileHover(index, ev) }
            view
        }
        layoutRows()

        // S21.8/T79: the measured black backdrop of the reveal screen sits
        // BEHIND both hands, so it has to be added first.
        revealPanel = android.view.View(this).apply {
            setBackgroundColor(0xFF000000.toInt())
            visibility = android.view.View.INVISIBLE
        }
        frameContainer.addView(revealPanel, frameParams(RpsFrame.REVEAL_PANEL))
        playerReveal = aspectImage(RpsFrame.PLAYER_REVEAL).apply {
            visibility = android.view.View.INVISIBLE
            contentDescription = tr("Tu mano")
        }
        aiReveal = aspectImage(RpsFrame.AI_REVEAL).apply {
            visibility = android.view.View.INVISIBLE
            contentDescription = tr("Mano del rival")
            // T21: the rival's throw hangs from the top edge, upside down,
            // so the owner is unmistakable.
            rotation = RpsFrame.AI_REVEAL_ROTATION
        }

        winView = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            visibility = android.view.View.INVISIBLE
            contentDescription = tr("Ganaste")
        }
        frameContainer.addView(winView, frameParams(RpsFrame.winBanner))

        choiceExtras = RpsFrame.choiceWalls(game).mapNotNull(::addTile)
        if (game == "joey") chrome.load("janken/belt1")?.let { belt ->
            val upright = Bitmap.createBitmap(belt, 0, 0, belt.width, belt.height, Matrix().apply { postRotate(90f) }, false)
            choiceExtras = choiceExtras + listOf(50f, 350f).flatMap { y ->
                listOf(200f, 550f).map { x ->
                    ImageView(this).apply {
                        scaleType = ImageView.ScaleType.FIT_XY
                        setImageBitmap(upright)
                        frameContainer.addView(this, frameParams(x, y, 50f, 200f))
                    }
                }
            }
        }
        // Joey's `bg_plus1/2` ("hole filler") tile the slot behind each plate, which the faded-out plate uncovers.
        if (game == "joey") {
            val fills = listOfNotNull(chrome.load("janken/bg_plus1"), chrome.load("janken/bg_plus2"))
            if (fills.size == 2) {
                choiceExtras = choiceExtras + listOf(50f, 350f).flatMap { y0 ->
                    (0 until 6).flatMap { col ->
                        (0 until 2).map { row ->
                            ImageView(this).apply {
                                scaleType = ImageView.ScaleType.FIT_XY
                                setImageBitmap(fills[(col + row) % 2])
                                frameContainer.addView(this, frameParams(250f + col * 50f, y0 + row * 100f, 50f, 100f))
                            }
                        }
                    }
                }
            }
        }
        choiceExtras.forEach { it.visibility = android.view.View.INVISIBLE }

        firstChoice = choicePanel(
            RpsFrame.choiceRect(game, first = true), tr("Primero"), "janken/start_first_s1",
        ) { chooseFirst() }
        secondChoice = choicePanel(
            RpsFrame.choiceRect(game, first = false), tr("Segundo"), "janken/start_second_s1",
        ) { chooseSecond() }
        firstChoice.visibility = android.view.View.INVISIBLE
        secondChoice.visibility = android.view.View.INVISIBLE
        tiles.filter { it.front }.forEach(::addTile)

        status = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_PX, 22f)
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setTextColor(0xFFFFE9A8.toInt())
            gravity = android.view.Gravity.CENTER
            setShadowLayer(3f, 2f, 2f, Color.BLACK)
            contentDescription = tr("Estado")
        }
        // The original shows no status text on this screen (only art).
        status.visibility = android.view.View.INVISIBLE
        frameContainer.addView(status, frameParams(RpsFrame.statusText))

        setContentView(root)
        root.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
            if (v === root) applyFrameTransform(root)
        }
    }

    /** A static art piece in its frame slot, `#00FF00` holes keyed out. */
    private fun addTile(tile: RpsTile): ImageView? {
        val art = chrome.loadColorKey(tile.path) ?: return null
        return ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            setImageBitmap(art)
            frameContainer.addView(this, frameParams(tile.rect))
        }
    }

    /**
     * A scrolling-row tile: stretched to the full 200 px pitch so neighbours
     * touch like the original's (aspect-locking would open gaps).
     */
    private fun rowTile(slot: FrameRect): ImageView {
        val view = ImageView(this).apply { scaleType = ImageView.ScaleType.FIT_XY }
        frameContainer.addView(view, frameParams(slot.left, slot.top, RpsCarousel.TILE, slot.height))
        return view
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
            val idle = chrome.load(artPath)
            val lit = chrome.load(artPath.dropLast(1) + "2")
            idle?.let(::setImageBitmap)
            // `*1` is the idle plate, `*2` the highlighted one: lit while the finger is down.
            setOnTouchListener { v, event ->
                if (phase == Phase.CHOOSE && lit != null) when (event.actionMasked) {
                    android.view.MotionEvent.ACTION_DOWN -> (v as ImageView).setImageBitmap(lit)
                    android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL ->
                        if (idle != null) (v as ImageView).setImageBitmap(idle)
                }
                false
            }
            setOnClickListener { onClick() }
        }
        frameContainer.addView(view, frameParams(slot))
        return view
    }

    // ------------------------------------------------------------- flow

    /** Places both scrolling rows and refreshes each tile's art. */
    private fun layoutRows() {
        val shift = carousel.shift()
        if (beltArt.size == 6) {
            val step = (carousel.position / BELT_PX).toInt() % 6
            belts.forEach { (view, way) -> view.setImageBitmap(beltArt[if (way > 0) step else 5 - step]) }
        }
        handsRow.forEachIndexed { k, view ->
            view.translationX = k * RpsCarousel.TILE - shift
            val hand = carousel.handAt(k)
            val level = when (k) {
                pickedTile -> 2
                heldTile -> 1
                else -> 0
            }
            val art = handArt[hand]?.get(level)
            if (art != null && view.tag !== art) {
                view.setImageBitmap(art)
                view.tag = art
            }
            view.contentDescription = handLabel(hand)
        }
        eyeViews.forEachIndexed { k, view ->
            view.translationX = (k - 1) * RpsCarousel.TILE + shift
        }
    }

    /**
     * The original keeps the rival's eyes still; when you pick, ONE random
     * eye of the visible ones lights up (the rival's choice), not all.
     */
    private fun lightRandomEye() {
        val visible = eyeViews.filter { it.translationX >= 0f && it.translationX + RpsCarousel.TILE <= 800f }
        val lit = visible.randomOrNull(kotlin.random.Random(System.nanoTime())) ?: return
        chrome.load("janken/jya_eye_2")?.let(lit::setImageBitmap)
    }

    private fun onTileHover(index: Int, ev: android.view.MotionEvent): Boolean {
        if (phase != Phase.PICK) return false
        when (ev.actionMasked) {
            android.view.MotionEvent.ACTION_HOVER_ENTER, android.view.MotionEvent.ACTION_HOVER_MOVE -> {
                heldTile = index
                carousel.hold(true)
            }
            android.view.MotionEvent.ACTION_HOVER_EXIT -> {
                if (heldTile == index) heldTile = -1
                carousel.hold(false)
            }
        }
        return true
    }

    private fun onTileTouch(index: Int, ev: android.view.MotionEvent): Boolean {
        if (phase != Phase.PICK) return false
        when (ev.actionMasked) {
            android.view.MotionEvent.ACTION_DOWN -> {
                heldTile = index
                carousel.hold(true)
            }
            android.view.MotionEvent.ACTION_UP -> {
                val view = handsRow[index]
                val inside = ev.x in 0f..view.width.toFloat() && ev.y in 0f..view.height.toFloat()
                heldTile = -1
                carousel.hold(false)
                if (inside) {
                    pickedTile = index
                    onPick(carousel.handAt(index))
                }
            }
            android.view.MotionEvent.ACTION_CANCEL -> {
                heldTile = -1
                carousel.hold(false)
            }
        }
        return true
    }

    private fun onPick(hand: RpsPresenter.Hand) {
        if (phase != Phase.PICK) return
        playJankenCue(JankenSound.PICK)
        when (val outcome = presenter.play(hand)) {
            is RpsPresenter.Outcome.Tie -> {
                // The original re-prompts on the same screen, no result art.
                pickedTile = -1
                carousel.resume()
                status.text = tr("¡Empate! Elige de nuevo.")
            }
            is RpsPresenter.Outcome.Decided -> {
                // The original holds the lit eye + lit hand for a beat, then
                // the middle tiles go black and the throws slide in.
                phase = Phase.REVEAL
                carousel.stop()
                lightRandomEye()
                mainHandler.postDelayed({ showReveal(hand, outcome) }, GameClock.delay(PICK_HOLD_MS))
            }
        }
    }

    private fun showReveal(player: RpsPresenter.Hand, outcome: RpsPresenter.Outcome.Decided) {
        phase = Phase.REVEAL
        status.text = if (outcome.playerWon) tr("¡Ganaste!") else tr("Perdiste.")
        // The reveal cut-outs own the bottom band the hands sat on, and the
        // "Selecciona tu mano" prompt no longer applies.
        // The side tiles stay; only the centre is replaced by the black panel.
        labelView?.visibility = android.view.View.INVISIBLE

        revealPanel.alpha = 0f
        revealPanel.visibility = android.view.View.VISIBLE
        revealPanel.animate().alpha(1f).setDuration(GameClock.delay(PANEL_FADE_MS)).start()
        chrome.loadFloodKeyed(revealPath(player, 4))?.let {
            playerReveal.setImageBitmap(it)
            playerReveal.translationY = THROW_TRAVEL
            playerReveal.visibility = android.view.View.VISIBLE
            playerReveal.animate().translationY(0f).setStartDelay(GameClock.delay(PANEL_FADE_MS))
                .setDuration(GameClock.delay(THROW_MS)).setInterpolator(android.view.animation.DecelerateInterpolator()).start()
        }
        chrome.loadFloodKeyed(revealPath(outcome.aiHand, 5))?.let {
            aiReveal.setImageBitmap(it)
            aiReveal.translationY = -THROW_TRAVEL
            aiReveal.visibility = android.view.View.VISIBLE
            aiReveal.animate().translationY(0f).setStartDelay(GameClock.delay(PANEL_FADE_MS))
                .setDuration(GameClock.delay(THROW_MS)).setInterpolator(android.view.animation.DecelerateInterpolator()).start()
        }
        if (outcome.playerWon) {
            chrome.load(WIN_ART)?.let {
                winView.setImageBitmap(it)
                winView.alpha = 0f
                winView.visibility = android.view.View.VISIBLE
                winView.animate().alpha(1f).setStartDelay(GameClock.delay(PANEL_FADE_MS + THROW_MS))
                    .setDuration(GameClock.delay(PANEL_FADE_MS)).start()
            }
            mainHandler.postDelayed({ showChoice(true) }, GameClock.delay(CHOICE_DELAY_MS))
        } else {
            // The pack ships no "lose" art, so the message is drawn in the
            // same slot and gold-on-brown style as the "GANAS" banner.
            winView.setImageBitmap(loseBanner())
            winView.contentDescription = tr("Perdiste")
            winView.alpha = 0f
            winView.visibility = android.view.View.VISIBLE
            winView.animate().alpha(1f).setStartDelay(GameClock.delay(PANEL_FADE_MS + THROW_MS))
                .setDuration(GameClock.delay(PANEL_FADE_MS)).start()
            mainHandler.postDelayed({ showChoice(false) }, GameClock.delay(CHOICE_DELAY_MS))
        }
    }

    /** "PERDISTE" lettering sized like the 235x85 win banner (drawn at 4x). */
    private fun loseBanner(): Bitmap {
        val bmp = Bitmap.createBitmap(940, 340, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bmp)
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            typeface = android.graphics.Typeface.create(android.graphics.Typeface.SANS_SERIF, android.graphics.Typeface.BOLD_ITALIC)
            textAlign = android.graphics.Paint.Align.CENTER
            textSize = 250f
        }
        val fit = 900f / paint.measureText(LOSE_TEXT).coerceAtLeast(1f)
        if (fit < 1f) paint.textSize *= fit
        val y = bmp.height / 2f - (paint.descent() + paint.ascent()) / 2f
        paint.style = android.graphics.Paint.Style.STROKE
        paint.strokeWidth = 34f
        paint.strokeJoin = android.graphics.Paint.Join.ROUND
        paint.color = 0xFF3A2200.toInt()
        paint.setShadowLayer(26f, 0f, 0f, 0xFFFFC21A.toInt())
        canvas.drawText(LOSE_TEXT, bmp.width / 2f, y, paint)
        paint.clearShadowLayer()
        paint.style = android.graphics.Paint.Style.FILL
        paint.color = 0xFFE9B72A.toInt()
        canvas.drawText(LOSE_TEXT, bmp.width / 2f, y, paint)
        return bmp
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
        revealPanel.visibility = android.view.View.INVISIBLE
        choiceExtras.forEach { it.visibility = android.view.View.VISIBLE }
        // The centre column's tiles are gone behind the plates.
        (handsRow + eyeViews).filter {
            it.translationX + RpsCarousel.TILE > RpsFrame.firstChoice.left && it.translationX < RpsFrame.firstChoice.right
        }.forEach { it.visibility = android.view.View.INVISIBLE }
        // First slides down from the top edge, second up from the bottom.
        slideIn(firstChoice, -PLATE_TRAVEL)
        slideIn(secondChoice, PLATE_TRAVEL)
        if (playerChooses) {
            status.text = tr("Elegí quién empieza.")
        } else {
            chrome.load("janken/start_first_s2")?.let(firstChoice::setImageBitmap)
            status.text = tr("El rival eligió empezar.")
            firstChoice.isClickable = false
            secondChoice.isClickable = false
            mainHandler.postDelayed({ decide(chooseFirst = true, byRival = true) }, GameClock.delay(AI_CHOICE_DELAY_MS))
        }
    }

    private fun slideIn(view: ImageView, from: Float) {
        view.alpha = 1f
        view.translationY = from
        view.visibility = android.view.View.VISIBLE
        view.animate().translationY(0f).setDuration(GameClock.delay(PLATE_MS))
            .setInterpolator(android.view.animation.DecelerateInterpolator()).start()
    }

    /**
     * The unchosen plate fades; the chosen one slides to the screen centre
     * (first moves down, second moves up) and holds before the duel.
     */
    private fun settleChosen(chooseFirst: Boolean) {
        val chosen = if (chooseFirst) firstChoice else secondChoice
        val other = if (chooseFirst) secondChoice else firstChoice
        other.animate().alpha(0f).setDuration(GameClock.delay(PLATE_FADE_MS)).start()
        val rect = if (chooseFirst) RpsFrame.firstChoice else RpsFrame.secondChoice
        chosen.animate().translationY(RpsFrame.CHOSEN_CENTRE_Y - rect.top)
            .setStartDelay(GameClock.delay(PLATE_FADE_MS)).setDuration(GameClock.delay(PLATE_MS)).start()
    }

    private fun chooseFirst() = decide(chooseFirst = true)

    private fun chooseSecond() = decide(chooseFirst = false)

    private fun decide(chooseFirst: Boolean, byRival: Boolean = false) {
        if (phase != Phase.CHOOSE || startingPlayer >= 0) return
        phase = Phase.DONE
        // The choice is about the chooser: the rival going first means the player goes second.
        startingPlayer = presenter.startingPlayer(chooseFirst != byRival)
        mainHandler.removeCallbacks(advance)
        if (chooseFirst) {
            chrome.load("janken/start_first_s2")?.let(firstChoice::setImageBitmap)
        } else {
            chrome.load("janken/start_second_s2")?.let(secondChoice::setImageBitmap)
        }
        status.text = if (startingPlayer == 0) tr("Empezás vos.") else tr("Empieza el rival.")
        settleChosen(chooseFirst)
        mainHandler.postDelayed(advance, GameClock.delay(ADVANCE_DELAY_MS))
    }

    private fun advanceToDuel() {
        if (startingPlayer < 0) return
        playJankenCue(JankenSound.DECIDE)
        mainHandler.removeCallbacks(advance)
        // The original dissolves this screen into the board with blinds: hand
        // a snapshot to the duel, which paints it over itself and fades it.
        BlindsTransition.hold(BlindsTransition.capture(root))
        DuelActivity.start(this, game, aiLevel, fullDeck, startingPlayer)
        finish()
        overridePendingTransition(0, 0)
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
        RpsPresenter.Hand.ROCK -> tr("Piedra")
        RpsPresenter.Hand.PAPER -> tr("Papel")
        RpsPresenter.Hand.SCISSORS -> tr("Tijera")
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
        val HEADER_TEXT: String get() = tr("Selecciona tu mano")

        /** Wall/void color behind the tiles on the side gaps. */
        private const val BACKGROUND = 0xFF141C16.toInt()

        /** Eye blink order over `jya_eye_1..3` (open, half, closed, half). */
        private val EYE_LOOP = intArrayOf(1, 1, 2, 3, 2)
        private const val EYE_PERIOD_MS = 280L

        /** Scroll refresh (~60 fps) and tiles per row (4 visible + 1 wrapping). */
        private const val TICK_MS = 16L

        /** Scrolled pixels per belt frame (0x45e9f0: 24.8 scroll / 768). */
        private const val BELT_PX = 3f
        private const val ROW_TILES = 5

        private const val HAND_ART_PA = "janken/jya_pa_"
        private const val HAND_ART_GU = "janken/jya_gu_"
        private const val HAND_ART_CYO = "janken/jya_cyo_"

        /** Time on the reveal before the turn-order screen. */
        private const val CHOICE_DELAY_MS = 2300L

        /** Lit eye + lit hand hold before the centre goes black (video: ~0.8 s). */
        private const val PICK_HOLD_MS = 800L
        private const val PANEL_FADE_MS = 250L
        private const val THROW_MS = 600L
        private const val THROW_TRAVEL = 260f
        private const val PLATE_MS = 400L
        private const val PLATE_FADE_MS = 400L
        private const val PLATE_TRAVEL = 260f

        /** Time the AI's own pick stays highlighted before the duel. */
        private const val AI_CHOICE_DELAY_MS = 1200L

        /** Time the player's pick stays highlighted before the duel. */
        private const val ADVANCE_DELAY_MS = 1900L

        const val WIN_ART = "janken/jya_win_s"
        private val LOSE_TEXT: String get() = tr("PERDISTE")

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

package com.reaprojects.poc.ui

import com.reaprojects.poc.data.Match
import com.reaprojects.poc.data.GameText.tr
import com.reaprojects.poc.data.PortSettings
import com.reaprojects.poc.data.GameClock
import com.reaprojects.poc.data.GameText.tr
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.reaprojects.poc.audio.AudioDirector
import com.reaprojects.poc.audio.DuelEventListener
import com.reaprojects.poc.audio.SoundBank
import com.reaprojects.poc.data.CatalogCard
import com.reaprojects.poc.data.CollectionStore
import com.reaprojects.poc.data.PackMissingException
import com.reaprojects.poc.data.OpponentProgressStore
import com.reaprojects.poc.data.GameLanguage
import com.reaprojects.poc.data.PackRepository
import com.reaprojects.poc.duel.OpponentPicker
import com.reaprojects.poc.deck.DeckStore
import com.reaprojects.poc.deck.DeckValidator
import com.reaprojects.poc.deck.PlayerDeckPlan
import com.reaprojects.poc.duel.DemoEvent
import com.reaprojects.poc.duel.DemoLog
import com.reaprojects.poc.duel.DuelController
import com.reaprojects.poc.duel.DuelSession
import com.reaprojects.poc.engine.ActionErrors
import com.reaprojects.poc.engine.DuelState
import com.reaprojects.poc.engine.FusionMaterial
import com.reaprojects.poc.engine.FusionOptions
import com.reaprojects.poc.engine.NativeEngine
import com.reaprojects.poc.net.LanGuestSession
import com.reaprojects.poc.net.LanHandoff
import com.reaprojects.poc.net.LanRole
import com.reaprojects.poc.net.PvpHostSession
import java.io.File
import java.util.Random
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * The playable duel screen rebuilt for EXACT visual parity (S11 as amended
 * by L31, then by L38 FULL-BLEED): the whole screen composes inside a
 * virtual 800x600 frame ([FrameMapper] - per-axis scale sx/sy, no
 * letterbox, content origin at the screen origin) at the coordinates
 * measured from the original game's live capture, using the original
 * chrome art:
 *
 * - Left assembly: `duel/detail/detail.bmp` (230x600, paints the panel
 *   frame + BOTH winged-orb/canister life widgets) + the inspected card
 *   (full art, native 200x290, clipped by the 118-wide panel exactly like
 *   the original) + SPANISH name/description (catalog `name`/
 *   `description`, S11.7) + ATK/DEF strip ([DetailPresenter]).
 * - Phase pill column: `duel/phase/pha_{b,r}_{code}.bmp` sheets (frame 0
 *   idle / frame 1 lit for the current phase).
 * - Phase banner: `duel/phase_name/e_<code>_<b|r>.bmp` for ~1.5 s on
 *   every phase change ([PhaseBannerPresenter]).
 * - Field: `duel/field/fie_normal.bmp` (570x600 at x=230 - tiles the
 *   screen with detail.bmp exactly) with the card layer [DuelView]
 *   (Canvas) drawing at the same frame coordinates.
 * - L38 full-bleed: the two background bitmaps STRETCH to fill the whole
 *   screen (organic marble - stretching is intended), while every
 *   element with a fixed proportion (cards, pills, LP, text, buttons,
 *   popups, banner, overlays) is [lockAspect]-ed to keep its original
 *   proportions at the height-based scale sy, positioned proportionally.
 * - Interaction: the right-side button column is GONE; taps open the
 *   original-style contextual popup ([PopupPresenter] + [showPopup]) with
 *   the LEGAL actions, and the same [DuelController] calls as before.
 *   An original-styled Principal 2 / Fin de turno pair sits at the
 *   bottom-right (documented inference - the original's end-turn control
 *   could not be identified from assets; its phase pills are likely the
 *   real control but their exact semantics are unproven).
 *
 * Demo mode (T9a/S9) renders through this same Activity; taps are ignored
 * while [demoMode] is set, exactly like before.
 */
class DuelActivity : PortActivity(), DuelController.Listener, DuelView.SlotTapListener,
    DuelView.PileTapListener {

    private lateinit var repo: PackRepository
    private lateinit var pack: PackRepository.Pack
    private lateinit var collection: CollectionStore
    /**
     * Whatever drives this duel: the single-player AI controller or a LAN
     * session (S18/T55). Every intent call site is unchanged.
     */
    private lateinit var controller: DuelSession

    /** S18/T55: true when this duel runs over the LAN (no AI, no rewards). */
    private var networkMode = false
    private var peerName = ""
    /** "HOST"/"GUEST" while [networkMode]; the LAN diagnostic tag. */
    private var lanRoleName = ""
    private lateinit var duelView: DuelView
    private lateinit var chromeArt: ChromeArt
    private lateinit var catalogById: Map<Int, CatalogCard>

    // Audio (S7/T7): event-derived playback, never engine-driven.
    private lateinit var audioDirector: AudioDirector
    private lateinit var audioEvents: DuelEventListener

    /** T32 (S13.1): battle motion timeline + ticker (cut-in pattern). */
    private lateinit var battleFx: BattleFxPresenter
    private val battleFxTick = Runnable { runBattleFxTick() }

    /** T45 (S15.1): rival normal-summon shine timeline + ticker. */
    private lateinit var summonFx: SummonFxPresenter
    private val summonFxTick = Runnable { runSummonFxTick() }

    /** T53 (S16): card flip timeline + ticker. */
    private lateinit var cardFlips: CardFlipPresenter
    private val cardFlipTick = Runnable { runCardFlipTick() }

    /** S21.7: fusion animation timeline + ticker (measured, see the presenter). */
    private lateinit var fusionFx: FusionFxPresenter
    private val fusionFxTick = Runnable { runFusionFxTick() }

    /** S15.4/T48: effect-driven destruction explosions + their ticker. */
    private lateinit var destroyFx: DestroyFxPresenter
    private val destroyFxTick = Runnable { runDestroyFxTick() }

    /** S15.3/T47: activation rays timeline + ticker. */
    private lateinit var activateFx: ActivateFxPresenter
    private val activateFxTick = Runnable { runActivateFxTick() }

    /** The coin toss timeline + ticker. */
    private lateinit var coinFx: CoinFxPresenter
    private val coinFxTick = Runnable { runCoinFxTick() }

    /** S15.2/T75: the set flash timeline + ticker. */
    private lateinit var setFx: SetFxPresenter
    /** S24: tribute sacrifice flash (sacrifice.txt). */
    private lateinit var tributeFx: TributeFxPresenter
    private val tributeFxTick = Runnable { runTributeFxTick() }
    /** Approximate dice / Destiny Board FX: real art, inferred timing (DiceFx/VijaFx). */
    private lateinit var diceFxPresenter: DiceFxPresenter
    private val diceFxTick = Runnable { runDiceFxTick() }
    private lateinit var vijaFxPresenter: VijaFxPresenter
    private val vijaFxTick = Runnable { runVijaFxTick() }
    private lateinit var shuffleFx: ShuffleFxPresenter
    private val shuffleFxTick = Runnable { runShuffleFxTick() }
    private val setFxTick = Runnable { runSetFxTick() }

    /** S15.6/T77: affect icons + their pulse ticker. */
    private lateinit var affectIcons: AffectIconPresenter
    private val affectTick = Runnable { runAffectTick() }

    /** S15.5/T78: special summon swirl + its ticker. */
    private lateinit var specialSummonFx: SpecialSummonFxPresenter
    private val specialSummonTick = Runnable { runSpecialSummonTick() }

    /**
     * S21.7: the material cards the player picked, with the rect they
     * occupied, captured when the fusion is requested. The animation starts
     * when the engine confirms the summon in the next publish.
     */
    private var pendingFusionCards: List<Pair<Int, FrameRect>>? = null

    /** T34 (S13.3): turn-change banner color cycle + blue flash. */
    private lateinit var turnBanner: TurnBannerPresenter
    private val turnBannerTick = Runnable { runTurnBannerTick() }
    private var prevTurnSide: Int? = null

    /** T37 (S13.6): duel-end sequence (lettering -> slat wipe -> wall). */
    private lateinit var victoryLettering: ImageView
    private lateinit var victoryWipe: VictoryWipeView
    private lateinit var victoryBg: ImageView
    private lateinit var victoryDim: View
    private lateinit var victoryFx: VictoryFxPresenter
    // S22 prize reveal views
    private lateinit var prizeCaption: ImageView
    private lateinit var prizeCard: ImageView
    private lateinit var prizeName: TextView
    private lateinit var prizeNuevo: ImageView
    private lateinit var prizeView: PrizeView
    private lateinit var joeySummonView: JoeySummonView
    // S22 replay prompt dialog views
    private lateinit var replayDialog: ImageView
    private lateinit var replayYes: View
    private lateinit var replayNo: View

    // The original's "GUARDAR" window (deck_c/replay_s/w_replay_s.bmp, 386x221).
    private lateinit var replaySaveWindow: ImageView
    private lateinit var replaySaveName: android.widget.EditText
    private lateinit var replaySaveList: android.widget.ScrollView
    private lateinit var replaySaveRows: android.widget.LinearLayout
    private lateinit var replaySaveOk: View
    private lateinit var replaySaveCancel: View
    private var replaySaveOpen = false
    private val originalDialog: OriginalDialog by lazy {
        OriginalDialog(this, chromeArt, frameContainer) { l, t, w, h -> frameLayout(l, t, w, h) }
    }
    // S22 victory screen layers (scene script bust_up/win.txt)
    private lateinit var victoryBubble: ImageView
    private lateinit var victoryBust: ImageView
    private lateinit var victoryEyes: ImageView
    private lateinit var victoryLetter: ImageView
    private lateinit var victoryMouth: ImageView
    // index 1 = win_m_0, 2 = win_m_1 (0 = bare bust, no overlay)
    private var victoryMouthArt: Array<Bitmap?> = arrayOfNulls(3)
    private val victoryTick = Runnable { runVictoryTick() }
    private var victoryWinner = -1
    private var duelSeed: Long = 0L
    private var startingPlayerSaved: Int = 0
    // S22.1 replay playback
    private var replayMode: Boolean = false
    private var replayActions: List<String> = emptyList()
    private var replayIndex: Int = 0
    private val replayTick = Runnable { replayStep() }
    private var letteringReady = false

    /** Armed human attack awaiting engine resolution (-1 = none). */
    private var fxAttackFrom = -1
    private var fxAttackTo = -1
    @Volatile private var surrendered = false
    private var duelBegun = false

    // Cut-ins (T11f/S11.3): same detector output as audio, second consumer.
    private lateinit var cutIn: CutInPresenter
    private lateinit var cutInOverlay: CutInOverlay

    /**
     * Card the detail panel presents while a summon cut-in shows
     * (reference behavior: the panel shows the involved card). Released
     * on hide - the panel then KEEPS that card until the next publish
     * falls back to the selection path or the player taps something
     * (documented choice: keep, no restore-to-previous snapshot).
     */
    private var cutInDetailHold: Int? = null
    private val cutInHider = Runnable { onCutInHidden() }
    private val cutInTick = Runnable { runCutInTick() }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val executor: ExecutorService = Executors.newSingleThreadExecutor()
    private var poolsHandle = 0L

    private val miniCache = HashMap<Int, Bitmap?>()
    private val fullCache = HashMap<Int, Bitmap?>()

    private var state: DuelState? = null

    /** T32: previous publish, to diff destroyed zones for AI battles. */
    private var prevState: DuelState? = null
    private var selectedHandIndex = -1
    private val tributeMarks = LinkedHashSet<Int>()
    private var tributeNeeded = -1       // >= 0 while choosing tributes
    private var tributeAction = ""       // KIND_SUMMON or KIND_SET_MONSTER
    private var attackMode = false
    /**
     * S23 (L188): Magic Jammer's discard step. While a response window is
     * waiting and the human pressed Activar, this holds the counter's HAND
     * index; the next hand tap names the ONE card that pays the cost
     * (the original posts request 0xf0a1 with no card id - the selection is
     * the UI's, S23.2). Cleared when the pick is sent or the window closes.
     */
    private var responseCounterIndex = -1
    // One-tap battle entry (bug fixed on device, L24): ATACAR/Atacar in
    // Main1 enters the Battle phase first, then this flag drops straight
    // into attack mode when the refreshed battle-phase state arrives.
    private var pendingAttackAfterBattle = false
    private var attackFromZone = -1

    /**
     * L67b (user report "el sistema de combate esta completamente roto"):
     * the zone whose own-monster popup launched Atacar. The engine attack
     * resolves correctly (device evidence: AI direct attack 8000->6700,
     * my attack destroying a 1200 ATK monster for -100 -> 6600) but the
     * flow lost the tapped attacker: after Atacar, attackFromZone stayed
     * -1 and tapping the enemy monster hit the no-attacker fall-through
     * (silent clearSelection), so the whole flow felt broken. Armed
     * from this zone in both onAttackClicked branches and when the
     * battle-phase state lands; reset with the other tap modes.
     */
    private var popupMonsterZone = -1
    private var pendingAttackZone = -1
    private var changeMode = false
    private var dialogShown = false
    private var pendingReward: IntArray? = null
    private var inMatch = false
    private var matchBoardShown = false

    /**
     * S21.6 (L101): non-null while the player is picking the materials of a
     * fusion, after choosing its result in the chooser. The selection starts
     * pre-filled with the engine's suggestion, so accepting it is one tap.
     */
    private var fusionSelection: FusionSelectionPresenter? = null

    /** Demo auto-play (T9a/S9); true only when launched with `demo=true`. */
    private var demoMode = false
    private lateinit var demoOverlay: TextView

    // ------------------------------------------------- 800x600 frame UI
    private lateinit var frameContainer: FrameLayout
    private lateinit var popupHost: FrameLayout
    private lateinit var detailBg: ImageView
    private lateinit var fieldBg: FieldTransitionView
    private var shownTerrain = -1
    private var fieldIntermediate: Bitmap? = null
    private lateinit var detailCard: ImageView
    private lateinit var detailScrollTrack: ImageView
    private lateinit var detailName: TextView
    private lateinit var detailDesc: TextView
    private lateinit var detailDivider: ImageView
    private lateinit var detailStats: TextView
    private lateinit var lpMe: LifeDigitsView
    private lateinit var lpOpp: LifeDigitsView
    private lateinit var orbMe: LifeOrbView
    private lateinit var orbOpp: LifeOrbView
    private lateinit var phasePills: List<ImageView>
    private lateinit var phasePillLabels: List<TextView>
    private lateinit var banner: ImageView
    private lateinit var turnWordmark: TextView
    private lateinit var turnFlash: View
    /** T42 (S14.5): selected-hand card lifted outside the scroll view. */
    private lateinit var liftedCard: ImageView
    private lateinit var liftedFrame: ImageView
    /** T36 (S13.5): pill-column flip on turn-owner change. */
    private lateinit var flip: FlipPresenter
    private val flipTick = Runnable { runFlipTick() }
    /** Frame coords of the latest container tap (the pill column hit-test). */
    private var frameTapX = -1f
    private var frameTapY = -1f
    private lateinit var handScroll: HorizontalScrollView
    private lateinit var handStrip: LinearLayout

    /** The mouse cursor's action bubble over a hand card (the original's `cursor_?_summon/act/set`). */
    override fun cursorAction(x: Float, y: Float): String? {
        val st = state ?: return null
        if (!::handStrip.isInitialized || st.over) return null
        val rect = android.graphics.Rect()
        var index = 0
        for (i in 0 until handStrip.childCount) {
            val child = handStrip.getChildAt(i) as? ImageView ?: continue
            if (child.visibility == View.VISIBLE && child.getGlobalVisibleRect(rect) &&
                rect.contains(x.toInt(), y.toInt())
            ) {
                val card = st.hand[0].getOrNull(index)?.let { catalogById[it] } ?: return null
                return when {
                    PopupPresenter.isMonster(card) ->
                        if (st.canAct.summon) "summon" else if (st.canAct.setMonster) "set" else null
                    card.typeCode == "Spell" ->
                        if (st.canAct.activateSpell) "act" else if (st.canAct.setSt) "set" else null
                    else -> if (st.canAct.setSt) "set" else null
                }
            }
            index++
        }
        // Over one of the player's face-up monsters, when it can attack: "¡Ataque!".
        if (::frameContainer.isInitialized && frameContainer.scaleX > 0f && frameContainer.scaleY > 0f) {
            val at = IntArray(2)
            frameContainer.getLocationOnScreen(at)
            val fx = (x - at[0]) / frameContainer.scaleX
            val fy = (y - at[1]) / frameContainer.scaleY
            val ref = DuelFrame.hitZone(fx, fy)
            if (ref != null && ref.player == 0 && ref.monsterRow) {
                val monster = st.mon[0].getOrNull(ref.zone)
                if (monster != null && PopupPresenter.canAttackWith(monster, st.canAct)) return "atk"
            }
        }
        return null
    }

    /** Opening deal (null = not dealing): when it began, uptime ms. */
    private var dealStart: Long? = null
    /** S1: false while the opening deal is still running; gates the rival pump. */
    @Volatile private var dealDone = false
    /** S9: the six field-spell terrains from the exe table (terrain.cpp:15-21). */
    private var fieldArt: Map<Int, Bitmap> = emptyMap()
    /** S6/T5: original grave-viewer frames (list_grave0 own, list_grave1 rival). */
    private var graveFrames: List<Bitmap?> = listOf(null, null)
    private var graveScrollBars: List<Bitmap?> = listOf(null, null)
    private var graveScrollBoxes: List<Bitmap?> = listOf(null, null)
    /** S2/S13: Monster Reborn uses the SAME generic list viewer, with
     *  `list_select0`/`list_select1` frames (REA: selectlist1/2.txt).
     *  Its scroll comes from select_scroll.txt, NOT from the grave script:
     *  Joey has no bar there and uses sele_box as the cursor. */
    private var reviveFrames: List<Bitmap?> = listOf(null, null)
    private var reviveSelectBox: Bitmap? = null
    private var reviveScrollBar: Bitmap? = null
    private var reviveScrollBox: Bitmap? = null
    /** First-visible row of the chooser (decoded scroll clamp count-5). */
    private var reviveScroll = 0
    /** Frame shown in the target step is reused by the position prompt. */
    private var reviveFrameSide = 0
    /** D12: a Spear Cretin chooser answers a self window (activateSelf), not a spell. */
    private var reviveSelfTrigger = false
    private var dealOwnLanded = Int.MAX_VALUE
    private var dealSounded = 0
    private var dealOwnFlight = -1f
    private val dealTick = object : Runnable {
        override fun run() {
            val begun = dealStart ?: return
            val st = state
            val rival = minOf(st?.hand?.get(1)?.size ?: 0, DuelFrame.MAX_OPP_HAND_CARDS)
            val own = minOf(st?.hand?.get(0)?.size ?: 0, DuelFrame.MAX_HAND_CARDS)
            val ms = GameClock.now() - begun
            duelView.oppDealLanded = DealTimeline.landed(ms, rival)
            duelView.oppDealFlight = DealTimeline.flight(ms, rival)
            val ownMs = DealTimeline.ownClock(ms, rival)
            dealOwnLanded = if (ownMs < 0) 0 else DealTimeline.landed(ownMs, own)
            // One `card_move` per card that lands (0.32 s clip, 0.4 s per card).
            val landedNow = duelView.oppDealLanded + dealOwnLanded
            if (landedNow in (dealSounded + 1)..(rival + own)) audioDirector.playCue("internal/card_move.wav")
            dealSounded = minOf(landedNow, rival + own)
            dealOwnFlight = DealTimeline.flight(ownMs, own)
            duelView.invalidate()
            st?.let { applyDealToHandStrip() }
            if (ms >= DealTimeline.totalMs(rival, own)) {
                endDeal()
            } else {
                mainHandler.postDelayed(this, GameClock.delay(16L))
            }
        }
    }

    /** Hides the hands now and deals them after the lettering. */
    private fun beginDeal() {
        dealDone = false
        dealStart = null
        dealSounded = 0
        duelView.oppDealLanded = 0
        duelView.oppDealFlight = -1f
        dealOwnLanded = 0
        dealOwnFlight = -1f
        applyDealToHandStrip()
        mainHandler.postDelayed({
            dealStart = GameClock.now()
            mainHandler.post(dealTick)
        }, GameClock.delay(DealTimeline.START_AFTER_BLINDS_MS))
    }

    private fun endDeal() {
        dealDone = true
        dealStart = null
        duelView.oppDealLanded = Int.MAX_VALUE
        duelView.oppDealFlight = -1f
        dealOwnLanded = Int.MAX_VALUE
        dealOwnFlight = -1f
        duelView.invalidate()
        applyDealToHandStrip()
    }

    /** S9: swap the tiled field background to the active terrain's shipped art. */
    private fun updateFieldArt(state: com.reaprojects.poc.engine.DuelState) {
        val id = state.field.firstOrNull { it > 0 } ?: 0
        val next = fieldArt[id] ?: fieldArt[0] ?: return
        val old = fieldArt[shownTerrain] ?: fieldArt[0]
        if (shownTerrain >= 0 && shownTerrain != id && old != null && duelBegun) {
            fieldBg.transition(pack.game, old, next, fieldIntermediate)
        } else {
            fieldBg.setImageBitmap(next)
        }
        shownTerrain = id
    }

    /** The player's hand cards: hidden until dealt, the one in the air rises from below. */
    private fun applyDealToHandStrip() {
        if (!::handStrip.isInitialized) return
        val cards = (0 until handStrip.childCount).map { handStrip.getChildAt(it) }.filterIsInstance<ImageView>()
        cards.forEachIndexed { index, card ->
            when {
                dealOwnLanded == Int.MAX_VALUE -> { card.visibility = View.VISIBLE; card.translationY = 0f }
                index < dealOwnLanded -> { card.visibility = View.VISIBLE; card.translationY = 0f }
                index == dealOwnLanded && dealOwnFlight >= 0f -> {
                    card.visibility = View.VISIBLE
                    card.translationY = (1f - dealOwnFlight) * (DuelFrame.HAND_HEIGHT + 40f)
                }
                else -> card.visibility = View.INVISIBLE
            }
        }
    }
    private lateinit var hintBar: TextView

    /** `duel/help/help01_?`: "a tribute is required", shown over the prompt for a single tribute. */
    private lateinit var tributeBanner: ImageView
    private lateinit var muteButton: TextView

    private var currentPopup: View? = null
    private var prevPhase: String? = null
    private val pillCells = HashMap<String, Bitmap?>()
    private val bannerHider = Runnable {
        banner.visibility = View.GONE
        mainHandler.removeCallbacks(bannerTick)
    }
    /** T54 (S17): the banner's own clock + the sprite currently blitted. */
    private var bannerPhase = ""
    private var bannerTurn = false
    private var bannerStartMs = 0L
    private var bannerShown = ""
    private val bannerTick = Runnable { runBannerTick() }

    /** Size guard for the one-shot frame transform (L35 ANR rule). */
    private var transformedForWidth = -1
    private var transformedForHeight = -1

    /** L38 aspect lock: persistent views counter-scaled on size change. */
    private val aspectLocked = mutableListOf<View>()

    /** Current counter = sy/sx of the applied transform (1 until first layout). */
    private var aspectCounter = 1f

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val game = intent.getStringExtra(EXTRA_GAME) ?: "yugi"
        val aiLevel = intent.getIntExtra(EXTRA_AI_LEVEL, DEFAULT_AI_LEVEL)
        val fullDeck = intent.getBooleanExtra(EXTRA_FULL_DECK, false)
        // T11b/S11.6: who the RPS said starts (0 = player, 1 = AI). The
        // demo adb path never passes it and keeps the previous behavior.
        val startingPlayer = intent.getIntExtra(EXTRA_STARTING_PLAYER, 0)
        startingPlayerSaved = startingPlayer
        demoMode = intent.getBooleanExtra(EXTRA_DEMO, false)
        val replayFile = intent.getStringExtra(EXTRA_REPLAY_FILE)
        inMatch = Match.isFor(game) && !demoMode && replayFile == null &&
            intent.getStringExtra(EXTRA_LAN_ROLE) == null
        replayMode = replayFile != null
        if (replayMode && replayFile != null) {
            parseReplayFile(replayFile)
        }

        // L35 ANR rule: the window goes up FIRST. buildUi performs no
        // file I/O, no bitmap decode and no catalog work, so the first
        // frame can render with placeholder chrome while the startup
        // work below runs. NOTHING heavy may be added above this line.
        buildUi()
        duelView.slotTapListener = this
        duelView.pileTapListener = this
        duelView.deckDoubleTapListener = { askSurrender() }

        // S18/T55: LAN mode. The lobby negotiated game/seed/starting player
        // and parked the OPEN socket in LanHandoff; a missing deal means the
        // hand-off did not survive (process death), so say so instead of
        // opening a dead connection.
        val lanRole = LanRole.fromExtra(intent.getStringExtra(EXTRA_LAN_ROLE))
        val lanDeal = if (lanRole != null) LanHandoff.take() else null
        if (lanRole != null && lanDeal == null) {
            networkMode = true
            AlertDialog.Builder(this)
                .setTitle(tr("Conexión perdida"))
                .setMessage(
                    tr("El duelo en red ya no está disponible. Volvé a crearlo desde Modo Duelo > Duelo LAN."),
                )
                .setPositiveButton(tr("Salir")) { _, _ -> finish() }
                .setCancelable(false)
                .showThemed(this, intent.getStringExtra(EXTRA_GAME) ?: "yugi")
            return
        }
        networkMode = lanDeal != null
        peerName = lanDeal?.peerName ?: ""
        lanRoleName = lanDeal?.role?.name ?: ""
        if (networkMode) {
            // LanDiag: one line per side so a device log proves which seat a
            // screen is rendering and that the snapshot arrived over the wire.
            Log.i(LAN_TAG, "duel role=$lanRoleName peer=$peerName game=$game")
        }
        // A LAN duel has no demo seat: both seats are human, so the
        // rival-only animation rule (T44/S14.7) stays on.
        if (networkMode) demoMode = false

        // Startup work BELOW happens after setContentView; the chrome
        // bitmaps themselves are decoded on the executor and posted
        // back, so they never block the first frame either.
        NativeEngine.ensureLoaded()
        collection = CollectionStore(NativeEngine, File(filesDir, "collection.bin")).also { it.load() }
        repo = PackRepository(listOfNotNull(getExternalFilesDir(null), filesDir), NativeEngine)
        pack = try {
            repo.load(game)
        } catch (e: PackMissingException) {
            AlertDialog.Builder(this)
                .setTitle(tr("Content pack faltante"))
                .setMessage(e.message)
                .setPositiveButton(tr("Salir")) { _, _ -> finish() }
                .setCancelable(false)
                .showThemed(this, intent.getStringExtra(EXTRA_GAME) ?: "yugi")
            return
        }
        catalogById = pack.catalog.associateBy { it.id }
        val (ids, props) = PackRepository.catalogArrays(pack.catalog)
        NativeEngine.setCatalog(ids, props)
        poolsHandle = NativeEngine.poolsFromBytes(pack.poolsBin)

        // Original chrome art (S11): ChromeArt wants the PACK dirs
        // (…/<game>/chrome/<y|k|j>), not the roots (L30 lesson).
        chromeArt = ChromeArt(listOf(repo.packDir(pack.game)), Games.chromeDir(pack.game))
        if (inMatch) {
            MatchMarksView.create(this, chromeArt).forEach { (view, rect) ->
                frameContainer.addView(view, frameLayoutParams(rect))
            }
        }

        // Audio (S7/T7): event-derived playback from the bundle's Voice.dat files.
        audioDirector = AudioDirector(
            SoundBank(File(repo.packDir(pack.game), "audio/${pack.game}"), pack.game),
        )
        audioDirector.setMuted(getSharedPreferences(PREFS_AUDIO, MODE_PRIVATE).getBoolean(KEY_MUTED, false))
        audioEvents = DuelEventListener { events -> onDuelEvents(events) }

        // Cut-in state machine (T11f): maps the SAME diff events onto the
        // summon/attack overlay + floating damage number.
        cutIn = CutInPresenter(
            pack.game,
            levelOf = { id -> catalogById[id]?.level },
            // The original raises the summon scene for nine signature monsters only.
            signatureSummons = if (pack.game == "yugi") CutInPresenter.SIGNATURE_SUMMONS else null,
            lifeOf = { side -> state?.lp?.getOrNull(side) },
            originalDamageRules = pack.game == "yugi",
            originalReactions = pack.game == "yugi",
            atkOf = { id -> catalogById[id]?.atk },
            // The reference's rule tables decide who speaks, for all three games.
            characterRules = true,
            infoOf = { id ->
                val card = catalogById[id]
                CharacterReactions.Info(
                    type = when (card?.subType) { "Trap" -> 21; "Spell" -> 22; "Fusion" -> 24; else -> 0 },
                    atk = card?.atk ?: 0,
                    level = card?.level ?: 0,
                    spellSub2 = card?.spellTrapType == "Field",
                )
            },
            layoutScene = { layout ->
                chromeArt.readText("bust_up/$layout.txt")?.let { PortraitScript.parse("${pack.game}/$layout", it) }
            },
        )
        // T44 (S14.7): in the real duel only the rival's actions get
        // character cut-ins; the demo (AI vs AI) animates every seat
        // exactly like the original's demo loop.
        cutIn.suppressHumanInitiated = !demoMode
        battleFx = BattleFxPresenter()
        summonFx = SummonFxPresenter()
        cardFlips = CardFlipPresenter()
        fusionFx = FusionFxPresenter()
        destroyFx = DestroyFxPresenter()
        activateFx = ActivateFxPresenter()
        coinFx = CoinFxPresenter()
        setFx = SetFxPresenter()
        tributeFx = TributeFxPresenter(onSound = { audioDirector.playCue("internal/ikenie.wav") })
        diceFxPresenter = DiceFxPresenter()
        vijaFxPresenter = VijaFxPresenter()
        shuffleFx = ShuffleFxPresenter()
        affectIcons = AffectIconPresenter()
        specialSummonFx = SpecialSummonFxPresenter()
        turnBanner = TurnBannerPresenter()
        // Joey/Kaiba flip on the native 30 Hz timeline (REA phase panel: 8 intro units per tick,
        // intro runs to 0x200 = 64 ticks, 24 units of stagger per pill).
        flip = when (pack.game) {
            "joey", "kaiba" -> FlipPresenter(frameMs = 33L, frames = 64)
            else -> FlipPresenter()
        }
        mainHandler.postDelayed(phaseAnimTick, GameClock.delay(33L))
        victoryFx = VictoryFxPresenter()

        duelSeed = System.nanoTime()
        val random = Random(duelSeed)
        // Saved deck (S6/S10): validated against THIS game's pool; an
        // invalid/corrupt deck falls back to a random bundle deck with the
        // rejection reason surfaced as a toast (never silent).
        val deckPlan = DeckValidator.plan(
            DeckStore.forApp(filesDir).load(game),
            game,
            PackRepository.poolsMasks(pack.poolsBin),
            Games.bit(game),
        )
        if (!networkMode) {
            deckPlan.notice?.let { Toast.makeText(this, it, Toast.LENGTH_LONG).show() }
        }
        // Chrome bitmaps decoded off the UI thread, posted back (L35).
        executor.execute { loadChromeArt() }

        if (networkMode) {
            // LAN duel (S18/T55): the lobby already validated BOTH decks and
            // chose the starting player. The host owns the native duel; the
            // guest only renders snapshots and forwards intents. No rewards.
            val deal = lanDeal!!
            controller = when (deal.role) {
                LanRole.HOST -> PvpHostSession(
                    engine = NativeEngine,
                    localDeckIds = deal.localDeck,
                    peerDeckIds = deal.peerDeck ?: IntArray(0),
                    seed = deal.seed,
                    startingPlayer = deal.startingPlayer,
                    channel = deal.channel,
                    deliver = { runnable -> mainHandler.post(runnable) },
                    listener = this,
                )
                LanRole.GUEST -> LanGuestSession(
                    channel = deal.channel,
                    deliver = { runnable -> mainHandler.post(runnable) },
                    listener = this,
                )
            }
            Toast.makeText(this, tr("Duelo en red contra %s", peerName), Toast.LENGTH_LONG).show()
        } else {
            // T24 (S12.2): the game's own starter deck ships as the pack's
            // player.ydc (validated for this pool at load time); only packs
            // without one fall back to a random bundle deck as before.
            val playerDeck = pack.playerDeck ?: repo.opponentDeck(pack, random)
            // The opponent climbs like the original's: its DECK follows the
            // streaks and the collection percentage (OpponentChooser); replays
            // and the demo keep the seeded random deck so they stay repeatable.
            val progressStore = OpponentProgressStore.forApp(this)
            val progressNow = progressStore.load(game)
            val aiDeck = if (replayMode || demoMode) {
                repo.opponentDeck(pack, random)
            } else (if (inMatch) Match.rivalDeck else null) ?: run {
                OpponentPicker.pick(
                    repo, pack, game, collection.copiesById(),
                    PackRepository.unionMasks(
                        Games.ALL.mapNotNull { (id, _) -> runCatching { repo.load(id) }.getOrNull() }
                            .map { PackRepository.poolsMasks(it.poolsBin) },
                    ),
                    progressNow, fullDeck, random,
                ).also { if (inMatch) Match.rivalDeck = it }
            }
            controller = DuelController(
                engine = NativeEngine,
                playerDeckYdc = playerDeck,
                playerDeckIds = deckPlan.ids.let { ids ->
                    val top = intent.getIntExtra(EXTRA_TOP_CARD, 0)
                    when {
                        top == 0 -> ids
                        ids == null || ids.isEmpty() -> IntArray(40) { top }  // no saved deck: 40 copies
                        else -> ids.copyOf().also { it[0] = top }
                    }
                },
                // S19.7: the Fusion Deck travels with the saved ids; an
                // empty array for a legacy format-1 deck.
                playerFusionIds = (deckPlan as? PlayerDeckPlan.UseIds)?.fusionIds
                    ?: IntArray(0),
                aiDeckYdc = aiDeck,
                aiLevel = aiLevel,
                seed = duelSeed,
                poolsHandle = poolsHandle,
                gameOrdinal = Games.ordinal(game),
                fullDeck = fullDeck,
                startingPlayer = if (replayMode) startingPlayerSaved else startingPlayer,
                shuffleDeck = !intent.getBooleanExtra(EXTRA_NO_SHUFFLE, false),
                collectionHandle = collection.handle,
                onPersistCollection = { collection.persist() },
                executor = executor,
                deliver = { runnable -> mainHandler.post(runnable) },
                listener = this,
                demo = demoMode,
                onResult = { won ->
                    // The original does not count a surrender as a win or a loss.
                    if (!replayMode && !surrendered) progressStore.record(game, won, fullDeck)
                },
                demoGame = game,
                rewardCount = { st ->
                    if (inMatch) {
                        Match.record(st.winner)
                        if (Match.outcome == 1) MATCH_REWARD_CARDS else 0
                    } else if (st.winner == 0) {
                        DuelController.DUEL_REWARD_CARDS
                    } else {
                        0
                    }
                },
                waitBeforeRival = {
                    val begun = GameClock.now()
                    while (!dealDone && GameClock.now() - begun < 12000L) {
                        Thread.sleep(16L)
                    }
                },
            )
        }
        controller.start()
        if (intent.getBooleanExtra(EXTRA_FX_DEMO, false)) runFxDemo()
        // Verification hook for the S22 end-of-duel flow: exercising it
        // normally needs a full won duel, so `--ez victory_demo true`
        // jumps straight to the victory screen with the first collection
        // card as the revealed prize. No effect on a normal duel.
        if (intent.getBooleanExtra(EXTRA_VICTORY_DEMO, false)) {
            mainHandler.postDelayed(
                {
                    victoryWinner = 0
                    val ids = collection.copiesById().keys
                    pendingReward = intArrayOf(if (ids.isEmpty()) 0 else ids.first())
                    startVictorySequence()
                    // The prompt blocks the sequence on a real tap; the hook
                    // answers "NO" so the run is deterministic.
                    mainHandler.postDelayed(
                        { if (victoryFx.replayPending && !intent.getBooleanExtra(EXTRA_VICTORY_HOLD, false)) onReplayAnswer(false) },
                        GameClock.delay(VictoryFxPresenter.LETTERING_MS + 400L),
                    )
                },
                GameClock.delay(VICTORY_START_DELAY_MS),
            )
        }
    }

    override fun onPause() {
        if (::audioDirector.isInitialized) audioDirector.pause()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        if (::audioDirector.isInitialized) audioDirector.resume()
    }

    override fun onDestroy() {
        super.onDestroy()
        mainHandler.removeCallbacks(dealTick)
        mainHandler.removeCallbacks(bannerHider)
        mainHandler.removeCallbacks(bannerTick)
        mainHandler.removeCallbacks(cutInHider)
        mainHandler.removeCallbacks(phaseAnimTick)
        mainHandler.removeCallbacks(cutInTick)
        mainHandler.removeCallbacks(battleFxTick)
        mainHandler.removeCallbacks(cardFlipTick)
        mainHandler.removeCallbacks(fusionFxTick)
        mainHandler.removeCallbacks(destroyFxTick)
        mainHandler.removeCallbacks(activateFxTick)
        mainHandler.removeCallbacks(setFxTick)
        mainHandler.removeCallbacks(affectTick)
        mainHandler.removeCallbacks(specialSummonTick)
        mainHandler.removeCallbacks(turnBannerTick)
        mainHandler.removeCallbacks(flipTick)
        mainHandler.removeCallbacks(victoryTick)
        if (::controller.isInitialized) controller.shutdown()
        if (::audioDirector.isInitialized) audioDirector.release()
        if (poolsHandle != 0L) NativeEngine.destroyPools(poolsHandle)
        if (::collection.isInitialized) collection.close()
    }

    // ----------------------------------------------------------- layout

    /**
     * Builds the virtual 800x600 frame: original chrome bitmaps at their
     * measured positions, then transforms the whole container onto the
     * view with the full-bleed PER-AXIS scale from [FrameMapper] (L38 -
     * touch follows the transform for free) and applies the aspect lock
     * to every proportion-keeping child.
     */
    private fun buildUi() {
        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }

        frameContainer = FrameLayout(this)
        root.addView(
            frameContainer,
            frameLayout(0f, 0f, (DuelFrame.DETAIL_ART_WIDTH + DuelFrame.FIELD_ART_WIDTH).toFloat(), FrameMapper.FRAME_HEIGHT.toFloat()),
        )

        // Background tiles: detail.bmp (0,0,230x600) + fie_normal.bmp
        // (230,0,570x600) - placeholder until loadChromeArt() decodes
        // them off-thread (L35 ANR rule: no bitmap work before the
        // window is up).
        detailBg = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            setBackgroundColor(0xFF101018.toInt())
        }
        frameContainer.addView(
            detailBg,
            frameLayout(0f, 0f, DuelFrame.DETAIL_ART_WIDTH.toFloat(), FrameMapper.FRAME_HEIGHT.toFloat()),
        )
        fieldBg = FieldTransitionView(this).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            setBackgroundColor(0xFF2A3A22.toInt())
        }
        frameContainer.addView(
            fieldBg,
            frameLayout(DuelFrame.FIELD_ART_X.toFloat(), 0f, DuelFrame.FIELD_ART_WIDTH.toFloat(), FrameMapper.FRAME_HEIGHT.toFloat()),
        )

        // Card layer (Canvas): piles, zone cards, backs, counters.
        duelView = DuelView(
            this,
            art = { id -> miniArt(id) },
            statsOf = { id -> catalogById[id]?.let { it.atk to it.def } },
        )
        frameContainer.addView(
            duelView,
            frameLayout(0f, 0f, FrameMapper.FRAME_WIDTH.toFloat(), FrameMapper.FRAME_HEIGHT.toFloat()),
        )

        // Life-point widgets (T20): the digits come from the original's
        // lp_123.bmp glyph strip (one glyph per canister, right-aligned on
        // X=222 per the game's own lifepoint.txt) and the orb's liquid from
        // lp_water.bmp. NOTHING here is aspect-locked: the canisters and the
        // orb ring are painted INTO detail.bmp, which the L38 full-bleed
        // transform STRETCHES, so the runtime art must stretch with them.
        val digitLayout = DuelFrame.LifeFrame.digitLayout(intent.getStringExtra(EXTRA_GAME) ?: "yugi")
        lpOpp = LifeDigitsView(this).also { it.layout = digitLayout }
        frameContainer.addView(lpOpp, frameLayoutParams(DuelFrame.LifeFrame.digitsRect(digitLayout.topOpp, digitLayout)))
        lpMe = LifeDigitsView(this).also { it.layout = digitLayout }
        frameContainer.addView(lpMe, frameLayoutParams(DuelFrame.LifeFrame.digitsRect(digitLayout.topMe, digitLayout)))
        orbOpp = LifeOrbView(this)
        frameContainer.addView(orbOpp, frameLayoutParams(DuelFrame.LifeFrame.CRYSTAL_OPP))
        orbMe = LifeOrbView(this)
        frameContainer.addView(orbMe, frameLayoutParams(DuelFrame.LifeFrame.CRYSTAL_ME))

        // Phase pill column: the game's static pha_s_* sprites at the
        // coordinates its own phase.txt declares (x=207, 82 px per step).
        // NOT aspect-locked: the pill column is part of detail.bmp's
        // stretched panel composition.
        val pillViews = mutableListOf<ImageView>()
        val pillLabels = mutableListOf<TextView>()
        for ((i, phase) in DuelFrame.PHASE_ORDER.withIndex()) {
            val rect = DuelFrame.phasePillRect(i, intent.getStringExtra(EXTRA_GAME) ?: "yugi")
            val cx = (rect.left + rect.right) / 2f
            val cy = (rect.top + rect.bottom) / 2f
            val label = TextView(this).apply {
                text = PILL_LABELS[phase]
                setTextColor(0xFF3050C0.toInt())
                textSize = 10f
                gravity = Gravity.CENTER
                visibility = View.GONE
            }
            lockAspect(label)
            frameContainer.addView(label, frameLayout(cx - 14f, cy - 22f, 28f, 44f))
            pillLabels += label
            val image = ImageView(this).apply {
                scaleType = ImageView.ScaleType.FIT_XY
                // T36: label the canister for accessibility + UI probing
                // (the cell art carries no text once the sprite loads).
                contentDescription = PILL_LABELS[phase]
            }
            frameContainer.addView(
                image,
                frameLayout(rect.left, rect.top, rect.width, rect.height),
            )
            pillViews += image
        }
        phasePills = pillViews
        phasePillLabels = pillLabels

        // Ground Collapse: one overlay per monster zone (mine 0..4, rival 5..9), shown while blocked.
        blockedViews = (0 until 10).map { i ->
            ImageView(this).apply {
                scaleType = ImageView.ScaleType.FIT_XY
                visibility = View.GONE
            }.also { frameContainer.addView(it, frameLayoutParams(DuelFrame.zoneRect(i / 5, i % 5, true))) }
        }

        // Phase banner (original e_<code>_<b|r> art). T54/S17: the sprite is
        // blitted at its NATIVE size, centred on the MEASURED banner anchor
        // (525,300) - four captures put the settled 264x44 box at
        // x 393..656 / y 278..320 - and its pure-green matte is keyed
        // (loadColorKey). ScaleType.CENTER keeps the art 1:1: FIT_CENTER had
        // been magnifying a 264x44 sprite to fill the old 786x300 box.
        banner = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER }
        lockAspect(banner)
        frameContainer.addView(
            banner,
            frameLayout(
                PhaseBannerPresenter.CENTER_X - PhaseBannerPresenter.BOX_WIDTH / 2f,
                PhaseBannerPresenter.CENTER_Y - PhaseBannerPresenter.BOX_HEIGHT / 2f,
                PhaseBannerPresenter.BOX_WIDTH,
                PhaseBannerPresenter.BOX_HEIGHT,
            ),
        )

        // T34 (S13.3): turn-change wordmark + blue transition flash. The
        // wordmark is a drawn bitmap wordmark tinted per-cycle (no shipped
        // asset - the original renders it from a runtime glyph run); the
        // flash is a drawn band. Both sit above the phase banner.
        turnWordmark = TextView(this).apply {
            text = TURN_WORDMARK
            setTextColor(TurnBannerPresenter.PALETTE[0])
            textSize = TURN_WORDMARK_SIZE_PX
            typeface = Typeface.DEFAULT_BOLD
            // Black outline + drop shadow = the original's glyph look.
            setShadowLayer(3f, 0f, 0f, Color.BLACK)
            gravity = Gravity.CENTER
            includeFontPadding = false
            visibility = View.GONE
        }
        lockAspect(turnWordmark)
        frameContainer.addView(turnWordmark, frameLayout(150f, 336f, 650f, 60f))

        turnFlash = View(this).apply {
            setBackgroundColor(TurnBannerPresenter.FLASH_BLUE)
            visibility = View.GONE
        }
        frameContainer.addView(turnFlash, frameLayout(150f, 180f, 650f, 240f))

        // Detail panel (T20): the interior is 200 px wide (x 5..205), so the
        // panel is NOT clipped at 118 any more - that clip centred every
        // child in the left third of the marble and cut the card art. The
        // card itself is the native 200x290 at (5,66) and renders whole.
        //
        // NOTHING in the panel is aspect-locked: detail.bmp is stretched by
        // the L38 full-bleed transform, so the panel's runtime art (card,
        // name, description, divider, stats - same as the T20a life digits
        // and liquid, and the T20b pills) stretches WITH it. A locked child
        // rendered 120 of the 200 interior px wide, floating in the marble.
        val panel = FrameLayout(this).apply {
            clipChildren = true
            clipToPadding = true
        }
        frameContainer.addView(panel, frameLayout(0f, 0f, DuelFrame.DETAIL_PANEL_WIDTH.toFloat(), FrameMapper.FRAME_HEIGHT.toFloat()))
        detailCard = ImageView(this)
        panel.addView(detailCard, frameLayoutParams(DuelFrame.DETAIL_CARD))
        // T29: the panel's own stone scrollbar track (the game blits the
        // 16px track column of duel/detail/scroll_bar.bmp here; the arrows
        // in that sheet belong to the card-list dialogs and never appear
        // in the panel captures).
        detailScrollTrack = ImageView(this)
        panel.addView(detailScrollTrack, frameLayoutParams(DuelFrame.DETAIL_SCROLL_TRACK))
        detailName = TextView(this).apply {
            setTextColor(Color.YELLOW)
            setTextSize(TypedValue.COMPLEX_UNIT_PX, 13f)
            setShadowLayer(2f, 1f, 1f, Color.BLACK)
            setLineSpacing(0f, 1.4f)
            maxLines = 2
        }
        panel.addView(
            detailName,
            frameLayout(DuelFrame.DETAIL_TEXT_LEFT, DuelFrame.DETAIL_NAME_TOP, DuelFrame.DETAIL_TEXT_WIDTH, DuelFrame.DETAIL_NAME_HEIGHT),
        )
        detailDesc = TextView(this).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_PX, 11f)
            setShadowLayer(1.5f, 1f, 1f, Color.BLACK)
            setLineSpacing(0f, 1.4f)
        }
        panel.addView(
            detailDesc,
            frameLayout(
                DuelFrame.DETAIL_TEXT_LEFT, DuelFrame.DETAIL_DESC_TOP,
                DuelFrame.DETAIL_TEXT_WIDTH, DuelFrame.DETAIL_DESC_BOTTOM - DuelFrame.DETAIL_DESC_TOP,
            ),
        )
        // The game draws its own 177x1 pure-white `line.bmp` between the
        // description and the stats (measured at y=512 on captures with a
        // monster in the panel; spell cards get no divider and no line).
        detailDivider = ImageView(this).apply { visibility = View.GONE }
        panel.addView(detailDivider, frameLayoutParams(DuelFrame.DETAIL_STATS_DIVIDER))
        detailStats = TextView(this).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_PX, 11f)
            setShadowLayer(1.5f, 1f, 1f, Color.BLACK)
            // The original right-anchors the ink of this line at x=179
            // (both measured samples end there), so the box runs to 179
            // and the text is right-aligned inside it.
            gravity = Gravity.END
            visibility = View.GONE
        }
        panel.addView(
            detailStats,
            frameLayout(
                DuelFrame.DETAIL_TEXT_LEFT, DuelFrame.DETAIL_STATS_TOP,
                DuelFrame.DETAIL_STATS_RIGHT - DuelFrame.DETAIL_TEXT_LEFT, 12f,
            ),
        )

        // Own hand: full-width bottom row, horizontally scrollable.
        // T38 (S14.1): the selected card LIFTS ~60 px above the strip
        // (measured hv201: top 529 -> 469) with a celeste staple, so
        // the strip must not clip its children upward.
        handStrip = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            clipChildren = false
            clipToPadding = false
        }
        handScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            clipChildren = false
            clipToPadding = false
            addView(handStrip)
        }
        frameContainer.addView(
            handScroll,
            frameLayout(
                DuelFrame.HAND_VIEWPORT.left, DuelFrame.HAND_VIEWPORT.top,
                DuelFrame.HAND_VIEWPORT.width, DuelFrame.HAND_VIEWPORT.height,
            ),
        )
        // T42 (S14.5): the lifted card lives OUTSIDE the scroll view -
        // the HorizontalScrollView clips its content to its own top
        // edge (525) no matter the clip flags, which sliced the raised
        // card (measured: rails only visible from y525). The overlay is
        // a plain frameContainer child (full-frame bounds) holding the
        // selected card at its rect -60 px with the staple; the strip
        // slot renders invisible underneath.
        liftedCard = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            visibility = View.GONE
            isClickable = false
            isFocusable = false
        }
        frameContainer.addView(liftedCard, frameLayout(0f, 0f, 1f, 1f))
        // Joey rings the raised card with `card_waku#l` (108x153 around a 100x145 card) instead of the staple.
        liftedFrame = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            visibility = View.GONE
            isClickable = false
            isFocusable = false
        }
        frameContainer.addView(liftedFrame, frameLayout(0f, 0f, 1f, 1f))

        // Floating hint bar (attack/tribute flows keep their exact texts,
        // styled like the original's small notices).
        hintBar = TextView(this).apply {
            setTextColor(Color.YELLOW)
            setBackgroundColor(0xAA101828.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_PX, 12f)
            gravity = Gravity.CENTER
            visibility = View.GONE
        }
        lockAspect(hintBar)
        frameContainer.addView(hintBar, frameLayout(140f, 436f, 656f, 38f))
        tributeBanner = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_START
            visibility = View.GONE
        }
        lockAspect(tributeBanner)
        frameContainer.addView(tributeBanner, frameLayout(140f, 398f, 656f, 38f))

        // T36: the canister column DP/SP/M1/BP/M2/EP IS the original's
        // phase control (S13.5) - the old Principal 2 / Fin de turno
        // pair was a port invention (this corner is empty in the
        // original reference) and is removed; taps route through
        // frameContainer -> onEmptyTap -> onPillTap.

        // Cut-in overlay (T11f/S11.3): bust art + floating damage number.
        // Added BELOW the popup host (z-order rule: the interactive popup
        // host sits ABOVE the non-blocking cut-in) and it is never
        // clickable/focusable, so taps always fall through (demo mode
        // included - cut-ins may show but never block the loop).
        cutInOverlay = CutInOverlay(this) { path, key ->
            if (!::chromeArt.isInitialized) return@CutInOverlay null
            when (key) {
                CutInLayer.Key.GREEN -> chromeArt.loadColorKey(path)
                CutInLayer.Key.FLOOD -> chromeArt.loadFloodKeyed(path)
                CutInLayer.Key.PLAIN -> chromeArt.load(path)
            }
        }
        frameContainer.addView(
            cutInOverlay,
            frameLayout(0f, 0f, FrameMapper.FRAME_WIDTH.toFloat(), FrameMapper.FRAME_HEIGHT.toFloat()),
        )
        for (view in cutInOverlay.aspectViews()) lockAspect(view)

        // Popup host: contextual menus live here, inside the transform.
        // Deliberately NOT clickable: empty areas must fall through to the
        // field/hand handlers below (Android dispatches top-down and a
        // non-clickable empty ViewGroup returns false).
        popupHost = FrameLayout(this)
        frameContainer.addView(popupHost, frameLayout(0f, 0f, FrameMapper.FRAME_WIDTH.toFloat(), FrameMapper.FRAME_HEIGHT.toFloat()))
        // T36: record frame coords of every container gesture so
        // onEmptyTap can hit-test the canister column (the pill sits in
        // empty-frame space; a non-consuming listener keeps the child
        // dispatch pipeline - zones, popups - untouched).
        frameContainer.setOnTouchListener { _, e ->
            frameTapX = e.x
            frameTapY = e.y
            false
        }
        frameContainer.setOnClickListener { onEmptyTap() }

        // Demo end overlay (T9a/S9).
        demoOverlay = TextView(this).apply {
            setTextColor(Color.WHITE)
            setBackgroundColor(0xCC226622.toInt())
            textSize = 28f
            gravity = Gravity.CENTER
            visibility = View.GONE
        }
        lockAspect(demoOverlay)
        frameContainer.addView(demoOverlay, frameLayout(0f, 250f, FrameMapper.FRAME_WIDTH.toFloat(), 100f))

        // Master mute (S7/T7): persists via SharedPreferences; kept small
        // in the top-right corner (the only non-original control).
        muteButton = TextView(this).apply {
            text = "🔊"
            setBackgroundColor(0x66000000.toInt())
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_PX, 16f)
            setOnClickListener { toggleMute() }
        }
        lockAspect(muteButton)
        frameContainer.addView(muteButton, frameLayout(764f, 2f, 34f, 34f))

        // T37 (S13.6): duel-end sequence views (measured k315..k322):
        // the title wall first (revealed under everything), then the
        // slat wipe, then the lettering in its measured frame rect
        // (ink frame (169,259)-(627,334), centre x407 - the phase
        // banner's centre). Added last so the sequence covers the duel
        // screen; the system dialogs still render above it.
        victoryBg = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            visibility = View.GONE
            isClickable = false
            isFocusable = false
        }
        frameContainer.addView(
            victoryBg,
            frameLayout(0f, 0f, FrameMapper.FRAME_WIDTH.toFloat(), FrameMapper.FRAME_HEIGHT.toFloat()),
        )
        victoryWipe = VictoryWipeView(this).apply {
            visibility = View.GONE
            isClickable = false
            isFocusable = false
        }
        frameContainer.addView(
            victoryWipe,
            frameLayout(0f, 0f, FrameMapper.FRAME_WIDTH.toFloat(), FrameMapper.FRAME_HEIGHT.toFloat()),
        )
        // k315/k316: the field dims ~35% while the lettering shows -
        // added BEFORE the lettering so the dim darkens the field, not
        // the glyphs (the original's lettering stays at full brightness).
        victoryDim = View(this).apply {
            setBackgroundColor(0x59000000)
            visibility = View.GONE
            isClickable = false
            isFocusable = false
        }
        frameContainer.addView(
            victoryDim,
            frameLayout(0f, 0f, FrameMapper.FRAME_WIDTH.toFloat(), FrameMapper.FRAME_HEIGHT.toFloat()),
        )
        victoryLettering = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            visibility = View.GONE
            isClickable = false
            isFocusable = false
        }
        // NOT aspect-locked: the original's lettering is framebuffer
        // content - it must stretch with the frame like every other
        // composed layer (T23). Rect = the asset's own 467x108 at frame
        // scale, centred on x407 (407-233.5=173); ink then measures
        // ~458 frame px like k315 (a 500-wide rect overshot to 492).
        frameContainer.addView(victoryLettering, frameLayout(173f, 233f, 467f, 108f))
        // The wipe sits ABOVE dim+lettering (the slats close over them)...
        frameContainer.removeView(victoryWipe)
        frameContainer.addView(
            victoryWipe,
            frameLayout(0f, 0f, FrameMapper.FRAME_WIDTH.toFloat(), FrameMapper.FRAME_HEIGHT.toFloat()),
        )
        // ...and the wall sits above the wipe so its fade-in shows over
        // the black (k319..k321 happen AFTER k318's full black).
        frameContainer.removeView(victoryBg)
        frameContainer.addView(
            victoryBg,
            frameLayout(0f, 0f, FrameMapper.FRAME_WIDTH.toFloat(), FrameMapper.FRAME_HEIGHT.toFloat()),
        )
        // S22 victory screen: the scene script `bust_up/win.txt` lists the
        // layers in draw order with their frame rects - background, bust,
        // eyes, lettering, speech bubble, mouth - so they are added here in
        // that same order, above the wipe and the wall.
        victoryBust = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_XY; visibility = View.GONE
            isClickable = false; isFocusable = false
        }
        frameContainer.addView(victoryBust, frameLayout(0f, 0f, 504f, 600f))
        victoryEyes = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_XY; visibility = View.GONE
            isClickable = false; isFocusable = false
        }
        frameContainer.addView(victoryEyes, frameLayout(220f, 180f, 108f, 40f))
        victoryLetter = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_XY; visibility = View.GONE
            isClickable = false; isFocusable = false
        }
        frameContainer.addView(
            victoryLetter,
            frameLayout(0f, 0f, FrameMapper.FRAME_WIDTH.toFloat(), FrameMapper.FRAME_HEIGHT.toFloat()),
        )

        // S22 prize reveal views (hidden until the PRIZE phase).
        prizeCaption = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER; visibility = View.GONE
            isClickable = false; isFocusable = false
        }
        frameContainer.addView(prizeCaption, frameLayout(134f, 140f, 532f, 77f))
        prizeCard = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER; visibility = View.GONE
            isClickable = false; isFocusable = false
        }
        frameContainer.addView(prizeCard, frameLayout(300f, 255f, 198f, 288f))
        prizeName = TextView(this).apply {
            setTextColor(Color.YELLOW); textSize = 16f; gravity = Gravity.CENTER
            visibility = View.GONE
        }
        frameContainer.addView(prizeName, frameLayout(250f, 225f, 300f, 30f))
        prizeNuevo = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER; visibility = View.GONE
            isClickable = false; isFocusable = false
        }
        frameContainer.addView(prizeNuevo, frameLayout(329f, 379f, 139f, 45f))
        prizeView = PrizeView(this).apply {
            visibility = View.GONE
            isFocusable = false
            setOnClickListener {
                if (victoryFx.prizeWaiting) {
                    victoryFx.releasePrize()
                    mainHandler.removeCallbacks(victoryTick)
                    mainHandler.post(victoryTick)
                }
            }
        }
        frameContainer.addView(
            prizeView,
            frameLayout(0f, 0f, FrameMapper.FRAME_WIDTH.toFloat(), FrameMapper.FRAME_HEIGHT.toFloat()),
        )
        joeySummonView = JoeySummonView(this).apply {
            visibility = View.GONE
            isFocusable = false
            isClickable = false
        }
        frameContainer.addView(
            joeySummonView,
            frameLayout(0f, 0f, FrameMapper.FRAME_WIDTH.toFloat(), FrameMapper.FRAME_HEIGHT.toFloat()),
        )
        // S22 replay prompt dialog: ONE bitmap ships the whole window with
        // its Spanish question and both framed labels
        // (`deck_c/replay_s/w_replay_q.bmp`, 386x88, magenta outline matte).
        // Template match against the capture at 15.20 s: MAE 10.33 at
        // design (207,384); the label boxes sit at (314,440) 75x19 and
        // (409,440) 77x19 (asset columns 107 and 202, row 56).
        replayDialog = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_XY; visibility = View.GONE
            isClickable = false; isFocusable = false
        }
        // Kaiba/Joey ship larger windows (409x135, 464x166): the reference centres them on
        // (400,428) / (400,460) and puts the buttons at the offsets of dlg_replayq_{yes,no}.txt.
        // Each row: window x,y,w,h then yes x,y,w,h then no x,y,w,h, in frame px.
        val q = when (intent.getStringExtra(EXTRA_GAME)) {
            "kaiba" -> floatArrayOf(196f, 361f, 409f, 135f, 319f, 457f, 70f, 20f, 412f, 457f, 70f, 20f)
            "joey" -> floatArrayOf(168f, 377f, 464f, 166f, 326f, 484f, 68f, 26f, 414f, 484f, 68f, 26f)
            else -> floatArrayOf(207f, 384f, 386f, 88f, 314f, 440f, 75f, 19f, 409f, 440f, 77f, 19f)
        }
        frameContainer.addView(replayDialog, frameLayout(q[0], q[1], q[2], q[3]))
        replayYes = replayChoiceArea { onReplayAnswer(true) }
        frameContainer.addView(replayYes, frameLayout(q[4], q[5], q[6], q[7]))
        replayNo = replayChoiceArea { onReplayAnswer(false) }
        frameContainer.addView(replayNo, frameLayout(q[8], q[9], q[10], q[11]))
        // "GUARDAR" window, positions measured on the capture (2026-11-12_06-36-37):
        // window (207,190), list box (278,234 .. 497,338), name field
        // (276,347 .. 503,366), GUARDAR (345,377) and CANCELAR (430,377), 75x20 each.
        replaySaveWindow = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_XY; visibility = View.GONE
            isClickable = true; isFocusable = false
        }
        // Per game (reference deck_file_dialog RECTS + dlg_replay_*.txt): window centred on 800x600, then
        // list, name field, GUARDAR and CANCELAR as x,y,w,h in frame px.
        val sv = when (intent.getStringExtra(EXTRA_GAME)) {
            "kaiba" -> floatArrayOf(206f, 189f, 387f, 222f, 282f, 235f, 212f, 100f, 282f, 347f, 224f, 18f, 372f, 377f, 94f, 19f, 451f, 377f, 70f, 19f)
            "joey" -> floatArrayOf(226f, 158f, 347f, 284f, 278f, 232f, 222f, 96f, 276f, 345f, 232f, 18f, 321f, 377f, 93f, 20f, 421f, 377f, 93f, 20f)
            else -> floatArrayOf(207f, 190f, 386f, 221f, 280f, 236f, 214f, 100f, 276f, 347f, 227f, 19f, 345f, 377f, 75f, 20f, 430f, 377f, 75f, 20f)
        }
        frameContainer.addView(replaySaveWindow, frameLayout(sv[0], sv[1], sv[2], sv[3]))
        // The saved replays: scrollable, a tap copies the name into the field.
        replaySaveRows = android.widget.LinearLayout(this).apply { orientation = android.widget.LinearLayout.VERTICAL }
        replaySaveList = android.widget.ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            visibility = View.GONE
            addView(replaySaveRows)
        }
        frameContainer.addView(replaySaveList, frameLayout(sv[4], sv[5], sv[6], sv[7]))
        replaySaveName = android.widget.EditText(this).apply {
            setBackgroundColor(Color.TRANSPARENT)
            setTextColor(if (intent.getStringExtra(EXTRA_GAME) == "joey") Color.rgb(24, 24, 24) else Color.WHITE)
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 14f)
            setSingleLine(true)
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_DONE or
                android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI
            filters = arrayOf(android.text.InputFilter.LengthFilter(ReplayName.MAX_LENGTH))
            setPadding(4, 0, 4, 0)
            visibility = View.GONE
            setOnEditorActionListener { _, _, _ -> confirmReplaySave(); true }
        }
        frameContainer.addView(replaySaveName, frameLayout(sv[8], sv[9], sv[10], sv[11]))
        replaySaveOk = replayChoiceArea { confirmReplaySave() }
        frameContainer.addView(replaySaveOk, frameLayout(sv[12], sv[13], sv[14], sv[15]))
        replaySaveCancel = replayChoiceArea { closeReplaySave(); afterReplayPrompt(false) }
        frameContainer.addView(replaySaveCancel, frameLayout(sv[16], sv[17], sv[18], sv[19]))
        // S22 victory bubble overlay: last in the 800x600 layer order, above
        // the bust. Frame rect (346,35) from `bust_up/win.txt` (`346035`).
        victoryBubble = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER; visibility = View.GONE
            isClickable = false; isFocusable = false
        }
        frameContainer.addView(victoryBubble, frameLayout(346f, 35f, 417f, 224f))
        // The talking mouth sits on top of everything (24x24 at 256,232).
        victoryMouth = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_XY; visibility = View.GONE
            isClickable = false; isFocusable = false
        }
        frameContainer.addView(victoryMouth, frameLayout(256f, 232f, 24f, 24f))

        setContentView(root)
        // Coming from the janken screen: blinds dissolve (no-op otherwise).
        root.post {
            // ... then the original's board dim + "COMENZAR DUELO" beat.
            if (BlindsTransition.play(this) && ::chromeArt.isInitialized) {
                DuelStartOverlay.play(this, chromeArt)
                beginDeal()
            } else {
                // No opening deal on this path: release the rival pump.
                dealDone = true
            }
        }
        // Full-bleed per-axis scale (L38), applied ONCE per laid-out size
        // (L35 ANR rule: no invalidate->layout->invalidate cycle - setting
        // scale/translation never requests layout, and the size guard
        // makes the application idempotent).
        root.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
            if (v === root) applyFrameTransform(root)
        }
    }

    /**
     * One-shot frame transform per view size; never a layout cycle.
     *
     * L38 FULL-BLEED: per-axis scale (sx horizontally, sy vertically)
     * with the content origin AT the screen origin - translation stays
     * 0,0 (the letterbox offsets are gone with the spec change), so the
     * two background ImageViews and the DuelView canvas stretch to cover
     * the entire screen. Then the aspect counter (= sy/sx) is
     * (re)applied to every [lockAspect]-ed child so it keeps its
     * original proportions: net scale becomes uniform `sy`
     * (counter*sx horizontally, 1*sy vertically), while positions keep
     * their frame-coord layout params (centers stretch proportionally).
     */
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
            view.scaleX = aspectCounter
            view.scaleY = 1f
        }
        duelView.aspectCounter = aspectCounter
        transformedForWidth = w
        transformedForHeight = h
    }

    /**
     * L38 aspect lock: keep this child's original proportions inside the
     * non-uniformly scaled container. The container maps frame x by sx
     * and frame y by sy; `scaleX = sy/sx` (pivot defaults to the view's
     * center) makes the NET x-scale `counter*sx = sy`, uniform with the
     * y-scale, so the element renders exactly like the uniform-sy
     * baseline while its position stretches proportionally.
     *
     * Persistent views are registered and re-applied whenever the size
     * changes; dynamic views (hand cards re-created per state publish,
     * popup wrappers) pass `register = false` and take the counter that
     * is current at creation - they are re-created on the next publish /
     * popup cycle, so a mid-session size change only leaves them stale
     * until then (activity recreation re-runs everything anyway).
     */
    private fun lockAspect(view: View, register: Boolean = true) {
        if (register && view !in aspectLocked) aspectLocked += view
        view.scaleX = aspectCounter
        view.scaleY = 1f
    }

    /**
     * Frame-coordinate placement: (left, top) position PLUS the view's
     * SIZE in frame px - never right/bottom. The previous 4-arg
     * `frameLayoutParams(left, top, right, bottom)` invited passing a
     * WIDTH as `right` (the L34 root cause that squeezed the field-art
     * view to 340 px with FIT_XY distorting fie_normal); the size-based
     * signature makes that class of bug impossible.
     */
    private fun frameLayout(left: Float, top: Float, width: Float, height: Float) =
        FrameLayout.LayoutParams(width.toInt().coerceAtLeast(1), height.toInt().coerceAtLeast(1)).apply {
            leftMargin = left.toInt()
            topMargin = top.toInt()
        }

    /** Placement from a measured [FrameRect] (left/top/right/bottom). */
    private fun frameLayoutParams(rect: FrameRect) =
        frameLayout(rect.left, rect.top, rect.width, rect.height)

    /**
     * Chrome bitmaps decoded on the executor (L35 ANR rule: no bulk
     * bitmap decode on the UI thread before/while the first frame
     * renders), then applied on the UI thread.
     */
    private fun loadChromeArt() {
        val detail = chromeArt.load("duel/detail/detail")
        // S9: the exe's terrain table (terrain.cpp:15-21) -> the shipped field art.
        val terrains = listOf(
            0 to "fie_normal", 329 to "fie_mori", 330 to "fie_kouya",
            331 to "fie_yama", 332 to "fie_sougen", 333 to "fie_umi", 334 to "fie_yami",
        )
        val fieldArtMap = terrains.mapNotNull { (id, name) ->
            chromeArt.load("duel/field/$name")?.let { id to it }
        }.toMap()
        fieldArt = fieldArtMap
        fieldIntermediate = chromeArt.load("duel/field/fie_eff")
        // S6/T5 + T11: the duel/list scripts name the frames differently per
        // game: Yugi/Joey use list_grave*/list_select*, Kaiba uses
        // waku_boti_jibu/aite and waku_sentaku_b/r; scroll art is
        // scroll_bar/box, Joey's grave_bar_*/grave_box_* or Kaiba's line_bar.
        fun firstArt(vararg paths: String): Bitmap? =
            paths.firstNotNullOfOrNull { chromeArt.loadAutoKeyed(it) }
        graveFrames = listOf(
            firstArt("duel/list/list_grave0", "duel/list/waku_boti_jibu"),
            firstArt("duel/list/list_grave1", "duel/list/waku_boti_aite"),
        )
        graveScrollBars = listOf(
            firstArt("duel/list/scroll_bar", "duel/list/grave_bar_jibu", "duel/list/line_bar"),
            firstArt("duel/list/scroll_bar", "duel/list/grave_bar_aite", "duel/list/line_bar"),
        )
        graveScrollBoxes = listOf(
            firstArt("duel/list/scroll_box", "duel/list/grave_box_jibu"),
            firstArt("duel/list/scroll_box", "duel/list/grave_box_aite"),
        )
        // sele_box is absent in the yugi pack; its list_scroll.txt names the
        // plain scroll_box instead, so use that as the chooser highlight.
        reviveFrames = listOf(
            firstArt("duel/list/list_select0", "duel/list/waku_sentaku_b"),
            firstArt("duel/list/list_select1", "duel/list/waku_sentaku_r"),
        )
        reviveSelectBox = firstArt("duel/list/sele_box", "duel/list/scroll_box")
        // select_scroll.txt: Yugi scroll_bar/scroll_box, Kaiba line_bar (no
        // box), Joey no bar + sele_box cursor.
        reviveScrollBar = firstArt("duel/list/scroll_bar", "duel/list/line_bar")
        reviveScrollBox = firstArt("duel/list/sele_box", "duel/list/scroll_box")
        val field = fieldArtMap[0]
        val crystal = chromeArt.load("duel/life/lp_crystal")
        // The digit strip is red-matted in Yugi/Kaiba and green-matted in Joey.
        val digits = if ((chromeArt.load("duel/life/lp_123")?.getPixel(0, 0) ?: 0) and 0xFFFFFF == 0x00FF00) {
            chromeArt.loadColorKey("duel/life/lp_123")
        } else {
            chromeArt.loadRedKeyed("duel/life/lp_123")
        }
        val water = chromeArt.load("duel/life/lp_water")
        val line = chromeArt.load("duel/detail/line")
        // T29: only the left 16px track column of scroll_bar.bmp is valid
        // panel content; its right side is the dialog arrows on a black
        // matte. Black key first (the track itself has zero pure-black
        // pixels), then crop.
        val scrollTrack = chromeArt
            .loadKeyed("duel/detail/scroll_bar", Color.BLACK)
            ?.let { if (it.width > 16) Bitmap.createBitmap(it, 0, 0, 16, it.height) else it }
        // T31: pile chassis art (green matte), the cast-shadow sheet
        // (white matte), and the T30 bitmap-font sheets (all shipped on
        // the game's standard green-gray matte (141,179,40), measured
        // byte-identical across the three games).
        val FONT_MATTE = 0xFF8DB328.toInt()
        // T39 (S14.2, L77): ATK/DEF digits render WHITE (the original's
        // `duel_fontm`); the celeste `_b` and red `_r` sheets are
        // reserved for MODIFIED values - the engine state does not
        // expose stat modifiers yet, so every stat is unmodified (the
        // slash comes from fontm's own cell 10).
        val FONT_WHITE = "duel/font/duel_fontm"
        val sheetArt = DuelView.SheetArt(
            deck = chromeArt.loadColorKey("duel/card/deck"),
            grave = chromeArt.loadColorKey("duel/card/grave"),
            shadow = chromeArt.loadKeyed("duel/card/deck_shadow", Color.WHITE),
            statsAtk = chromeArt.loadKeyed(FONT_WHITE, FONT_MATTE),
            statsDef = chromeArt.loadKeyed(FONT_WHITE, FONT_MATTE),
            statsSlash = chromeArt.loadKeyed(FONT_WHITE, FONT_MATTE),
            counts = chromeArt.loadKeyed("duel/font/duel_fonts", FONT_MATTE),
            joeyPiles = pack.game == "joey",
            raceIcons = if (pack.game == "joey") chromeArt.loadKeyed("duel/card/icon_syuzoku", Color.rgb(85, 255, 0)) else null,
            excluded = when (pack.game) {
                "kaiba" -> listOf("duel/card/jyogai_ji1", "duel/card/jyogai_ai1").map { chromeArt.loadColorKey(it) }
                "joey" -> listOf("duel/card/jyogai_ji1", "duel/card/jyogai_ai1").map { chromeArt.load(it) }
                else -> emptyList()
            },
            excludedCenter = when (pack.game) {
                "kaiba" -> listOf(760 to 298, 290 to 302)
                "joey" -> listOf(762 to 308, 292 to 292)
                else -> emptyList()
            },
            excludedAnchor = if (pack.game == "joey") listOf(34 to 13, 39 to 13) else emptyList(),
            // T32 (S13.1): battle motion art - red damage digits (green
            // matte), the impact sprite and the shipped 7-frame
            // explosion (alpha PNGs). The explosion ships complete or
            // not at all (missing frames would stutter mid-blend).
            damageDigits = chromeArt.loadColorKey("duel/font/damage00"),
            atkEff = chromeArt.load("duel/effect/atk_eff"),
            atkIcon = chromeArt.loadColorKey("duel/effect/atk_icon"),
            atkIcon2 = chromeArt.loadColorKey("duel/effect/atk_icon2"),
            dmgRef = chromeArt.load("duel/effect/dmg_ref"),
            expl = (1..7).map { chromeArt.load("duel/effect/expl$it") }
                .filterNotNull()
                .takeIf { frames -> frames.size == 7 },
            // The rainbow the normal summon scrolls over the card.
            summonRainbow = chromeArt.load("duel/effect/eff_rainbow"),
        )
        // S21.7 (L101/L103): the fusion animation art - the violet spiral,
        // the white ring and the six sparkle frames, in manifest order.
        val fusionUzu = chromeArt.load("duel/effect/fusion_uzu")
        val fusionCir = chromeArt.load("duel/effect/fusion_cir")
        // The sparkle art ships on a BLACK matte (measured device capture:
        // un-keyed they drew as black diamonds), so they are black-keyed.
        val fusionSparkles = listOf("a1", "a2", "a3", "b1", "b2", "b3")
            .mapNotNull { chromeArt.loadKeyed("duel/effect/fu_kira_$it", Color.BLACK) }
        // S15.3/T47: the four activation ray layers (alpha PNGs).
        val koukaBlueUpper = chromeArt.load("duel/effect/kouka_ue_b")
        val koukaBlueLower = chromeArt.load("duel/effect/kouka_sita_b")
        val koukaYellowUpper = chromeArt.load("duel/effect/kouka_ue_y")
        val koukaYellowLower = chromeArt.load("duel/effect/kouka_sita_y")
        // The coin toss: green-keyed spin strip, alpha sheets, plus the glint band and its disc mask.
        val coinRot = chromeArt.loadColorKey("duel/effect/coin_rotate")
        val coinSha = chromeArt.load("duel/effect/coin_sha")
        val coinRip = chromeArt.load("duel/effect/coin_ripple")
        val coinKir = chromeArt.load("duel/effect/coin_kirari")
        val coinRef = chromeArt.load("duel/effect/coin_ref")
        val coinMask = chromeArt.load("duel/effect/coin_mask")
        // Approximate dice / vija overlays: the real dice.txt and vija.txt sheets.
        // BMP sheets sit on the green matte; the PNG sheets already carry alpha.
        val diceSheets = buildMap {
            put("effect/dice_random.png", chromeArt.loadColorKey("duel/effect/dice_random"))
            put("effect/dice_shadow.png", chromeArt.load("duel/effect/dice_shadow"))
            put("effect/dice_ani_2453.png", chromeArt.loadColorKey("duel/effect/dice_ani_2453"))
            put("effect/dice_ani_5621.png", chromeArt.loadColorKey("duel/effect/dice_ani_5621"))
            put("effect/dice_dci_sha.png", chromeArt.load("duel/effect/dice_dci_sha"))
            for (n in 1..6) put("effect/dice_decide$n.png", chromeArt.loadColorKey("duel/effect/dice_decide$n"))
        }
        val vijaSheets = buildMap {
            for (name in listOf("vija_moji_iro", "vija_moji_mask", "vija_skel")) {
                put("effect/$name.png", chromeArt.loadColorKey("duel/effect/$name"))
            }
            for (name in listOf("vija_moji_smo", "vija_smoke")) {
                put("effect/$name.png", chromeArt.load("duel/effect/$name"))
            }
        }
        // S15.2/T75: the set flash + the star specks (green-matte art).
        // The deck shuffle: the Spanish panel `deck_shuf_waku_s` and the five green-matte deck frames.
        val shufflePanel = chromeArt.load("duel/effect/deck_shuf_waku_s")
        val shuffleFrames = (1..5).mapNotNull { chromeArt.loadColorKey("duel/effect/deck_shuf$it") }
        val setFlashYellow = chromeArt.loadColorKey("duel/effect/eff_set_y")
        // S24: sacrifice.txt's card highlight over each offered tribute zone.
        val tributeHighlight = chromeArt.loadColorKey("duel/effect/card_pika_h")
        val breakShine = chromeArt.loadColorKey("duel/effect/shine")
        val setFlashBlue = chromeArt.loadColorKey("duel/effect/eff_set_b")
        // The set family ships on the pure-green matte the RE notes measured
        // for the effect art (`#00FF00`), so both the flash and the stars
        // are green-keyed.
        val starsYellow = listOf("eff_star0_y", "eff_star1_y")
            .mapNotNull { chromeArt.loadColorKey("duel/effect/$it") }
        val starsBlue = listOf("eff_star0_b", "eff_star1_b")
            .mapNotNull { chromeArt.loadColorKey("duel/effect/$it") }
        // S15.6/T77: the affect badges.
        val icoEquip = chromeArt.loadColorKey("duel/effect/ico_equip")
        val icoConti = chromeArt.loadColorKey("duel/effect/ico_conti")
        val icoField = chromeArt.loadColorKey("duel/effect/ico_field")
        // S15.5/T78: the special summon swirl frames.
        val spSumAttack = (1..4).mapNotNull { chromeArt.load("duel/effect/sp_sum_a$it") }
        val spSumDefense = (1..4).mapNotNull { chromeArt.load("duel/effect/sp_sum_d$it") }
        mainHandler.post {
            duelView.setSheetArt(sheetArt)
            duelView.setFusionArt(fusionUzu, fusionCir, fusionSparkles)
            duelView.setActivateArt(
                koukaBlueUpper, koukaBlueLower, koukaYellowUpper, koukaYellowLower,
            )
            duelView.setCoinArt(coinRot, coinSha, coinRip, coinKir, coinRef, coinMask)
            duelView.setDiceArt(diceSheets)
            duelView.setVijaArt(vijaSheets)
            duelView.setSetArt(setFlashYellow, setFlashBlue, starsYellow, starsBlue)
            duelView.setTributeArt(tributeHighlight)
            duelView.setBreakArt(breakShine)
            duelView.setShuffleArt(shufflePanel, shuffleFrames)
            duelView.setAffectArt(icoEquip, icoConti, icoField)
            duelView.setSpecialSummonArt(spSumAttack, spSumDefense)
            applyChromeArt(detail, field, crystal, digits, water, line, scrollTrack)
        }
    }

    private fun applyChromeArt(
        detail: Bitmap?,
        field: Bitmap?,
        crystal: Bitmap?,
        digits: Bitmap?,
        water: Bitmap?,
        line: Bitmap?,
        scrollTrack: Bitmap? = null,
    ) {
        detailScrollTrack.setImageBitmap(scrollTrack)
        detailBg.setImageBitmap(detail)
        if (detailBg.drawable == null) detailBg.setBackgroundColor(0xFF101018.toInt())
        fieldBg.setImageBitmap(field)
        if (fieldBg.drawable == null) fieldBg.setBackgroundColor(0xFF2A3A22.toInt())
        for (digitsView in arrayOf(lpOpp, lpMe)) digitsView.setStrip(digits)
        for (orbView in arrayOf(orbOpp, orbMe)) orbView.setArt(crystal, water)
        // line.bmp is 177x1 pure white; FALLBACK to a drawn white line so the
        // divider exists even when the pack art has not loaded yet.
        if (line != null) {
            detailDivider.setImageBitmap(line)
        } else {
            detailDivider.setBackgroundColor(Color.WHITE)
        }
        muteButton.text = if (audioDirector.muted) "🔇" else "🔊"
    }

    // ------------------------------------------------------ interaction

    /** Popup item dispatch - every id maps to an UNCHANGED controller call. */
    private fun onPopupAction(item: PopupItem) {
        if (!item.enabled) return
        dismissPopup()
        when (item.id) {
            PopupPresenter.ACTION_SUMMON -> onSummonClicked()
            PopupPresenter.ACTION_SET_MONSTER -> onSetMonsterClicked()
            PopupPresenter.ACTION_SET_ST -> controller.setSpellTrap(selectedHandIndex)
            PopupPresenter.ACTION_ACTIVATE -> onActivateClicked()
            PopupPresenter.ACTION_ATTACK -> onAttackClicked()
            PopupPresenter.ACTION_ACTIVATE_MONSTER -> onActivateMonsterClicked(popupMonsterZone)
            PopupPresenter.ACTION_CHANGE -> {
                changeMode = true
                attackMode = false
                refreshHint()
            }
            PopupPresenter.ACTION_MAIN2 -> {
                controller.enterMain2()
                exitModes()
            }
            PopupPresenter.ACTION_END_TURN -> {
                controller.endTurn()
                clearSelection()
            }
            PopupPresenter.ACTION_RESOLVE_WINDOW -> controller.resolveWindow()
            PopupPresenter.ACTION_ACTIVATE_SELF -> activateSelfWindow()
            // S21.2: Polymerization opens the chooser of the fusions the
            // ENGINE reports as legal right now.
            FusionPresenter.ACTION_FUSION -> showFusionChooser()
            // S21.6: confirm/cancel the manual material step.
            FUSION_EXEC -> executeFusion()
            FUSION_CANCEL -> cancelFusionSelection()
            "direct" -> {
                // L67c: this item had NO dispatch - tapping Directo did
                // nothing at all (the pre-existing "combat is broken"
                // report). targetZone -1 is the documented direct attack.
                if (attackFromZone >= 0) {
                    armBattleFx(attackFromZone, -1)
                    controller.attack(attackFromZone, -1)
                }
                exitModes()
            }
            else -> if (handleRitualRow(item.id) || handleRescueRow(item.id) || handleCoinRow(item.id) || handleActivationOptionRow(item.id) || handleRaceRow(item.id)) {
                // a Tribute of a ritual spell / activation option
            } else if (item.id.startsWith("$ACTION_ACTIVATE_SET:")) {
                val zone = item.id.substringAfterLast(':').toInt()
                val cardId = state?.st?.getOrNull(0)?.getOrNull(zone)?.id
                // DNA Surgery / The Regulation of Tribe name a Type before they flip.
                if (cardId != null && RacePickPresenter.needsRace(cardId)) showRacePage(zone, 0) else controller.activateSet(zone)
            } else if (item.id.startsWith("${PopupPresenter.ACTION_ACTIVATE_TRAP}:")) {
                activateTrapFromWindow(item.id.substringAfterLast(':').toInt())
            } else if (item.id.startsWith("${PopupPresenter.ACTION_ACTIVATE_RESPONSE}:")) {
                activateResponseFromWindow(item.id.substringAfterLast(':').toInt())
            } else if (item.id.startsWith(RIGRAS_HAND_PICK_PREFIX)) {
                // D12: the picked OTHER-hand card rides the existing flip action.
                controller.chooseFlipTarget(rigrasHandChoice(item.id.substringAfter(RIGRAS_HAND_PICK_PREFIX).toInt()))
            } else if (RevivePresenter.parsePick(item.id) != null) {
                // Monster Reborn, step 2: the position of the picked monster.
                val (index, side) = RevivePresenter.parsePick(item.id)!!
                popupMonsterZone = -1
                originalDialog.showMessage(DialogText.POSITION) {
                    // Same framed panel as the target step (no thumbnails:
                    // these rows are the two position choices).
                    showRevivePick(RevivePresenter.positions(index, side))
                }
            } else if (RevivePresenter.parsePosition(item.id) != null) {
                val code = RevivePresenter.parsePosition(item.id)!!
                // D12: Spear Cretin answers a self window; Monster Reborn
                // keeps the existing activateSpell(selectedHandIndex, code).
                if (reviveSelfTrigger) controller.activateSelf(code)
                else controller.activateSpell(selectedHandIndex, code)
                reviveSelfTrigger = false
            } else {
                // S21.2/S21.6: a chooser row carries the result and the
                // engine's suggested materials; it now opens the manual
                // material step instead of summoning straight away.
                val fusion = FusionPresenter.parseRow(item.id)
                if (fusion != null) startFusionSelection(fusion.first, fusion.second)
            }
        }
    }

    /**
     * "Activar" on a hand spell. Monster Reborn first asks which monster of
     * either graveyard to revive, then its position (the original's two
     * prompts); every other spell activates straight away.
     */
    /** The field pick in progress (null = none). */
    private var pickRequest: FieldPick.Request? = null

    private fun startFieldPick(request: FieldPick.Request) {
        if (request.targets.isEmpty()) return
        dismissPopup()
        originalDialog.showMessage(request.message) {
            pickRequest = request
            duelView.setPickTargets(request.targets)
            refreshHint()
        }
    }

    private fun clearFieldPick() {
        pickRequest = null
        duelView.setPickTargets(emptyList())
        refreshHint()
    }

    /**
     * A trap picked in the attack window. Reinforcements and Castle Walls ask
     * which own monster gets the bonus; Two-Pronged Attack asks for the three
     * monsters, one after another; every other trap activates at once.
     */
    private fun activateTrapFromWindow(trapZone: Int) {
        val st = state ?: return
        val cardId = st.st.getOrNull(0)?.getOrNull(trapZone)?.id
        when {
            cardId in PickPresenter.BOOST_IDS -> startFieldPick(
                FieldPick.Request(
                    DialogText.DESIGNATE_TARGET,
                    FieldPick.monsters(st, rival = false),
                    cancelable = false,
                    windowBound = true,
                ) { ref -> controller.activateTrap(trapZone, PickPresenter.boostChoice(ref.zone)) },
            )
            cardId == PickPresenter.TWO_PRONGED_ID -> startFieldPick(
                FieldPick.Request(
                    DialogText.DESIGNATE_FIRST_OWN,
                    FieldPick.monsters(st, rival = false),
                    cancelable = false,
                    windowBound = true,
                ) { a ->
                    startFieldPick(
                        FieldPick.Request(
                            DialogText.DESIGNATE_SECOND_OWN,
                            FieldPick.monsters(st, rival = false, skip = setOf(a)),
                            cancelable = false,
                            windowBound = true,
                        ) { b ->
                            startFieldPick(
                                FieldPick.Request(
                                    DialogText.DESIGNATE_RIVAL_TO_DESTROY,
                                    FieldPick.monsters(st, own = false),
                                    cancelable = false,
                                    windowBound = true,
                                ) { c ->
                                    controller.activateTrap(
                                        trapZone,
                                        PickPresenter.twoProngedChoice(a.zone, b.zone, c.zone),
                                    )
                                },
                            )
                        },
                    )
                },
            )
            else -> controller.activateTrap(trapZone)
        }
    }

    private var ritualCandidates: List<RitualPickPresenter.Candidate> = emptyList()
    private var ritualPicked: Set<Pair<Boolean, Int>> = emptySet()
    private var ritualLevel = 0
    private var ritualHand = -1

    private fun startRitualPick(st: DuelState, hand: Int, level: Int, monsterId: Int) {
        val name = { id: Int -> catalogById[id]?.name ?: "#$id" }
        val field = st.mon.getOrNull(0).orEmpty().mapIndexedNotNull { zone, monster ->
            monster?.let {
                RitualPickPresenter.Candidate(true, zone, catalogById[it.id]?.level ?: 0, name(it.id))
            }
        }
        val inHand = st.hand.getOrNull(0).orEmpty().mapIndexedNotNull { index, id ->
            val card = catalogById[id]
            if (index == hand || id == monsterId || card == null || !PopupPresenter.isMonster(card)) {
                null
            } else {
                RitualPickPresenter.Candidate(false, index, card.level, name(id))
            }
        }
        ritualCandidates = field + inHand
        ritualPicked = emptySet()
        ritualLevel = level
        ritualHand = hand
        showRitualRows()
    }

    private fun showRitualRows() {
        val rows = RitualPickPresenter.rows(ritualCandidates, ritualPicked)
        if (rows.isEmpty()) return
        val gathered = RitualPickPresenter.total(ritualCandidates, ritualPicked)
        popupMonsterZone = -1
        originalDialog.showMessage(
            "${DialogText.DESIGNATE_TARGET} (Nivel $gathered/$ritualLevel)",
        ) { showPopup(FrameRect(300f, 240f, 480f, 360f), rows) }
    }

    /** A popup row of the ritual Tribute chooser; true when [id] was one. */
    private fun handleRitualRow(id: String): Boolean {
        val pick = RitualPickPresenter.parse(id) ?: return false
        ritualPicked = ritualPicked + pick
        if (RitualPickPresenter.total(ritualCandidates, ritualPicked) >= ritualLevel) {
            controller.activateSpell(ritualHand, RitualPickPresenter.choice(ritualPicked))
        } else {
            showRitualRows()
        }
        return true
    }

    /** "Activar" on an own monster: point at the monsters to offer, then activate. */
    private fun onActivateMonsterClicked(zone: Int) {
        val st = state ?: return
        val count = st.canAct.monsterActivatable[zone] ?: return
        if (st.mon.getOrNull(0)?.getOrNull(zone)?.id in CoinPresenter.CALL_IDS) {
            // Time Wizard / Goddess of Whim: call Heads or Tails before the toss.
            popupMonsterZone = -1
            originalDialog.showMessage(tr("Elige Cara o Cruz.")) {
                showPopup(FrameRect(300f, 240f, 480f, 360f), CoinPresenter.rows(zone))
            }
            return
        }
        if (st.mon.getOrNull(0)?.getOrNull(zone)?.id in PickPresenter.EQUIP_RIVAL_IDS) {
            // Relinquished / Restrict: choose the rival monster to take as an equip.
            val targets = FieldPick.monsters(st, own = false)
            if (targets.isNotEmpty()) {
                startFieldPick(
                    FieldPick.Request(DialogText.DESIGNATE_TARGET, targets, cancelable = true, windowBound = false) { ref ->
                        controller.activateMonster(zone, 1 + ref.zone)
                    },
                )
            }
            return
        }
        if (count == 0 && st.canAct.rescuePool.isNotEmpty()) {
            // A rescue monster: choose which destroyed monster comes back.
            popupMonsterZone = -1
            originalDialog.showMessage(DialogText.DESIGNATE_TARGET) {
                showPopup(
                    FrameRect(300f, 240f, 480f, 360f),
                    RescuePickPresenter.rows(zone, st.canAct.rescuePool) { id -> catalogById[id]?.name ?: "#$id" },
                )
            }
            return
        }
        pickOfferedMonsters(zone, count, emptyList())
    }

    /** A popup row of the Heads/Tails call; true when [id] was one. */
    private fun handleCoinRow(id: String): Boolean {
        val (zone, call) = CoinPresenter.parse(id) ?: return false
        controller.activateMonster(zone, CoinPresenter.choice(call))
        return true
    }

    /** A popup row of the 1448/962 activation option picker; true when [id] was one. */
    private fun handleActivationOptionRow(id: String): Boolean {
        val (_, option) = ActivationOptionPresenter.parse(id) ?: return false
        onActivateClicked(option)
        return true
    }

    /** A row of the Type chooser (DNA Surgery / The Regulation of Tribe); true when [id] was one. */
    private fun handleRaceRow(id: String): Boolean {
        RacePickPresenter.parse(id)?.let { (zone, race) ->
            controller.activateSet(zone, race)
            return true
        }
        RacePickPresenter.parsePage(id)?.let { (zone, page) ->
            showRacePage(zone, page)
            return true
        }
        return false
    }

    private fun showRacePage(zone: Int, page: Int) {
        popupMonsterZone = -1
        showPopup(FrameRect(300f, 240f, 480f, 360f), RacePickPresenter.rows(zone, page))
    }

    /** A popup row of the rescue chooser; true when [id] was one. */
    private fun handleRescueRow(id: String): Boolean {
        val (zone, index) = RescuePickPresenter.parse(id) ?: return false
        controller.activateMonster(zone, RescuePickPresenter.choice(index))
        return true
    }

    /**
     * S23 (L188): "Activar" on a response window. Seven Tools of the Bandit
     * pays its 1000 LP at activation, so it answers at once; Magic Jammer
     * costs a CHOSEN discard, so the human first picks the hand card that
     * pays it (S23.2 - the original's request 0xf0a1 carries no card id).
     */
    private fun activateResponseFromWindow(counterIndex: Int) {
        // B1: hard stop for a session without the response intent (the LAN
        // DuelSession implementations). The popup already withholds Activar
        // there, so this guard is what keeps the Jammer discard-mode arming
        // from ever engaging on such a session - its later hand tap would
        // otherwise be swallowed by an early return.
        if (controller !is DuelController) return
        val st = state ?: return
        val position = st.window.zones.indexOf(counterIndex)
        val id = st.window.cards.getOrNull(position) ?: return
        if (id == MAGIC_JAMMER_ID) {
            responseCounterIndex = counterIndex
            dismissPopup()
            refreshHint()
        } else {
            activateResponse(counterIndex, -1)
        }
    }

    /**
     * The single-player response intent. [DuelSession] (the LAN surface) is
     * out of S23 scope and carries no such call, so other sessions keep the
     * Omitir decline only - see the comment on DuelController.activateResponse.
     */
    private fun activateResponse(counterIndex: Int, discardIndex: Int) {
        (controller as? DuelController)?.activateResponse(counterIndex, discardIndex)
    }

    /** "Activar" in a summon/destroyed trigger window; Invitation to a Dark Sleep designates a target. */
    private fun activateSelfWindow() {
        val st = state ?: return
        if (st.window.card == SPEAR_CRETIN_ID) {
            // D12 (handler 0x55d7a0): the original asks BOTH players for a
            // Graveyard monster and its position. INFERRED SIMPLIFICATION of
            // this PC port: the answering player is the human, so reuse the
            // Monster Reborn chooser restricted to their OWN graveyard; the
            // other side keeps the engine's strongest/Attack auto-pick.
            // RevivePresenter's `revive:<index>:<side>` / `revive_pos:<code>`
            // encoding is unchanged (side is always 0 here), and the position
            // step routes to activateSelf instead of activateSpell.
            val rows = RevivePresenter.targets(
                listOf(st.gy.getOrNull(0).orEmpty()),
                isMonster = { id -> catalogById[id]?.let { PopupPresenter.isMonster(it) } == true },
                label = { id -> catalogById[id]?.name ?: "#$id" },
            )
            if (rows.isNotEmpty()) {
                popupMonsterZone = -1
                reviveSelfTrigger = true
                originalDialog.showMessage(DialogText.REVIVE_TARGET) { showRevivePick(rows) }
                return
            }
        }
        val spirit = st.window.card in PopupPresenter.SPIRIT_IDS
        if (spirit || st.window.card == PickPresenter.INVITATION_TO_A_DARK_SLEEP_ID) {
            // Aqua Spirit / Garuda change the position of a FACE-UP rival monster.
            val targets = FieldPick.monsters(st, own = false).filter { ref ->
                !spirit || st.mon[1].getOrNull(ref.zone)?.down == false
            }
            if (targets.isNotEmpty()) {
                startFieldPick(
                    FieldPick.Request(DialogText.DESIGNATE_TARGET, targets, cancelable = false, windowBound = true) { ref ->
                        controller.activateSelf(1 + ref.zone)
                    },
                )
                return
            }
        }
        reviveSelfTrigger = false
        controller.activateSelf()
    }

    private fun pickOfferedMonsters(zone: Int, count: Int, picked: List<DuelFrame.ZoneRef>) {
        val st = state ?: return
        if (picked.size >= count) {
            val mask = picked.fold(0) { acc, ref -> acc or (1 shl ref.zone) }
            controller.activateMonster(zone, 1 + mask)
            return
        }
        startFieldPick(
            FieldPick.Request(
                DialogText.DESIGNATE_TARGET,
                FieldPick.monsters(st, rival = false, skip = picked.toSet()),
                cancelable = true,
                windowBound = false,
            ) { ref -> pickOfferedMonsters(zone, count, picked + ref) },
        )
    }

    private fun onActivateClicked(option: Int = 0) {
        val st = state
        val cardId = st?.hand?.getOrNull(0)?.getOrNull(selectedHandIndex)
        if (st != null && cardId == RevivePresenter.MONSTER_REBORN_ID) {
            reviveSelfTrigger = false  // Monster Reborn always answers via activateSpell
            val rows = RevivePresenter.targets(
                st.gy,
                isMonster = { id -> catalogById[id]?.let { PopupPresenter.isMonster(it) } == true },
                label = { id -> catalogById[id]?.name ?: "#$id" },
            )
            if (rows.isNotEmpty()) {
                popupMonsterZone = -1
                originalDialog.showMessage(DialogText.REVIVE_TARGET) {
                    showRevivePick(rows)
                }
                return
            }
        }
        // Ritual spells: choose the Tributes (field and hand) until the level is reached.
        val ritual = st?.canAct?.handRitual?.getOrNull(selectedHandIndex)
        if (st != null && ritual != null) {
            startRitualPick(st, selectedHandIndex, ritual.first, ritual.second)
            return
        }
        // 1448/962: the original prompts for the rewritten attribute / +700 stat
        // before the activation resolves. Ask once, then continue with the normal
        // target-selection flow carrying the chosen option.
        if (option == 0 && cardId != null && ActivationOptionPresenter.needsOption(cardId)) {
            val rows = ActivationOptionPresenter.rows(cardId)
            if (rows.isNotEmpty()) {
                popupMonsterZone = -1
                originalDialog.showMessage(tr("%s: elige", catalogById[cardId]?.name ?: "#$cardId")) {
                    showPopup(FrameRect(300f, 240f, 480f, 360f), rows)
                }
                return
            }
        }
        // Equip spells: the engine lists the legal monsters (either field).
        val equipTargets = st?.canAct?.handTargets?.getOrNull(selectedHandIndex).orEmpty()
        if (st != null && equipTargets.isNotEmpty()) {
            val hand = selectedHandIndex
            val refs = equipTargets.map { code ->
                DuelFrame.ZoneRef((code - 1) / 5, (code - 1) % 5, monsterRow = true)
            }
            startFieldPick(
                FieldPick.Request(
                    DialogText.DESIGNATE_TARGET, refs, cancelable = true, windowBound = false,
                ) { ref -> controller.activateSpell(hand, PickPresenter.sideZoneChoice(ref.player, ref.zone), option) },
            )
            return
        }
        if (st != null && cardId == PickPresenter.GROUND_COLLAPSE_ID) {
            // Two empty monster zones, one pick after the other (the first one drops out of the second).
            val hand = selectedHandIndex
            val first = FieldPick.openMonsterZones(st)
            if (first.size >= 2) {
                startFieldPick(
                    FieldPick.Request(DialogText.DESIGNATE_TARGET, first, cancelable = true, windowBound = false) { a ->
                        startFieldPick(
                            FieldPick.Request(
                                DialogText.DESIGNATE_TARGET, FieldPick.openMonsterZones(st, skip = setOf(a)),
                                cancelable = true, windowBound = false,
                            ) { b ->
                                controller.activateSpell(
                                    hand,
                                    PickPresenter.groundCollapseChoice(a.player * 5 + a.zone, b.player * 5 + b.zone),
                                    option,
                                )
                            },
                        )
                    },
                )
                return
            }
        }
        if (st != null && cardId != null) {
            val hand = selectedHandIndex
            val request = when (cardId) {
                PickPresenter.DE_SPELL_ID -> FieldPick.Request(
                    DialogText.DESIGNATE_TARGET, FieldPick.spellTraps(st),
                    cancelable = true, windowBound = false,
                ) { ref -> controller.activateSpell(hand, PickPresenter.sideZoneChoice(ref.player, ref.zone), option) }
                PickPresenter.REMOVE_TRAP_ID -> FieldPick.Request(
                    DialogText.DESIGNATE_TARGET,
                    // Only face-up Trap cards qualify (the original's filter).
                    FieldPick.spellTraps(st) { card ->
                        !card.down && catalogById[card.id]?.typeCode == "Trap"
                    },
                    cancelable = true, windowBound = false,
                ) { ref -> controller.activateSpell(hand, PickPresenter.sideZoneChoice(ref.player, ref.zone), option) }
                PickPresenter.CHANGE_OF_HEART_ID -> FieldPick.Request(
                    DialogText.DESIGNATE_TARGET, FieldPick.monsters(st, own = false),
                    cancelable = true, windowBound = false,
                ) { ref -> controller.activateSpell(hand, PickPresenter.rivalMonsterChoice(ref.zone), option) }
                else -> null
            }
            if (request != null && request.targets.isNotEmpty()) {
                startFieldPick(request)
                return
            }
        }
        controller.activateSpell(selectedHandIndex, 0, option)
    }

    // ------------------------------------------------------ fusion (S21.6)

    /**
     * S21.6 (L101): after the result is chosen, the original asks the player
     * to select the 2 materials ("Selecciona los 2 monstruos que deseas usar
     * como material"), from the hand and/or the field. The engine's first
     * playable set pre-fills the selection.
     */
    private fun startFusionSelection(resultId: Int, refs: IntArray) {
        originalDialog.showMessage(DialogText.FUSION_MATERIALS) {}
        val picks = mutableListOf<FusionMaterial>()
        var slot = 0
        while (slot + 1 < refs.size) {
            picks += FusionMaterial(fromField = refs[slot] != 0, index = refs[slot + 1])
            slot += 2
        }
        if (picks.isEmpty()) return
        clearModes()
        fusionSelection = FusionSelectionPresenter(resultId, picks.size, picks)
        selectedHandIndex = -1
        refreshHint()
        refreshField()
        showFusionConfirmIfReady()
    }

    private fun afterFusionPick() {
        val selection = fusionSelection ?: return
        selectedHandIndex =
            selection.materials.lastOrNull { !it.fromField }?.index ?: selectedHandIndex
        state?.let { renderHandStrip(it) }
        refreshHint()
        refreshField()
        showFusionConfirmIfReady()
    }

    /** Two items over the field once the material count is complete. */
    private fun showFusionConfirmIfReady() {
        val selection = fusionSelection ?: return
        if (!selection.ready) {
            dismissPopup()
            return
        }
        showPopup(
            FrameRect(300f, 240f, 500f, 372f),
            listOf(
                PopupItem(FUSION_EXEC, tr("Fusionar"), true),
                PopupItem(FUSION_CANCEL, tr("Cancelar"), true),
            ),
        )
    }

    private fun executeFusion() {
        val selection = fusionSelection ?: return
        if (!selection.ready) return
        // S21.7: remember where the material cards were, so the animation
        // can fly them to the vortex (hand slot or monster zone).
        val current = state
        pendingFusionCards = if (current == null) {
            emptyList()
        } else {
            val handCount = current.hand[0].size
            selection.materials.mapNotNull { material ->
                if (material.fromField) {
                    val id = current.mon[0].getOrNull(material.index)?.id
                        ?: return@mapNotNull null
                    id to DuelFrame.zoneRect(0, material.index, monsterRow = true)
                } else {
                    val id = current.hand[0].getOrNull(material.index)
                        ?: return@mapNotNull null
                    id to DuelFrame.handCardRect(material.index, handCount)
                }
            }
        }
        controller.fusionSummon(selection.resultId, selection.refs())
        fusionSelection = null
        clearSelection()
    }

    private fun cancelFusionSelection() {
        if (fusionSelection == null) return
        fusionSelection = null
        dismissPopup()
        clearSelection()
    }

    /** Bottom-right pair reuses the popup presenter's exact enable rules. */
    private fun onFieldAction(actionId: String) {
        val state = state ?: return
        val item = PopupPresenter.forFieldTap(state).firstOrNull { it.id == actionId } ?: return
        onPopupAction(item)
    }

    private fun onEmptyTap() {
        val state = state ?: return
        if (demoMode || state.over) return
        if (fusionSelection != null) {
            cancelFusionSelection()
            return
        }
        dismissPopup()
        // T36 (S13.5): the canister column is the original's phase
        // control - a tap on any pill advances through it first.
        val pillIndex = DuelFrame.hitPhasePill(frameTapX, frameTapY, pack.game)
        if (pillIndex != null) {
            onPillTap(pillIndex)
            return
        }
        if (tributeNeeded >= 0 || attackMode || changeMode) {
            clearSelection()
            return
        }
        if (state.window.open && state.window.owner == 0) {
            showWindowPopup(state)
            return
        }
        val items = PopupPresenter.forFieldTap(state)
        if (items.any { it.enabled }) showPopup(FrameRect(640f, 460f, 796f, 542f), items)
    }

    /**
     * T36 (S13.5): the canister column advances the phase - the
     * original's real control (the Principal 2 / Fin de turno pair was
     * a port invention, removed). DP/SP/M1 run automatically and ignore
     * the tap; M1->BP gates on [com.reaprojects.poc.engine.CanAct.enterBattle],
     * BP->M2 on the battle phase, EP on [com.reaprojects.poc.engine.CanAct.endTurn]
     * - the engine allows end_turn from M1/BP/M2, the EP-from-M1
     * behavior observed interactively in the original (L76). Own turn
     * only: the column never drives the opponent's phase.
     */
    private fun onPillTap(index: Int) {
        val state = state ?: return
        if (state.current != 0) return
        when (DuelFrame.PHASE_ORDER[index]) {
            "battle" -> if (state.canAct.enterBattle) controller.enterBattle()
            "main2" -> if (state.phase == "battle") {
                controller.enterMain2()
                exitModes()
            }
            "end" -> if (state.canAct.endTurn) {
                controller.endTurn()
                clearSelection()
            }
            else -> Unit  // draw/standby/main1: automatic phases
        }
    }

    private fun onSummonClicked() {
        val card = selectedCard() ?: return
        if (tributeNeeded >= 0) return  // already choosing
        val needed = tributesFor(card)
        if (needed == 0) {
            controller.summonHand(selectedHandIndex, intArrayOf())
        } else {
            // The original confirms first (SI / NO) before asking for the tributes.
            originalDialog.showConfirm(
                DialogText.tribute(needed),
                onYes = {
                    tributeNeeded = needed
                    tributeAction = DuelController.KIND_SUMMON
                    tributeMarks.clear()
                    attackMode = false
                    changeMode = false
                    refreshHint()
                    refreshField()
                },
                onNo = {},
            )
        }
    }

    private fun onSetMonsterClicked() {
        val card = selectedCard() ?: return
        if (tributeNeeded >= 0) return
        val needed = tributesFor(card)
        if (needed == 0) {
            controller.setMonster(selectedHandIndex, intArrayOf())
        } else {
            tributeNeeded = needed
            tributeAction = DuelController.KIND_SET_MONSTER
            tributeMarks.clear()
            attackMode = false
            changeMode = false
            refreshHint()
            refreshField()
        }
    }

    private fun onAttackClicked() {
        val current = state ?: return
        // L67b: the tapped monster IS the attacker - arm its zone instead
        // of asking the user to tap it again (invalidated only if the
        // monster is no longer there, e.g. a trap removed it).
        attackFromZone =
            if (popupMonsterZone >= 0 && current.mon[0].getOrNull(popupMonsterZone) != null) {
                popupMonsterZone
            } else {
                -1
            }
        if (current.phase == "main1" && current.canAct.enterBattle) {
            // Enter the Battle phase first; attack mode arms on the next
            // battle-phase publish (see onState) for the SAME monster.
            pendingAttackAfterBattle = true
            pendingAttackZone = attackFromZone
            controller.enterBattle()
        } else {
            armAttackMode(attackFromZone)
        }
    }

    /**
     * L67c (Directo parity): every arming path shares one rule - the
     * attacker is armed, and when the opponent field is EMPTY the
     * Directo popup shows right on that attacker. Before this helper
     * only the own-monster re-tap path offered it; the Atacar-armed
     * paths (battle-phase popup and the battle-entry re-arm in onState)
     * left the user staring at a target hint with no target.
     */
    private fun armAttackMode(zone: Int) {
        val current = state ?: return
        attackMode = true
        changeMode = false
        attackFromZone = zone
        refreshHint()
        refreshField()
        if (zone >= 0 && current.mon[1].all { it == null }) {
            showPopup(
                DuelFrame.zoneRect(0, zone, monsterRow = true),
                listOf(PopupItem("direct", tr("Directo"), true)),
                bubbleStyle = true,
            )
        }
    }

    /** Double tap on the own deck: confirm, then give the duel up (the original's "Rendirse"). */
    private fun askSurrender() {
        val st = state ?: return
        if (demoMode || replayMode || networkMode || st.over || victoryWinner >= 0) return
        AlertDialog.Builder(this)
            .setTitle(tr("Rendirse"))
            .setMessage(tr("¿Querés rendirte? El duelo termina y no cuenta como victoria ni derrota."))
            .setPositiveButton(tr("Rendirse")) { _, _ ->
                surrendered = true
                controller.surrender()
            }
            .setNegativeButton(tr("Cancelar"), null)
            .showThemed(this, pack.game)
    }

    override fun onPileTap(player: Int, fusion: Boolean) {
        // The viewer is read-only, so it works in demo mode too. The rival's Fusion Deck is
        // face down (the snapshot masks it), so only ours opens.
        if (fusion && player != 0) return
        showGrave(player, fusion)
    }

    override fun onSlotTap(player: Int, zone: Int, monsterRow: Boolean) {
        if (demoMode) return  // the demo harness owns both seats; taps do nothing
        val state = state ?: return
        // A field pick ("Designa ..."): the first tap on a highlighted zone answers.
        val pick = pickRequest
        if (pick != null) {
            val ref = FieldPick.match(pick.targets, player, zone, monsterRow)
            if (ref != null) {
                clearFieldPick()
                pick.onPick(ref)
            } else if (pick.cancelable) {
                clearFieldPick()
            }
            return
        }
        // S21.6: during a fusion, tapping one of YOUR monsters picks it as a
        // material (hand and field are both legal, per the recording).
        val fusion = fusionSelection
        if (fusion != null) {
            if (player == 0 && monsterRow) {
                fusionSelection = fusion.toggle(FusionMaterial(fromField = true, index = zone))
                state.mon[0].getOrNull(zone)?.let { mon -> updateDetail(catalogById[mon.id]) }
                afterFusionPick()
            }
            return
        }
        when {
            tributeNeeded >= 0 && player == 0 && monsterRow -> {
                if (!tributeMarks.remove(zone)) tributeMarks.add(zone)
                // The mark of every chosen tribute stays parked until the summon releases it.
                tributeFx.sync(0, tributeMarks) { state.mon[0].getOrNull(it)?.pos == "def" }
                mainHandler.removeCallbacks(tributeFxTick)
                mainHandler.post(tributeFxTick)
                if (tributeMarks.size == tributeNeeded) {
                    val zones = tributeMarks.toIntArray()
                    tributeFx.release()
                    if (tributeAction == DuelController.KIND_SUMMON) {
                        controller.summonHand(selectedHandIndex, zones)
                    } else {
                        controller.setMonster(selectedHandIndex, zones)
                    }
                    clearSelection()
                } else {
                    refreshHint()
                    refreshField()
                }
            }
            attackMode && player == 0 && monsterRow -> {
                // L67c: shared arming rule (attacker + Directo on empty). Only a
                // monster that can attack right now re-arms the attacker; an empty
                // or illegal zone keeps the current arm - arming it anyway made
                // the target tap answer InvalidTarget / CannotAttack* (no sword,
                // toast) behind a silently armed battle FX.
                val own = state.mon[0].getOrNull(zone)
                if (own != null && PopupPresenter.canAttackWith(own, state.canAct)) {
                    armAttackMode(zone)
                } else {
                    refreshHint()
                    refreshField()
                }
            }
            attackMode && player == 1 && monsterRow && attackFromZone >= 0 -> {
                val victim = state.mon[1].getOrNull(zone)
                if (victim == null) {
                    // F2 (T32): never submit an attack at an empty zone -
                    // the engine answers InvalidTarget and the old flow
                    // fell into a dead-end. Empty FIELD -> (re)offer Directo;
                    // wrong empty zone -> stay armed silently.
                    if (state.mon[1].all { it == null }) {
                        showPopup(
                            DuelFrame.zoneRect(0, attackFromZone, monsterRow = true),
                            listOf(PopupItem("direct", tr("Directo"), true)),
                            bubbleStyle = true,
                        )
                    } else {
                        refreshHint()
                        refreshField()
                    }
                } else {
                    armBattleFx(attackFromZone, zone)
                    controller.attack(attackFromZone, zone)
                    exitModes()
                }
            }
            changeMode && player == 0 && monsterRow -> {
                controller.changePos(zone)
                exitModes()
            }
            player == 0 && !monsterRow && !state.over && zone in state.canAct.setActivatable -> {
                // A set continuous trap (Gravity Bind...): "Activar" on the card.
                updateDetail(state.st[0].getOrNull(zone)?.let { catalogById[it.id] })
                showPopup(
                    DuelFrame.zoneRect(0, zone, monsterRow = false),
                    listOf(PopupItem("$ACTION_ACTIVATE_SET:$zone", tr("Activar"), true)),
                    bubbleStyle = true,
                )
            }
            player == 0 && monsterRow && !state.over -> {
                // Original interaction: tap your monster -> contextual
                // popup (Atacar/Cambiar) + its art in the detail panel.
                val card = state.mon[0][zone]?.let { catalogById[it.id] }
                updateDetail(card)
                if (!state.window.open) {
                    val items = PopupPresenter.forOwnMonster(
                        state.canAct,
                        state.mon[0].getOrNull(zone),
                        activatable = zone in state.canAct.monsterActivatable,
                    )
                    if (items.isNotEmpty()) {
                        popupMonsterZone = zone
                        showPopup(
                            DuelFrame.zoneRect(0, zone, monsterRow = true),
                            items,
                            bubbleStyle = true,
                        )
                    }
                }
            }
            player == 1 && monsterRow && !state.over -> {
                // The original lets the player inspect the rival's monster:
                // show its stats in the detail panel (a face-down card stays
                // hidden). During attackMode the branch above handles it.
                val slot = state.mon[1].getOrNull(zone)
                updateDetail(if (slot?.down == true) null else slot?.id?.let { catalogById[it] })
            }
            else -> {
                clearSelection()
            }
        }
        // Keep overlay tap state in sync even when the tap changed nothing.
        if (state.over) refreshField()
    }

    private fun selectHand(index: Int) {
        if (demoMode) return  // no human input during auto-play
        val state = state ?: return
        // S23.2: Magic Jammer's cost pick - while the discard step is armed
        // the tap names the ONE hand card that pays for the counter instead
        // of opening the hand popup.
        if (responseCounterIndex >= 0) {
            val counter = responseCounterIndex
            responseCounterIndex = -1
            refreshHint()
            activateResponse(counter, index)
            return
        }
        // S21.6: during a fusion the tap PICKS a material instead of opening
        // the normal card popup.
        val fusion = fusionSelection
        if (fusion != null) {
            fusionSelection = fusion.toggle(FusionMaterial(fromField = false, index = index))
            updateDetail(catalogById[state.hand[0].getOrNull(index) ?: return])
            afterFusionPick()
            return
        }
        selectedHandIndex = index
        clearModes()
        updateDetail(catalogById[state.hand[0].getOrNull(index) ?: return])
        renderHandStrip(state)
        if (!state.window.open && !state.over) {
            val card = selectedCard()
            // S21.2: Polymerization has no activatable effect (it is a fusion
            // enabler), so its popup offers "Fusionar" instead of "Activar".
            val items = if (card != null && card.id == FusionOptions.POLYMERIZATION_ID) {
                FusionPresenter.forPolymerization(state.fusionOptions, state.canAct.setSt)
            } else {
                // "Activar" is greyed when the card's precondition does not hold.
                val ok = state.canAct.handActivatable.getOrNull(index) ?: true
                PopupPresenter.forHandCard(
                    card,
                    if (ok) state.canAct else state.canAct.copy(activateSpell = false),
                )
            }
            if (items.isNotEmpty()) {
                showPopup(
                    DuelFrame.handCardRect(index, state.hand[0].size),
                    items,
                    bubbleStyle = true,
                )
            }
        }
    }

    private fun clearSelection() {
        selectedHandIndex = -1
        clearModes()
        state?.let { renderHandStrip(it) }
        dismissPopup()
        refreshField()
    }

    private fun clearModes() {
        fusionSelection = null
        tributeNeeded = -1
        tributeMarks.clear()
        tributeFx.sync(0, emptyList()) { false }
        attackMode = false
        pendingAttackAfterBattle = false
        attackFromZone = -1
        popupMonsterZone = -1
        pendingAttackZone = -1
        changeMode = false
        refreshHint()
    }

    private fun exitModes() {
        clearModes()
        // F1 (T32): clearModes does not dismiss - a mode popup (Directo)
        // would otherwise LINGER after exitModes and its tap would hit a
        // cleared attackFromZone as a silent no-op (the "Directo does
        // nothing" class bug resurrected through state desync).
        dismissPopup()
        refreshField()
    }

    private fun selectedCard(): CatalogCard? {
        val state = state ?: return null
        if (selectedHandIndex < 0 || selectedHandIndex >= state.hand[0].size) return null
        return catalogById[state.hand[0][selectedHandIndex]]
    }

    private fun tributesFor(card: CatalogCard): Int {
        // The Fiend Megacyber (1350): no Tributes when the rival has 2+ more monsters.
        if (card.id == 1350) {
            val field = state?.mon
            if (field != null && field[1].count { it != null } >= field[0].count { it != null } + 2) return 0
        }
        return when {
            card.level <= 4 -> 0
            card.level <= 6 -> 1
            else -> 2
        }
    }

    // ---------------------------------------------------- contextual popup

    /**
     * Original-style popup: original `duel/dialog/back.bmp` backdrop with
     * one row per item; disabled rows stay visible but dimmed. Anchored
     * near the tapped element, clamped inside the 800x600 frame.
     */
    private fun showPopup(anchor: FrameRect, items: List<PopupItem>, bubbleStyle: Boolean = false) {
        dismissPopup()
        if (bubbleStyle) {
            // T35 (S13.4): original-style action bubbles over the card
            // (capture m4/hv201, L75) - drawn at frame coordinates and
            // stretched with the field like the original's framebuffer.
            // The width follows the REAL text metrics (the port's font
            // is wider than the original's condensed run - measured
            // 5.4 px/glyph stays the JVM-testable default).
            val measure = android.graphics.Paint().apply {
                textSize = BubblePopupView.TEXT_PX
                isFakeBoldText = true
            }
            val bubbles = PopupBubblePresenter.layout(items, anchor, measure::measureText)
            val view = BubblePopupView(this, items, bubbles) { onPopupAction(it) }
            view.isClickable = false
            view.isFocusable = false
            popupHost.addView(
                view,
                FrameLayout.LayoutParams(
                    FrameMapper.FRAME_WIDTH,
                    FrameMapper.FRAME_HEIGHT,
                ),
            )
            currentPopup = view
            return
        }
        // Menú con el arte ORIGINAL del diálogo por juego (veredicto en
        // odd/analysis/reference-comparison.md): marco y filas de opción del pack.
        val dialogDir = "duel/dialog/"
        val pieces = when (pack.game) {
            "yugi" -> MenuPopupView.Pieces(
                top = chromeArt.load(dialogDir + "yoko_u"),
                middle = chromeArt.load(dialogDir + "back"),
                bottom = chromeArt.load(dialogDir + "yoko_d"),
                side = chromeArt.load(dialogDir + "tate"),
                optionOff = chromeArt.load(dialogDir + "sentaku_1"),
                optionOn = chromeArt.load(dialogDir + "sentaku_3"),
            )
            "kaiba" -> MenuPopupView.Pieces(
                top = chromeArt.loadAutoKeyed(dialogDir + "win_top"),
                middle = chromeArt.loadAutoKeyed(dialogDir + "win_mid"),
                bottom = chromeArt.loadAutoKeyed(dialogDir + "win_bot_non"),
                optionOff = chromeArt.loadAutoKeyed(dialogDir + "3taku_off"),
                optionOn = chromeArt.loadAutoKeyed(dialogDir + "3taku_on"),
            )
            "joey" -> MenuPopupView.Pieces(
                middle = chromeArt.loadAutoKeyed(dialogDir + "dial_base"),
                bottom = chromeArt.loadAutoKeyed(dialogDir + "dial_bott"),
                optionOn = chromeArt.loadAutoKeyed(dialogDir + "3taku_on2"),
            )
            else -> MenuPopupView.Pieces()
        }
        val menu = MenuPopupView(this, pieces, items) { onPopupAction(it) }
        val popupH = MenuPopupView.popupHeight(items.size).toInt()
        val wrapper = FrameLayout(this).apply {
            addView(menu, FrameLayout.LayoutParams(180, popupH))
        }
        // L38: the popup keeps its 180-frame-px proportions (net width
        // 180*sy) at the anchor's proportional position. Dynamic view:
        // counter taken at creation; the popup is dismissed/recreated on
        // the next state publish.
        lockAspect(wrapper, register = false)
        val lp = FrameLayout.LayoutParams(180, popupH).apply {
            leftMargin = (anchor.right + 4f).coerceAtMost(800f - 182f).toInt().coerceAtLeast(2)
            topMargin = anchor.top.toInt().coerceIn(2, 600 - 220)
        }
        popupHost.addView(wrapper, lp)
        currentPopup = wrapper
    }

    /**
     * S2/S13: Monster Reborn uses the ORIGINAL's generic list viewer — the
     * same ctor/vtable/draw as the graveyard (REA: FUN_0042e820 / 0x59b0f8 /
     * FUN_0042e2c0) — with the `list_select0/1` frames, five face-up
     * thumbnails per page on the 64px grid, card names (effect display modes
     * 2/3 draw them via FUN_00460730) and the decoded scroll range count-5.
     * The position prompt reuses the same frame. Choice strings and encoding
     * stay in RevivePresenter; each row still routes its own PopupItem.
     */
    private fun showRevivePick(items: List<PopupItem>) {
        dismissPopup()
        val st = state ?: return
        if (items.isEmpty()) return
        val density = resources.displayMetrics.density
        val isPosition = RevivePresenter.parsePosition(items.first().id) != null
        if (!isPosition) {
            reviveFrameSide = RevivePresenter.parsePick(items.first().id)?.second ?: 0
        }
        val frame = reviveFrames.getOrElse(reviveFrameSide) { null }
        // Native frame size differs per game; the decoded center (525,300)
        // and the 397+64i / 300 thumbnail grid stay fixed.
        val fw = frame?.width?.toFloat() ?: 421f
        val fh = frame?.height?.toFloat() ?: 170f
        val left = 525f - fw / 2f
        val top = 300f - fh / 2f
        val rowTop = 271f - top
        val barW = reviveScrollBar?.width?.toFloat() ?: 328f
        val barH = reviveScrollBar?.height?.toFloat() ?: 16f
        val barY = fh - 22f
        val boxW = reviveScrollBox?.width?.toFloat() ?: 16f
        val panelView = FrameLayout(this).apply {
            if (frame != null) background = BitmapDrawable(resources, frame)
            else setBackgroundColor(0xEE202838.toInt())
            // Original selection cursor; sele_box is absent in some packs
            // (yugi), in which case draw a translucent rect instead.
            val cursor = View(context).apply {
                if (reviveSelectBox != null) background = BitmapDrawable(resources, reviveSelectBox)
                else setBackgroundColor(0x445CDCE8.toInt())
                visibility = View.GONE
                isClickable = false
            }
            val placeCursor = { x: Float, y: Float, w: Float, h: Float ->
                cursor.layoutParams = frameLayout(x, y, w, h)
                cursor.visibility = View.VISIBLE
            }
            if (isPosition) {
                // Same framed panel, two labeled rows (revive_pos codes).
                for (i in items.indices) {
                    val item = items[i]
                    addView(TextView(context).apply {
                        text = item.label
                        setTextColor(0xFFFFE9A8.toInt())
                        setTextSize(TypedValue.COMPLEX_UNIT_PX, 13f)
                        gravity = Gravity.CENTER
                        setBackgroundColor(0xCC3C3014.toInt())
                        setOnClickListener { onPopupAction(item) }
                        setOnTouchListener { _, ev ->
                            if (ev.actionMasked == android.view.MotionEvent.ACTION_DOWN) {
                                placeCursor(20f, 70f + i * 34f, 381f, 30f)
                            }
                            false
                        }
                    }, frameLayout(20f, 70f + i * 34f, 381f, 30f))
                }
            } else {
                val maxScroll = reviveMaxScroll(items.size)
                val start = revivePageStart(reviveScroll, items.size)
                reviveScroll = start
                val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
                for (i in 0 until REVIVE_PER_PAGE) {
                    val idx = start + i
                    val cell = LinearLayout(context).apply {
                        orientation = LinearLayout.VERTICAL
                        gravity = Gravity.CENTER_HORIZONTAL
                        layoutParams = LinearLayout.LayoutParams(
                            (REVIVE_CELL_PITCH * density).toInt(), (112 * density).toInt())
                    }
                    if (idx < items.size) {
                        val pick = RevivePresenter.parsePick(items[idx].id)
                        val id = pick?.let { (index, side) ->
                            st.gy.getOrNull(side)?.getOrNull(index)
                        }
                        val art = id?.let { miniArt(it) ?: fullArt(it) }
                        if (art != null) {
                            cell.addView(ImageView(context).apply {
                                setImageBitmap(art)
                                scaleType = ImageView.ScaleType.FIT_CENTER
                                layoutParams = LinearLayout.LayoutParams(
                                    (40 * density).toInt(), (58 * density).toInt())
                            })
                        }
                        val card = id?.let { catalogById[it] }
                        // REA FUN_0042e2c0: plain ATK digits above, plain DEF
                        // digits below; the level is never drawn. The name
                        // takes the top row, ATK and DEF below (user's correction).
                        val rows = listRowText(
                            card?.name, card?.atk, card?.def,
                            items[idx].label.substringBefore(" ("),
                        )
                        cell.addView(TextView(context).apply {
                            text = rows[0]
                            setTextColor(0xFFFFE9A8.toInt())
                            setTextSize(TypedValue.COMPLEX_UNIT_PX, 8f)
                            gravity = Gravity.CENTER
                            isSingleLine = true
                        })
                        cell.addView(TextView(context).apply {
                            text = rows[1]
                            setTextColor(0xFFFFE9A8.toInt())
                            setTextSize(TypedValue.COMPLEX_UNIT_PX, 8f)
                            gravity = Gravity.CENTER
                        })
                        cell.addView(TextView(context).apply {
                            text = rows[2]
                            setTextColor(0xFFFFE9A8.toInt())
                            setTextSize(TypedValue.COMPLEX_UNIT_PX, 8f)
                            gravity = Gravity.CENTER
                        })
                        cell.isClickable = true
                        cell.setOnClickListener { onPopupAction(items[idx]) }
                        cell.setOnTouchListener { _, ev ->
                            if (ev.actionMasked == android.view.MotionEvent.ACTION_DOWN) {
                                placeCursor(reviveCellX(i), 64f, 44f, 62f)
                            }
                            false
                        }
                    }
                    row.addView(cell)
                }
                addView(row, frameLayout(62f, rowTop, 320f, 112f))
                if (items.size > REVIVE_PER_PAGE) {
                    reviveScrollBar?.let { bar ->
                        addView(ImageView(context).apply {
                            setImageBitmap(bar)
                            scaleType = ImageView.ScaleType.FIT_XY
                        }, frameLayout(20f, barY, barW, barH))
                    }
                    val boxX = 20f + (barW - boxW) * (start.toFloat() / maxScroll)
                    if (reviveScrollBox != null) {
                        addView(ImageView(context).apply {
                            setImageBitmap(reviveScrollBox)
                            scaleType = ImageView.ScaleType.FIT_XY
                        }, frameLayout(boxX, barY, boxW, barH))
                    } else {
                        addView(View(context).apply { setBackgroundColor(0xFFD4AF37.toInt()) },
                            frameLayout(boxX, barY, boxW, barH))
                    }
                }
                var touchDownX = 0f
                setOnTouchListener { _, ev ->
                    when (ev.actionMasked) {
                        android.view.MotionEvent.ACTION_DOWN -> touchDownX = ev.x
                        android.view.MotionEvent.ACTION_UP -> {
                            val dx = ev.x - touchDownX
                            if (kotlin.math.abs(dx) > 40f && maxScroll > 0) {
                                reviveScroll = (start + if (dx < 0) 1 else -1).coerceIn(0, maxScroll)
                                dismissPopup()
                                showRevivePick(items)
                                return@setOnTouchListener true
                            }
                        }
                    }
                    false
                }
            }
            // Added last so the cursor draws above the cells, like the
            // original's selection box. A plain View does not steal clicks.
            addView(cursor)
        }
        lockAspect(panelView, register = false)
        popupHost.addView(panelView, frameLayout(left, top, fw, fh))
        currentPopup = panelView
    }

    private fun dismissPopup() {
        currentPopup?.let { popupHost.removeView(it) }
        currentPopup = null
    }

    /** BACK closes the in-duel panel (notably the graveyard viewer) first. */
    override fun onKeyDown(keyCode: Int, event: android.view.KeyEvent?): Boolean {
        if (keyCode == android.view.KeyEvent.KEYCODE_BACK && currentPopup != null) {
            dismissPopup()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    /** Auto-shown trap window popup (owner 0) - same zones as the old bar. */
    private var flipPrompt = false
    private var summonPrompt = false

    private fun showWindowPopup(state: DuelState) {
        if (state.window.kind == DuelController.KIND_BATTLE_WINDOW) {
            if (!flipPrompt) {
                flipPrompt = true
                askBattlePrompt(state)
            }
            return
        }
        if (state.window.kind == DuelController.KIND_FLIP_WINDOW) {
            if (flipPrompt) return  // already asking: states republish while it is open
            flipPrompt = true
            if (state.window.card == RIGRAS_LEEVER_ID) {
                // D12: a face-down row per card of the OTHER hand — no ids or
                // names are shown. The other chooser keeps its random pick.
                val victimHand = state.hand.getOrElse(1) { emptyList() }
                val rows = if (victimHand.isEmpty()) {
                    listOf(PopupItem(PopupPresenter.ACTION_RESOLVE_WINDOW, tr("Omitir"), true))
                } else {
                    victimHand.indices.map { index ->
                        PopupItem("$RIGRAS_HAND_PICK_PREFIX$index", tr("Carta boca abajo"), true)
                    }
                }
                showPopup(FrameRect(300f, 240f, 480f, 360f), rows)
                return
            }
            // Hane-Hane / Man-Eater Bug: the owner points at ANY monster on the
            // field; Armed Ninja points at a spell / trap card instead.
            val targets = when (state.window.card) {
                PickPresenter.ARMED_NINJA_ID, PickPresenter.REAPER_OF_THE_CARDS_ID ->
                    FieldPick.spellTraps(state)
                PickPresenter.ELECTROMAGNETIC_BAGWORM_ID -> FieldPick.monsters(state, own = false).filter { ref ->
                    val monster = state.mon[1].getOrNull(ref.zone)
                    monster != null && !monster.down && catalogById[monster.id]?.typeCode == "Machine"
                }
                in PickPresenter.RIVAL_ONLY_FLIP_IDS -> FieldPick.monsters(state, own = false)
                else -> FieldPick.monsters(state)
            }
            val message = if (state.window.card == PickPresenter.MAN_EATER_BUG_ID) {
                DialogText.DESIGNATE_TO_DESTROY  // read from the original's footage
            } else {
                DialogText.DESIGNATE_TARGET
            }
            startFieldPick(
                FieldPick.Request(message, targets, cancelable = false, windowBound = true) { ref ->
                    controller.chooseFlipTarget(PickPresenter.sideZoneChoice(ref.player, ref.zone))
                },
            )
            return
        }
        val items = if (state.window.kind == DuelController.KIND_SELF_WINDOW) {
            // T120: destroyed-card trigger (Sangan, Witch): name the card.
            PopupPresenter.forSelfWindow(catalogById[state.window.card]?.name ?: tr("Efecto"))
        } else if (state.window.kind == DuelController.KIND_RESPONSE_WINDOW) {
            // S23: the candidates are HAND indices with their ids (never
            // set zones); each Activar names its own counter. B1: only the
            // single-player controller carries the response intent, so any
            // other session (LAN) is offered the decline alone instead of
            // an Activar that would silently no-op.
            PopupPresenter.forResponseWindow(
                state.window.zones,
                state.window.cards,
                answerable = controller is DuelController,
            ) { id ->
                catalogById[id]?.name ?: tr("Carta")
            }
        } else {
            PopupPresenter.forWindow(state.window.zones) { zone ->
                state.st[0].getOrNull(zone)?.let { catalogById[it.id]?.name } ?: tr("Trampa")
            }
        }
        if (state.window.kind == KIND_SUMMON_WINDOW) {
            // The original first asks yes/no, then lets the player pick the trap.
            if (summonPrompt) return  // already asking: states republish while it is open
            summonPrompt = true
            originalDialog.showConfirm(
                DialogText.SUMMON_TRAP_PROMPT,
                onYes = { showPopup(FrameRect(300f, 240f, 480f, 360f), items) },
                onNo = { controller.resolveWindow() },
            )
            return
        }
        showPopup(FrameRect(300f, 240f, 480f, 360f), items)
    }

    /** Kuriboh and the Gate Guardian pieces ask yes/no; Dreamsprite and Ancient Lamp a monster. */
    private fun askBattlePrompt(state: DuelState) {
        val card = state.window.card
        val choices = state.window.zones
        val pick = {
            val targets = FieldPick.monsters(state)
                .filter { PickPresenter.sideZoneChoice(it.player, it.zone) in choices }
            startFieldPick(
                FieldPick.Request(
                    tr("Elige el nuevo objetivo del ataque."), targets,
                    cancelable = false, windowBound = true,
                ) { ref -> controller.chooseFlipTarget(PickPresenter.sideZoneChoice(ref.player, ref.zone)) },
            )
        }
        if (card == DREAMSPRITE_ID) {
            pick()
            return
        }
        originalDialog.showConfirm(
            tr("¿Activar el efecto de %s?", catalogById[card]?.name ?: tr("Carta")),
            onYes = { if (card == ANCIENT_LAMP_ID) pick() else controller.chooseFlipTarget(choices.first()) },
            onNo = { controller.chooseFlipTarget(0) },
        )
    }

    /**
     * S20.1: the graveyard viewer. A tap on either grave pile lists its cards
     * with the game's own labels (`GravePresenter`), in the ENGINE's order.
     *
     * The panel FORM is a documented port decision - the original's viewer was
     * never captured here (the shipped executable ignores synthetic input, L88)
     * - so it reuses the duel screen's own dialog chrome instead of inventing
     * art. It is aspect-locked like every other in-duel panel, which is what
     * makes its 300x360 frame box render at the field's 1.8x, and it is
     * replaced on the next state publish (`currentPopup`).
     */
    /** S6/T5: original grave viewer — `gravelist1/2` frame, five face-up
     *  cards per page 64 px apart (x 397..653, y 300) with level/ATK/DEF,
     *  and the decoded scroll range `count - 5`. */
    private var graveScroll = 0

    /** The viewer window is draggable (REA 0x42fe40); its offset from the start centre, in frame px. */
    private var graveOffX = 0f
    private var graveOffY = 0f

    private fun showGrave(player: Int, fusion: Boolean = false, reopen: Boolean = true) {
        dismissPopup()
        if (reopen) {
            graveScroll = 0
            graveOffX = 0f
            graveOffY = 0f
        }
        val st = state ?: return
        val ids = (if (fusion) st.fusionIds else st.gy).getOrElse(player) { emptyList() }
        if (ids.isEmpty()) return
        val maxScroll = maxOf(0, ids.size - 5)
        graveScroll = graveScroll.coerceIn(0, maxScroll)
        val density = resources.displayMetrics.density
        // Joey's fusion list has its own window (`fusionlist*.txt`): list_fusion0/1, cards centred at y 136,
        // and a 336 px bar whose box is `fusi_box` (the bar itself is part of the window art).
        val joeyFusion = fusion && pack.game == "joey"
        val frame = (if (joeyFusion) {
            chromeArt.loadAutoKeyed(if (ids.size > 5) "duel/list/list_fusion1" else "duel/list/list_fusion0")
        } else {
            null
        }) ?: graveFrames.getOrElse(player) { null }
        // Each game's frame has its own native size (duel/list scripts);
        // the decoded center (525,300) and the 397+64i / 300 thumbnail
        // grid stay fixed, so the frame-local offsets are derived.
        val fw = frame?.width?.toFloat() ?: 421f
        val fh = frame?.height?.toFloat() ?: 186f
        val left = 525f - fw / 2f
        val top = 300f - fh / 2f
        // Card centre Y inside the window (REA gravelist/fusionlist: 102, 93 with a bar; fusion 136).
        val cardY = when {
            joeyFusion -> 136f
            pack.game == "joey" && ids.size > 5 -> 93f
            else -> 300f - top
        }
        val rowTop = cardY - 29f
        val rowLeft = fw / 2f - 160f
        val graveBar = if (joeyFusion) null else graveScrollBars.getOrElse(player) { null }
        val graveBox = if (joeyFusion) chromeArt.loadAutoKeyed("duel/list/fusi_box") else graveScrollBoxes.getOrElse(player) { null }
        val barW = if (joeyFusion) 336f else graveBar?.width?.toFloat() ?: 328f
        val barH = if (joeyFusion) 32f else graveBar?.height?.toFloat() ?: 16f
        val barY = if (joeyFusion) 194f - 16f else fh - 26f
        val barX0 = if (joeyFusion) (fw - 336f) / 2f else 20f
        val boxW = graveBox?.width?.toFloat() ?: 16f
        val panelView = FrameLayout(this).apply {
            if (frame != null) background = BitmapDrawable(resources, frame)
            else setBackgroundColor(0xEE202838.toInt())
            // REA 0x42d760 / 0x42e2c0: each slot is a 50x72 mini card centred at fw/2 + (i-2)*64, the
            // owner bar sits 8 px above it and the ATK/DEF digits (duel_fonts, 6x8) 4 px below.
            val digitFont = chromeArt.loadKeyed("duel/font/duel_fonts", 0xFF8DB328.toInt())
            for (i in 0 until 5) {
                val index = graveScroll + i
                if (index >= ids.size) continue
                val id = ids[index]
                val cx = fw / 2f + (i - 2) * 64f
                val art = miniArt(id) ?: fullArt(id)
                if (art != null) {
                    addView(ImageView(context).apply { setImageBitmap(art); scaleType = ImageView.ScaleType.FIT_XY },
                        frameLayout(cx - 25f, cardY - 36f, 50f, 72f))
                }
                val card = catalogById[id]
                val atk = card?.atk
                val def = card?.def
                if (digitFont != null && atk != null && def != null) {
                    addView(object : View(context) {
                        override fun onDraw(canvas: Canvas) {
                            val gw = digitFont.width / 11
                            val gh = digitFont.height
                            fun glyph(g: Int, x: Int) = canvas.drawBitmap(
                                digitFont, Rect(g * gw, 0, g * gw + gw, gh), Rect(x, 0, x + gw, gh), null,
                            )
                            fun number(value: Int, right: Int) {
                                var x = right
                                var v = kotlin.math.abs(value)
                                do { x -= gw; glyph(v % 10, x); v /= 10 } while (v != 0)
                            }
                            glyph(10, 37)
                            number(atk, 37)
                            number(def, 67)
                        }
                    }, frameLayout(cx - 40f, cardY + 40f, 70f, 8f))
                }
            }
            if (ids.size > 5) {
                graveBar?.let { bar ->
                    addView(ImageView(context).apply { setImageBitmap(bar); scaleType = ImageView.ScaleType.FIT_XY },
                        frameLayout(barX0, barY, barW, barH))
                }
                val box = graveBox
                val boxX = barX0 + (barW - boxW) * (graveScroll.toFloat() / maxScroll)
                if (box != null) {
                    addView(ImageView(context).apply { setImageBitmap(box); scaleType = ImageView.ScaleType.FIT_XY },
                        frameLayout(boxX, barY, boxW, barH))
                } else {
                    addView(View(context).apply { setBackgroundColor(0xFFD4AF37.toInt()) },
                        frameLayout(boxX, barY, boxW, barH))
                }
            }
            // Joey's fusion window paints both arrows lit; at either end of the list the dark
            // `fusi_yaji_{l,r}2` variant (what `list_fusion0` ships) covers the dead one.
            if (joeyFusion && ids.size > 5) {
                for ((dead, name, x) in listOf(
                    Triple(graveScroll == 0, "fusi_yaji_l2", 19f),
                    Triple(graveScroll == maxScroll, "fusi_yaji_r2", 362f),
                )) {
                    val art = if (dead) chromeArt.loadAutoKeyed("duel/list/$name") else null
                    if (art != null) addView(ImageView(context).apply { setImageBitmap(art); scaleType = ImageView.ScaleType.FIT_XY },
                        frameLayout(x, 168f, art.width.toFloat(), art.height.toFloat()))
                }
            }
            // Owner bar over each card (list_myself / list_oppo, centred 8 px above the card).
            val ownerBar = chromeArt.loadAutoKeyed(if (player == 1) "duel/list_icon/list_oppo" else "duel/list_icon/list_myself")
            if (ownerBar != null) {
                for (i in 0 until 5) {
                    if (graveScroll + i >= ids.size) continue
                    addView(ImageView(context).apply { setImageBitmap(ownerBar); scaleType = ImageView.ScaleType.FIT_XY },
                        frameLayout(rowLeft + i * 64f + 32f - ownerBar.width / 2f, cardY - 44f - ownerBar.height / 2f,
                            ownerBar.width.toFloat(), ownerBar.height.toFloat()))
                }
            }
            // Origin icon (REA 0x42d760: kind bit 4 = graveyard, 8 = fusion deck) 16x16, centred
            // above the card in the slot the owner bar uses.
            val originIcon = chromeArt.loadAutoKeyed(if (fusion) "duel/list_icon/list_fusion" else "duel/list_icon/list_grave")
            if (originIcon != null) {
                for (i in 0 until 5) {
                    if (graveScroll + i >= ids.size) continue
                    addView(ImageView(context).apply { setImageBitmap(originIcon); scaleType = ImageView.ScaleType.FIT_XY },
                        frameLayout(rowLeft + i * 64f + 32f - originIcon.width / 2f, cardY - 44f - originIcon.height / 2f,
                            originIcon.width.toFloat(), originIcon.height.toFloat()))
                }
            }
            // Touch: drag the bar to scroll, drag elsewhere to move the window, tap a card to preview it.
            var downX = 0f
            var downY = 0f
            var downRawX = 0f
            var downRawY = 0f
            var startOffX = 0f
            var startOffY = 0f
            var moved = false
            var onBar = false
            setOnTouchListener { v, event ->
                val k = v.width.coerceAtLeast(1) / fw
                when (event.actionMasked) {
                    android.view.MotionEvent.ACTION_DOWN -> {
                        downX = event.x; downY = event.y
                        downRawX = event.rawX; downRawY = event.rawY
                        startOffX = graveOffX; startOffY = graveOffY
                        moved = false
                        onBar = ids.size > 5 && event.y / k in (barY - 4f)..(barY + barH + 4f) && event.x / k in (barX0 - 16f)..(barX0 + barW + 16f)
                    }
                    android.view.MotionEvent.ACTION_MOVE -> if (!onBar) {
                        val scale = popupHost.width.coerceAtLeast(1) / FrameMapper.FRAME_WIDTH.toFloat()
                        val dx = (event.rawX - downRawX) / scale
                        val dy = (event.rawY - downRawY) / scale
                        if (moved || kotlin.math.abs(dx) + kotlin.math.abs(dy) > 6f) {
                            moved = true
                            // Up to a quarter of the window may leave the 800x600 frame.
                            graveOffX = (startOffX + dx).coerceIn(-fw / 4f - 525f + fw / 2f, 800f + fw / 4f - 525f - fw / 2f)
                            graveOffY = (startOffY + dy).coerceIn(-fh / 4f - 300f + fh / 2f, 600f + fh / 4f - 300f - fh / 2f)
                            v.translationX = graveOffX * scale
                            v.translationY = graveOffY * scale
                        }
                    }
                    android.view.MotionEvent.ACTION_UP -> {
                        if (onBar) {
                            val frac = ((event.x / k - barX0 - boxW / 2f) / (barW - boxW)).coerceIn(0f, 1f)
                            val target = Math.round(frac * maxScroll)
                            if (target != graveScroll) {
                                graveScroll = target
                                showGrave(player, fusion, reopen = false)
                            }
                        } else if (!moved && joeyFusion && ids.size > 5 && event.y / k in 168f..206f &&
                            (event.x / k in 19f..60f || event.x / k in 362f..403f)) {
                            val target = (graveScroll + if (event.x / k < fw / 2f) -1 else 1).coerceIn(0, maxScroll)
                            if (target != graveScroll) {
                                graveScroll = target
                                showGrave(player, fusion, reopen = false)
                            }
                        } else if (!moved) {
                            // A tap on a card previews it in the detail panel (the reference's hover preview).
                            val slot = ((event.x / k - rowLeft) / 64f).toInt()
                            val shown = ids.getOrNull(graveScroll + slot)
                            if (event.x / k >= rowLeft && slot in 0..4 && shown != null) updateDetail(catalogById[shown])
                        }
                    }
                }
                true
            }
        }
        lockAspect(panelView, register = false)
        popupHost.addView(panelView, frameLayout(left, top, fw, fh))
        currentPopup = panelView
        val hostScale = popupHost.width.coerceAtLeast(1) / FrameMapper.FRAME_WIDTH.toFloat()
        panelView.translationX = graveOffX * hostScale
        panelView.translationY = graveOffY * hostScale
        if (reopen) {
            // REA 0x42e2c0: the window grows out of its pile (8 ticks at 30 Hz, cosine easing).
            val joeyPiles = pack.game == "joey"
            val pile = if (fusion) DuelFrame.fusionSlot(player, joeyPiles) else DuelFrame.graveSlot(player, joeyPiles)
            val dx = (pile.centerX - 525f) * hostScale
            val dy = (pile.centerY - 300f) * hostScale
            panelView.scaleY = 0.02f
            panelView.scaleX = aspectCounter * 0.02f
            panelView.translationX = dx
            panelView.translationY = dy
            android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 8 * 1000L / 30
                addUpdateListener {
                    val f = it.animatedValue as Float
                    val g = ((1.0 - kotlin.math.cos(Math.PI * f)) / 2.0).toFloat().coerceAtLeast(0.02f)
                    panelView.scaleY = g
                    panelView.scaleX = aspectCounter * g
                    panelView.translationX = dx * (1f - g)
                    panelView.translationY = dy * (1f - g)
                }
                start()
            }
        }
    }

    /**
     * S21.2: the fusion chooser - one row per fusion the ENGINE reports as
     * legal right now (result + the hand indices it already picked).
     *
     * The panel FORM is a documented port decision: the original's chooser
     * was never captured here (the shipped executable ignores synthetic
     * input, L88), so it reuses the same dialog chrome and the same
     * non-bubble popup form as the trap window, and the chooser rows carry
     * the payload, never a copy of the recipe table.
     */
    private fun showFusionChooser() {
        val st = state ?: return
        val items = FusionPresenter.items(st.fusionOptions) { id ->
            catalogById[id]?.name ?: "#$id"
        }
        if (items.isEmpty()) return
        popupMonsterZone = -1
        originalDialog.showMessage(DialogText.FUSION_TARGET) {
            showPopup(FrameRect(300f, 240f, 480f, 360f), items)
        }
    }


    // ------------------------------------------------------- rendering

    /** Diagnostic-only: records the exact flip/grave published state per frame.
     *  No behaviour change; read with `adb logcat -s PoCDiag` while reproducing. */
    private fun logBattleDiff(before: DuelState?, after: DuelState) {
        if (before == null) return
        for (side in 0..1) {
            for (z in 0..4) {
                val a = before.mon.getOrNull(side)?.getOrNull(z)
                val b = after.mon.getOrNull(side)?.getOrNull(z)
                if (b != null && (a == null || a.down != b.down)) {
                    Log.i("PoCDiag", "flip side=$side zone=$z id=${b.id} down=${b.down} pos=${b.pos}")
                }
            }
            val ga = before.gy.getOrElse(side) { emptyList() }
            val gb = after.gy.getOrElse(side) { emptyList() }
            if (ga.size != gb.size) {
                Log.i("PoCDiag", "grave side=$side ${ga.size}->${gb.size} last=${gb.lastOrNull()}")
            }
        }
    }

    /** An animation must finish first (coin toss, flying sword): later states wait for it. */
    private var stateHold = false
    private var holdCarrier: DuelState? = null
    private var fxAttackSide = 0
    private val heldStates = ArrayDeque<DuelState>()

    /** True when [state] was parked behind a coin toss; the toss starts from the board as it still is. */
    private fun holdForCoin(state: DuelState): Boolean {
        if (stateHold) {
            heldStates.addLast(state)
            return true
        }
        val before = this.state ?: return false
        if (state === holdCarrier) return false
        if (holdForRivalAttack(before, state)) return true
        val coins = com.reaprojects.poc.audio.StateDiffDetector.detect(before, state)
            .filterIsInstance<com.reaprojects.poc.audio.PocEvent.CardActivated>().filter { it.kind == "coin" }
        if (coins.isEmpty()) return false
        stateHold = true
        holdCarrier = state
        heldStates.addFirst(state)
        startCoinToss(coins, before)
        return true
    }

    /** The rival's sword flies over the board as it still is, then the outcome applies. */
    private fun holdForRivalAttack(before: DuelState, next: DuelState): Boolean {
        val (from, to) = BattleFxPresenter.rivalAttack(before, next) ?: return false
        val id = before.mon[1].getOrNull(from)?.id ?: return false
        holdCarrier = next
        heldStates.addFirst(next)
        armSword(1, from, to, id)
        return true
    }

    private fun armSword(side: Int, fromZone: Int, toZone: Int, attackerId: Int) {
        fxAttackSide = side
        fxAttackFrom = fromZone
        fxAttackTo = toZone
        battleFx.onAttack(side, fromZone, toZone, attackerId)
        // Yugi's direct attack asks for attack.wav 12 ticks in; every other attack, at the start.
        val attackDelay = if (toZone < 0 && pack.game == "yugi") ATTACK_DIRECT_TICKS * TICK_MS else 0L
        mainHandler.postDelayed({ audioDirector.playAttack() }, GameClock.delay(attackDelay))
        mainHandler.removeCallbacks(battleFxTick)
        mainHandler.post(battleFxTick)
        // The board changes (victim gone, explosion, life points) when the sword lands.
        stateHold = true
        val lpAtArm = state?.lp?.toList()
        mainHandler.postDelayed({
            val landed = heldStates.isNotEmpty()
            releaseHeldStates()
            // 40ccf0 state 7: a card that is hit asks for damage.wav even when no LP are lost
            // (nothing resolved and the life totals did not move), 32 ticks late with a reflection.
            if (fxAttackFrom >= 0 && toZone >= 0 && state?.lp?.toList() == lpAtArm) {
                mainHandler.postDelayed({ audioDirector.playCue("internal/damage.wav") }, GameClock.delay(32 * TICK_MS))
            }
            // A harmless attack produces no event: do not let the next one inherit it.
            if (landed) fxAttackFrom = -1
        }, GameClock.delay(BattleFxPresenter.SWORD_MS))
    }

    /** The tosses of one batch (Time Wizard, Goddess of Whim, Barrel Dragon): one animation, one message, then the rest. */
    private fun startCoinToss(coins: List<com.reaprojects.poc.audio.PocEvent.CardActivated>, before: DuelState) {
        val toss = coins[0]
        val hasCall = toss.cardId != CoinPresenter.BARREL_DRAGON
        val text = CoinPresenter.message(coins.map { it.zone }, hasCall = hasCall)
        val faces = coins.map { (it.zone and 1) == 0 } // result 0 = Heads
        // zone bit 1 = the call was right; Barrel Dragon has no call and its good outcome is Heads.
        val calledHeads = if (!hasCall) true else if ((toss.zone and 2) != 0) faces[0] else !faces[0]
        // The coin starts on the card that tossed it (first monster of that side with that id).
        val col = before.mon.getOrNull(toss.side)?.indexOfFirst { it?.id == toss.cardId } ?: -1
        val slot = DuelFrame.zoneRect(toss.side, col.coerceAtLeast(0), monsterRow = true)
        coinFx.onToss(((slot.left + slot.right) / 2f).toInt(), ((slot.top + slot.bottom) / 2f).toInt(), faces, calledHeads)
        mainHandler.removeCallbacks(coinFxTick)
        mainHandler.post(coinFxTick)
        // The exe plays the toss sound when the coin leaves the card; the message waits for the landing.
        // Y43afb0/Jo457520: coin.wav for each coin at ticks 16, 32 and 48.
        for (n in faces.indices) {
            mainHandler.postDelayed({ audioDirector.playCue("internal/coin.wav") }, GameClock.delay((CoinFxModel.SOUND_TICK * (n + 1)) * CoinFxModel.TICK_MS))
        }
        mainHandler.postDelayed({
            originalDialog.showMessage(text) { releaseHeldStates() }
        }, GameClock.delay(CoinFxModel.durationMs(faces.size)))
    }

    private fun releaseHeldStates() {
        stateHold = false
        while (!stateHold && heldStates.isNotEmpty()) onState(heldStates.removeFirst())
    }

    override fun onState(state: DuelState) {
        if (holdForCoin(state)) return
        if (networkMode) {
            Log.i(
                LAN_TAG,
                "state role=$lanRoleName current=${state.current} phase=${state.phase} " +
                    "lp=${state.lp} hand=${state.hand[0].size} window=${state.window.open} " +
                    "over=${state.over} winner=${state.winner}",
            )
        }
        logBattleDiff(this.state, state)
        prevState = this.state
        this.state = state
        updateFieldArt(state)
        if (!duelBegun) {
            // The first published state means the duel exists: start the music.
            duelBegun = true
            audioDirector.onDuelBegin(networkMode, state.lp[0], state.lp[1])
        }
        audioDirector.fusionInFlight = pendingFusionCards != null
        audioEvents.onState(state)
        // Life gained (not lost) has its own cue in the original.
        prevState?.let { before ->
            if (state.lp[0] > before.lp[0] || state.lp[1] > before.lp[1]) audioDirector.playCue("internal/life_up.wav")
            if (state.lp[0] != before.lp[0] || state.lp[1] != before.lp[1]) {
                // The reference changes the track once the life counter has finished counting.
                val lp = state.lp
                val amount = maxOf(kotlin.math.abs(lp[0] - before.lp[0]), kotlin.math.abs(lp[1] - before.lp[1]))
                mainHandler.postDelayed({ audioDirector.onLifeChanged(lp[0], lp[1]) }, GameClock.delay(LpRoll.durationMs(amount)))
            }
        }
        if (state.over) audioDirector.onDuelEnd()
        // A life LOSS is paid like the original (the number holds still, then
        // the counter and the orb fall together); a finished duel shows it at once.
        lpMe.onShown = { orbMe.lp = it }
        lpOpp.onShown = { orbOpp.lp = it }
        if (state.over) {
            lpMe.lp = state.lp[0]
            lpOpp.lp = state.lp[1]
        } else {
            lpMe.rollTo(state.lp[0], LP_ROLL_DELAY_MS)
            lpOpp.rollTo(state.lp[1], LP_ROLL_DELAY_MS)
        }
        if (lpMe.lp == state.lp[0]) orbMe.lp = state.lp[0]
        if (lpOpp.lp == state.lp[1]) orbOpp.lp = state.lp[1]
        renderPhasePills(state)
        renderBanner(state)
        renderTurnChange(state)
        renderHandStrip(state)
        renderDetailForSelection(state)
        // T53: arm the flip before the field is drawn, so its first frame is
        // the squashed one and not the settled card.
        resolveCardFlips(prevState, state)
        refreshField()
        // S15.6/T77: the affect icons follow the published board.
        refreshAffectIcons(state)
        // S21.7: a confirmed fusion starts the animation over its zone.
        val pendingFusion = pendingFusionCards
        if (pendingFusion != null && prevState != null) {
            val zone = summonedZone(prevState, state, 0)
            if (zone != null) {
                pendingFusionCards = null
                startFusionFx(zone, pendingFusion)
            }
        }
        if (!(state.window.open && (state.window.kind == DuelController.KIND_FLIP_WINDOW ||
                state.window.kind == DuelController.KIND_BATTLE_WINDOW))) {
            flipPrompt = false
        }
        if (!(state.window.open && state.window.kind == KIND_SUMMON_WINDOW)) {
            summonPrompt = false
        }
        if (!(state.window.open && state.window.kind == DuelController.KIND_RESPONSE_WINDOW)) {
            // S23: the discard step dies with its window (a decline, a
            // negation or a LAN peer answer all land here).
            responseCounterIndex = -1
        }
        pickRequest?.let { pick ->
            val stale = if (pick.windowBound) !state.window.open else state.current != 0 || state.over
            if (stale) clearFieldPick()
        }
        if (replayMode) {
            // Auto-play: do not show the interactive window popup; the
            // recorded action (resolve_window / activate_trap) drives it.
            if (!state.window.open || state.window.owner != 0) dismissPopup()
        } else if (!demoMode && state.window.open && state.window.owner == 0 &&
            (state.window.zones.isNotEmpty() || state.window.kind == DuelController.KIND_SELF_WINDOW ||
                state.window.kind == DuelController.KIND_FLIP_WINDOW)) {
            showWindowPopup(state)
        } else if (!state.window.open || state.window.owner != 0) {
            dismissPopup()
        }
        // Arm attack mode after the Atacar-initiated battle entry lands.
        if (pendingAttackAfterBattle && state.current == 0) {
            if (state.phase == "battle") {
                pendingAttackAfterBattle = false
                // L67b: the attacker is the monster the popup launched
                // from, not -1 (which forced a second monster tap and
                // made an enemy tap silently cancel the mode). L67c: the
                // shared arm also offers Directo on an empty rival field.
                armAttackMode(
                    if (pendingAttackZone >= 0 && state.mon[0].getOrNull(pendingAttackZone) != null) {
                        pendingAttackZone
                    } else {
                        -1
                    },
                )
            } else if (state.phase != "main1") {
                pendingAttackAfterBattle = false
            }
        }
        if (state.over && !dialogShown && demoMode) {
            dialogShown = true
            if (state.winner == 0) {
                // The controller delivers onReward right after this state.
                mainHandler.post { showRewardDialog() }
            } else {
                showEndDialog(
                    tr("Derrota"),
                    if (state.winner == 1) tr("El oponente ganó el duelo.") else tr("Sin mazo: perdiste por robo."),
                )
            }
        } else if (state.over && !dialogShown) {
            // T37 (S13.6): the human duel plays the measured end
            // sequence first (lettering -> replay prompt -> burst ->
            // prize -> slat wipe -> victory screen -> main menu).
            // pendingReward is captured the moment the state lands.
            dialogShown = true
            victoryWinner = state.winner
            if (state.exodia && ::chromeArt.isInitialized) {
                // Exodia: its own scene first, then the regular end sequence.
                ExodiaScene.play(this, chromeArt, { id -> fullArt(id) }, onCue = { audioDirector.playExodiaCue(it) }) {
                    mainHandler.postDelayed({ startVictorySequence() }, GameClock.delay(VICTORY_START_DELAY_MS))
                }
            } else {
                mainHandler.postDelayed(
                    { startVictorySequence() },
                    GameClock.delay(VICTORY_START_DELAY_MS),
                )
            }
        }
        // S22.1 replay playback: auto-feed recorded actions when it is the
        // player's turn, with a small delay so the duel is watchable.
        if (replayMode && !state.over && state.current == 0 && replayIndex < replayActions.size) {
            mainHandler.removeCallbacks(replayTick)
            mainHandler.postDelayed(replayTick, GameClock.delay(600L))
        }
        // Safety net: the recorded actions ran out while a response window for
        // the player is still open (a mismatch can leave it dangling). In
        // replay mode the popup is suppressed, so without this the viewer
        // freezes with no way to advance; decline the window once.
        if (replayMode && !state.over && replayIndex >= replayActions.size &&
            state.window.open && state.window.owner == 0) {
            mainHandler.post { controller.resolveWindow() } // fuera del publish
        }
    }

    /**
     * T37 (S13.6): fires the duel-end dialogs (win reward / defeat) - the
     * T7/T12 branches, shared by the demo path (inline, unchanged above)
     * and the end of the victory sequence.
     */
    private fun showEndDialogs(winner: Int) {
        if (networkMode) {
            // S18/T55: a LAN duel grants no collection cards (user decision);
            // the result is the whole payoff.
            when (winner) {
                0 -> showEndDialog(tr("¡Ganaste!"), tr("Le ganaste el duelo en red a %s.", peerName))
                1 -> showEndDialog(tr("Derrota"), tr("Te ganó %s en el duelo en red.", peerName))
                else -> showEndDialog(tr("Empate"), tr("El duelo en red terminó sin ganador."))
            }
            return
        }
        if (winner == 0) {
            // The controller delivers onReward right after this state.
            mainHandler.post { showRewardDialog() }
        } else {
            showEndDialog(
                tr("Derrota"),
                if (winner == 1) tr("El oponente ganó el duelo.") else tr("Sin mazo: perdiste por robo."),
            )
        }
    }

    /** In a match the scoreboard sits between the replay prompt and the rest of the end sequence. */
    private fun afterReplayPrompt(save: Boolean) {
        when {
            !inMatch -> victoryFx.answer(save)
            !matchBoardShown -> showMatchBoard(save)
        }
    }

    /** Tournament: the scoreboard after each duel; a tap goes to the next duel or to the match result. */
    private fun showMatchBoard(saveReplay: Boolean) {
        matchBoardShown = true
        Match.record(victoryWinner)
        val game = pack.game
        val board = MatchBoardView(this, chromeArt, game)
        board.setOnClickListener {
            (board.parent as? android.view.ViewGroup)?.removeView(board)
            if (Match.outcome == 0) {
                SideSwapActivity.start(
                    this, game,
                    intent.getIntExtra(EXTRA_AI_LEVEL, DEFAULT_AI_LEVEL),
                    intent.getBooleanExtra(EXTRA_FULL_DECK, false),
                )
                finish()
            } else {
                victoryWinner = Match.outcome - 1  // 1/2/3 -> player, rival, draw
                loadVictoryScreen()
                victoryFx.answer(saveReplay)
            }
        }
        addContentView(board, android.view.ViewGroup.LayoutParams(-1, -1))
    }

    /**
     * T37 (S13.6): starts the measured end sequence - the lettering art in
     * its measured frame rect, then the slat wipe, then the title wall
     * reveal ([victoryBg] stays under the dialogs; the original returns to
     * the same wall before its title screen - k319..k322).
     */
    private fun startVictorySequence() {
        val art = chromeArt.load(
            when (victoryWinner) {
                0 -> "duel/effect/duel_win_s"
                1 -> "duel/effect/duel_lose_s"
                else -> "duel/effect/duel_draw_s"
            },
        )
        letteringReady = art != null
        if (art != null) victoryLettering.setImageBitmap(art)
        loadVictoryScreen()
        // Prize assets.
        prizeCaption.setImageBitmap(chromeArt.load("duel/get/you_get_s1"))
        prizeNuevo.setImageBitmap(chromeArt.load("duel/get/card_new_s"))
        // The whole replay-prompt window (question + framed labels) is one
        // bitmap; its magenta outline matte is keyed out.
        replayDialog.setImageBitmap(
            chromeArt.loadAutoKeyed("deck_c/replay_s/w_replay_q"),
        )
        // The reward card is the revealed prize card.
        val rewards = pendingReward ?: intArrayOf()
        val rewardId = (pendingReward ?: intArrayOf()).firstOrNull()
        if (rewardId != null) {
            prizeCard.setImageBitmap(fullArt(rewardId))
            // A match pays three cards: the first is revealed, all are named.
            prizeName.text = rewards.joinToString(" · ") { catalogById[it]?.name ?: tr("Carta #%s", it) }
            prizeView.setArt(
                PrizeView.Art(
                    title = chromeArt.load("duel/get/you_get_s2"),
                    titleWhite = chromeArt.load("duel/get/you_get_s1"),
                    titleMask = chromeArt.load("duel/get/you_get_s_mask"),
                    ref1 = chromeArt.load("duel/get/you_get_ref1"),
                    ref2 = chromeArt.load("duel/get/you_get_ref2"),
                    back = PackRepository.findCardBack(listOfNotNull(getExternalFilesDir(null), filesDir), game = null, mini = false)
                        ?.let { BitmapFactory.decodeFile(it.absolutePath) },
                    newLabel = chromeArt.load("duel/get/card_new_s"),
                    newMask = chromeArt.load("duel/get/card_new_s_mask"),
                    rain = chromeArt.load("duel/get/card_new_rain"),
                    spark = chromeArt.load("duel/get/card_new_hikari"),
                ),
                fullArt(rewardId),
                pack.game == "joey",
            )
        }
        victoryFx.start(holdPrize = (pendingReward ?: intArrayOf()).isNotEmpty())
        mainHandler.removeCallbacks(victoryTick)
        mainHandler.post(victoryTick)
    }

    /** The closing screen of [victoryWinner], in `bust_up/win.txt` order. */
    private fun loadVictoryScreen() {
        victoryBg.setImageBitmap(chromeArt.loadColorKey(VictoryArt.background(victoryWinner)))
        victoryBust.setImageBitmap(chromeArt.loadColorKey("bust_up/win/win00#"))
        victoryEyes.setImageBitmap(chromeArt.loadColorKey("bust_up/win/win_e_1"))
        // win03s is an RGBA overlay (alpha <= 105): it must keep its alpha.
        victoryLetter.setImageBitmap(chromeArt.load(VictoryArt.letter(victoryWinner)))
        // The CPU's line at (346,35): one of three at random (a draw has one).
        val pick = java.util.Random().nextInt(VictoryArt.bubbleCount(victoryWinner))
        // Kaiba's draw line is `draw_f02` (Yugi's is `draw_f00`): fall back to it.
        val bubble = chromeArt.loadColorKey(VictoryArt.bubble(victoryWinner, pick))
            ?: chromeArt.loadColorKey("bust_up/win/draw_f02#s")
        victoryBubble.setImageBitmap(bubble)
        victoryMouthArt[1] = chromeArt.loadColorKey("bust_up/win/win_m_0")
        victoryMouthArt[2] = chromeArt.loadColorKey("bust_up/win/win_m_1")
    }

    private fun onReplayAnswer(save: Boolean) {
        if (save) {
            // The original asks for a name first (GUARDAR / CANCELAR).
            openReplaySave()
            return
        }
        afterReplayPrompt(false)
    }

    private fun replayDir(): File = File(repo.packDir(pack.game), "replay").apply { mkdirs() }

    private fun openReplaySave() {
        replaySaveOpen = true
        replaySaveWindow.setImageBitmap(chromeArt.loadAutoKeyed("deck_c/replay_s/w_replay_s"))
        val names = replayDir().listFiles { f -> f.name.startsWith(ReplayName.PREFIX) && f.name.endsWith(ReplayName.SUFFIX) }
            ?.sortedBy { it.name }?.map { ReplayName.label(it.name) }.orEmpty()
        replaySaveRows.removeAllViews()
        for (name in names) {
            replaySaveRows.addView(
                android.widget.TextView(this).apply {
                    text = name
                    setTextColor(if (pack.game == "joey") Color.rgb(24, 24, 24) else Color.rgb(250, 235, 190))
                    setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 13f)
                    setPadding(2, 3, 2, 3)
                    setOnClickListener { replaySaveName.setText(name) }
                },
            )
        }
        replaySaveName.setText("")
        hideReplayDialog()
        for (v in arrayOf(replaySaveWindow, replaySaveList, replaySaveName, replaySaveOk, replaySaveCancel)) {
            v.visibility = View.VISIBLE
        }
        replaySaveName.requestFocus()
        (getSystemService(INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager)
            ?.showSoftInput(replaySaveName, 0)
    }

    private fun closeReplaySave() {
        replaySaveOpen = false
        (getSystemService(INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager)
            ?.hideSoftInputFromWindow(replaySaveName.windowToken, 0)
        for (v in arrayOf(replaySaveWindow, replaySaveList, replaySaveName, replaySaveOk, replaySaveCancel)) {
            v.visibility = View.GONE
        }
    }

    private fun confirmReplaySave() {
        if (!replaySaveOpen) return
        val typed = replaySaveName.text.toString()
        closeReplaySave()
        saveReplayFile(typed)
        afterReplayPrompt(true)
    }

    private fun parseReplayFile(path: String) {
        try {
            val lines = File(path).readLines(Charsets.UTF_8)
            var inActions = false
            val acts = mutableListOf<String>()
            for (line in lines) {
                val t = line.trim()
                if (t == "actions=") { inActions = true; continue }
                if (inActions) {
                    if (t.isNotEmpty()) acts.add(t)
                } else {
                    when {
                        t.startsWith("seed=") -> duelSeed = t.substringAfter("=").toLongOrNull() ?: duelSeed
                        t.startsWith("starting_player=") -> startingPlayerSaved = t.substringAfter("=").toIntOrNull() ?: startingPlayerSaved
                    }
                }
            }
            replayActions = acts
        } catch (e: Exception) {
            replayActions = emptyList()
        }
    }

    private fun replayStep() {
        if (!replayMode || replayIndex >= replayActions.size) return
        val entry = replayActions[replayIndex]
        replayIndex++
        val parts = entry.split(" ")
        val kind = parts.getOrElse(0) { "" }
        val a = parts.getOrElse(1) { "0" }.toIntOrNull() ?: 0
        val b = parts.getOrElse(2) { "0" }.toIntOrNull() ?: 0
        when (kind) {
            "summon" -> {
                val trib = mutableListOf<Int>()
                for (z in 0..4) if ((b shr z) and 1 == 1) trib.add(z)
                controller.summonHand(a, trib.toIntArray())
            }
            "set_monster" -> {
                val trib = mutableListOf<Int>()
                for (z in 0..4) if ((b shr z) and 1 == 1) trib.add(z)
                controller.setMonster(a, trib.toIntArray())
            }
            "set_st" -> controller.setSpellTrap(a)
            "activate_spell" -> controller.activateSpell(a, b)
            "enter_battle" -> controller.enterBattle()
            "enter_main2" -> controller.enterMain2()
            "attack" -> controller.attack(a, b)
            "change_pos" -> controller.changePos(a)
            "activate_trap" -> controller.activateTrap(a, b)
            "activate_set" -> controller.activateSet(a)
            "activate_monster" -> controller.activateMonster(a, b)
            "flip_target" -> controller.chooseFlipTarget(a)
            "resolve_window" -> controller.resolveWindow()
            // S23: the recorded response answer (a counter hand index, b the
            // Jammer discard) - without this branch a replay would stall on
            // the open response window.
            "activate_response" -> activateResponse(a, b)
            "end_turn" -> controller.endTurn()
            "fusion_summon" -> {
                // parts: fusion_summon result 0:idx 1:idx ...
                val result = a
                val refs = mutableListOf<Int>()
                for (i in 3 until parts.size) {
                    val seg = parts[i]
                    val fromField = if (seg.startsWith("1:")) 1 else 0
                    val idx = seg.substringAfter(":").toIntOrNull() ?: 0
                    refs.add(fromField)
                    refs.add(idx)
                }
                controller.fusionSummon(result, refs.toIntArray())
            }
        }
    }

    private fun saveReplayFile(typedName: String = "") {
        // S22.1: functional replay save. Writes a self-describing text file
        // with the duel's initial decks, starting player and action log.
        // Full playback (Modo Repetición) is a declared follow-up.
        try {
            val dir = replayDir()
            val stamp = java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.US).format(java.util.Date())
            val taken = dir.list()?.toSet().orEmpty()
            val out = File(dir, ReplayName.unique(taken, ReplayName.fileName(typedName, stamp)))
            val sb = StringBuilder()
            sb.append("PoC replay v1\n")
            sb.append("game=${pack.game}\n")
            sb.append("winner=$victoryWinner\n")
            sb.append("seed=$duelSeed\n")
            sb.append("starting_player=${if (startingPlayerSaved == 0) 0 else 1}\n")
            sb.append("actions=\n")
            val ctrl = controller as? com.reaprojects.poc.duel.DuelController
            sb.append(ctrl?.replayLog() ?: "")
            out.writeText(sb.toString(), Charsets.UTF_8)
        } catch (e: Exception) {
            // Best effort: never crash the end flow.
        }
    }

    /** Drives the S22 phase machine. */
    private fun runVictoryTick() {
        val frame = victoryFx.tick()
        if (frame == null) return
        when (frame.phase) {
            VictoryFxPresenter.Phase.LETTERING -> {
                victoryLettering.visibility = if (letteringReady) View.VISIBLE else View.GONE
                victoryDim.visibility = View.VISIBLE
                victoryWipe.visibility = View.GONE
                victoryBg.visibility = View.GONE
                hideVictoryScreen()
                hidePrize(); hideReplayDialog()
            }
            VictoryFxPresenter.Phase.REPLAY -> {
                victoryLettering.visibility = View.GONE
                victoryDim.visibility = View.VISIBLE
                victoryWipe.visibility = View.GONE
                victoryBg.visibility = View.GONE
                hideVictoryScreen()
                hidePrize()
                if (!replaySaveOpen) {
                    replayDialog.visibility = View.VISIBLE
                    replayYes.visibility = View.VISIBLE
                    replayNo.visibility = View.VISIBLE
                }
            }
            VictoryFxPresenter.Phase.BURST -> {
                victoryLettering.visibility = View.GONE
                victoryDim.visibility = View.GONE
                victoryWipe.visibility = View.GONE
                victoryBg.visibility = View.GONE
                hideVictoryScreen()
                hideReplayDialog(); hidePrize()
                // Burst is approximated with the star particles already in
                // the field view; nothing extra to draw here.
            }
            VictoryFxPresenter.Phase.PRIZE -> {
                victoryLettering.visibility = View.GONE
                victoryDim.visibility = View.GONE
                victoryWipe.visibility = View.GONE
                victoryBg.visibility = View.GONE
                hideVictoryScreen()
                hideReplayDialog()
                showPrize(frame.progress)
            }
            VictoryFxPresenter.Phase.WIPE -> {
                victoryLettering.visibility = View.GONE
                victoryDim.visibility = View.GONE
                victoryWipe.visibility = View.VISIBLE
                victoryWipe.wipeProgress = frame.progress
                victoryWipe.invalidate()
                victoryBg.visibility = View.GONE
                hideVictoryScreen()
                hideReplayDialog(); hidePrize()
            }
            VictoryFxPresenter.Phase.VICTORY -> {
                victoryLettering.visibility = View.GONE
                victoryDim.visibility = View.GONE
                victoryWipe.visibility = View.VISIBLE
                victoryWipe.wipeProgress = 1f
                victoryWipe.invalidate()
                // The original shows no prompt here: the screen holds for
                // 6.90 s and then fades to the main menu by itself.
                setVictoryScreenAlpha(1f)
                victoryBg.visibility = View.VISIBLE
                victoryBust.visibility = View.VISIBLE
                victoryEyes.visibility = View.VISIBLE
                victoryLetter.visibility = View.VISIBLE
                victoryBubble.visibility = View.VISIBLE
                // Measured talking mouth: bare -> m_0 -> m_1 -> m_0.
                val elapsed = (frame.progress * VictoryFxPresenter.VICTORY_MS).toLong()
                val mouth = VictoryFxPresenter.mouthState(elapsed)
                val art = if (mouth == 0) null else victoryMouthArt[mouth]
                if (art != null) {
                    victoryMouth.setImageBitmap(art)
                    victoryMouth.visibility = View.VISIBLE
                } else {
                    victoryMouth.visibility = View.GONE
                }
                hideReplayDialog(); hidePrize()
            }
            VictoryFxPresenter.Phase.VANISH -> {
                // 0.50 s fade to black before leaving for the main menu.
                setVictoryScreenAlpha(1f - frame.progress)
            }
            VictoryFxPresenter.Phase.DONE -> {
                mainHandler.removeCallbacks(victoryTick)
                finish()
                return
            }
        }
        if (frame.phase == VictoryFxPresenter.Phase.DONE) return
        val due = victoryFx.dueInMs()
        mainHandler.postDelayed(victoryTick, GameClock.delay(if (due != null) due.coerceAtMost(16L) else 16L))
    }

    /** Hides every S22 victory-screen layer and restores its alpha. */
    private fun hideVictoryScreen() {
        setVictoryScreenAlpha(1f)
        victoryBust.visibility = View.GONE
        victoryEyes.visibility = View.GONE
        victoryLetter.visibility = View.GONE
        victoryBubble.visibility = View.GONE
        victoryMouth.visibility = View.GONE
    }

    private fun setVictoryScreenAlpha(alpha: Float) {
        victoryBg.alpha = alpha
        victoryBust.alpha = alpha
        victoryEyes.alpha = alpha
        victoryLetter.alpha = alpha
        victoryBubble.alpha = alpha
        victoryMouth.alpha = alpha
    }

    /** The reference's reward scene ([PrizeFx]); the old caption/card/new views stay hidden. */
    private fun showPrize(progress: Float) {
        prizeView.visibility = View.VISIBLE
        val ms = (progress * VictoryFxPresenter.PRIZE_MS).toLong()
        prizeView.update(ms)
        prizeName.visibility = if (PrizeFx.counter(ms) > 0x300) View.VISIBLE else View.GONE
    }

    private fun hidePrize() {
        prizeView.visibility = View.GONE
        prizeCaption.visibility = View.GONE
        prizeCard.visibility = View.GONE
        prizeName.visibility = View.GONE
        prizeNuevo.visibility = View.GONE
    }

    private fun hideReplayDialog() {
        replayDialog.visibility = View.GONE
        replayYes.visibility = View.GONE
        replayNo.visibility = View.GONE
    }

    /**
     * S22: the replay-prompt hit area. The window bitmap already bakes the
     * framed "SÍ"/"NO" labels, so the views are invisible targets over the
     * measured boxes: (314,440) 75x19 and (409,440) 77x19.
     */
    private fun replayChoiceArea(onClick: () -> Unit): View = View(this).apply {
        setBackgroundColor(Color.TRANSPARENT)
        visibility = View.GONE
        isClickable = true
        isFocusable = true
        setOnClickListener { onClick() }
    }

    /**
     * Phase pills from the STATIC `duel/phase/pha_s_<code>.bmp` sprites:
     * 80x180 = four 40x90 cells, two owners (blue-gem row at y=0, red-gem
     * row at y=90) by two states (tan body at x=0, whitened "current"
     * body at x=40). The art is cached per cell instead of being re-cropped
     * on every state publish.
     */
    private fun renderPhasePills(state: DuelState) {
        // T36: while the flip plays it owns the column - a state
        // publish mid-flip must not swap the static cells underneath.
        if (::flip.isInitialized && flip.isActive) return
        val animKey = state.current * 16 + DuelFrame.PHASE_ORDER.indexOf(state.phase)
        if (animKey != phaseAnimKey) { phaseAnimKey = animKey; phaseFade = 0 }
        val ownerRow = if (state.current == 0) 0 else DuelFrame.pillCellHeight(pack.game).toInt()
        for ((i, phase) in DuelFrame.PHASE_ORDER.withIndex()) {
            val code = DuelFrame.PHASE_CODES.getValue(phase)
            val lit = state.phase == phase
            val cell = if (lit) currentPillCell(code, ownerRow) else pillCell(code, ownerRow, false)
            val image = phasePills[i]
            if (cell != null) {
                image.setImageBitmap(cell)
                image.visibility = View.VISIBLE
                phasePillLabels[i].visibility = View.GONE
            } else {
                image.visibility = View.GONE
                phasePillLabels[i].apply {
                    visibility = View.VISIBLE
                    setTextColor(if (lit) Color.rgb(255, 224, 80) else 0xFF8090C0.toInt())
                }
            }
        }
    }

    // Rest-state animation of the current phase (REA 0x460bb0 / 0x4631e0, one step per 30 Hz tick).
    private var phaseFade = 0
    private var phaseAnimKey = -1
    private var phaseAnimTicks = 0
    private val phaseAnimTick = Runnable { runPhaseAnimTick() }

    // Ground Collapse overlay (REA 0x4497d0: ten 3-bit states, entry 1..7, art chinka[state / 2]).
    private lateinit var blockedViews: List<ImageView>
    private val blockedStep = IntArray(10)
    private var blockedSprites: List<Bitmap?>? = null

    private fun stepBlockedZones() {
        if (!::blockedViews.isInitialized) return
        val masks = state?.blocked ?: return
        for (i in 0 until 10) {
            val on = ((masks.getOrNull(i / 5) ?: 0) shr (i % 5)) and 1 == 1
            val before = blockedStep[i]
            blockedStep[i] = if (!on) 0 else if (before == 0) 1 else minOf(7, before + 1)
            val view = blockedViews[i]
            if (!on) {
                if (view.visibility != View.GONE) view.visibility = View.GONE
                continue
            }
            if (blockedStep[i] == before && view.visibility == View.VISIBLE) continue
            val sprites = blockedSprites ?: (1..4).map { chromeArt.load("duel/effect/chinka$it") }.also { blockedSprites = it }
            view.setImageBitmap(sprites.getOrNull(blockedStep[i] / 2))
            view.visibility = View.VISIBLE
        }
    }

    private fun runPhaseAnimTick() {
        mainHandler.postDelayed(phaseAnimTick, GameClock.delay(33L))
        phaseAnimTicks++
        stepBlockedZones()
        if (phaseFade < 0x100) phaseFade += if (phaseAnimKey and 15 == 3 && phaseFade in 0x40 until 0x80) 4 else 8
        else if (pack.game == "joey") { phaseFade += 8; if (phaseFade > 0x3ff) phaseFade = 0x100 }
        val st = state ?: return
        if (::flip.isInitialized && flip.isActive) return
        val i = DuelFrame.PHASE_ORDER.indexOf(st.phase)
        if (i < 0 || pack.game == "yugi" && phaseFade > 0x80) return
        val code = DuelFrame.PHASE_CODES.getValue(st.phase)
        val ownerRow = if (st.current == 0) 0 else DuelFrame.pillCellHeight(pack.game).toInt()
        currentPillCell(code, ownerRow)?.let { phasePills[i].setImageBitmap(it) }
    }

    /**
     * The lit cell of the current phase: Yugi/Joey fade it in over the idle cell during the first
     * 0x80 units (alpha 2 * fade), Joey then pulses it (127 + |cos| >> 9) from 0x100 to 0x300;
     * Kaiba steps through its strip cells 1..7 with (tick >> 2) & 15 < 7.
     */
    private fun currentPillCell(code: String, ownerRow: Int): Bitmap? {
        if (pack.game == "kaiba") {
            val strip = chromeArt.load("duel/phase/ph_${if (ownerRow == 0) "b" else "r"}_$code") ?: return null
            val cw = strip.width / 8
            val step = (phaseAnimTicks shr 2) and 15
            val cell = if (step < 7) step + 1 else 1
            return ChromeArt.chromaGreen(Bitmap.createBitmap(strip, cell * cw, 0, cw, strip.height))
        }
        val alpha = when {
            phaseFade < 0x80 -> (phaseFade shl 1) and 0xff
            pack.game == "joey" && phaseFade in 0x100 until 0x300 ->
                127 + kotlin.math.abs(TutorialMath.cosFx((phaseFade - 256) / 2) shr 9)
            else -> 255
        }
        val full = pillCell(code, ownerRow, true) ?: return null
        if (alpha >= 255) return full
        val idle = pillCell(code, ownerRow, false) ?: return full
        val out = Bitmap.createBitmap(full.width, full.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawBitmap(idle, 0f, 0f, null)
        canvas.drawBitmap(full, 0f, 0f, android.graphics.Paint().apply { this.alpha = alpha })
        return out
    }

    /** One 40x90 cell of `pha_s_<code>`, green-keyed, cached. */
    private fun pillCell(code: String, ownerRow: Int, lit: Boolean): Bitmap? {
        val key = "$code|$ownerRow|$lit"
        pillCells[key]?.let { return it }
        if (pack.game == "kaiba") {
            // Strip of eight cells: 0 is the idle plate, 1 the lit one; blue for the player, red for the rival.
            val strip = chromeArt.load("duel/phase/ph_${if (ownerRow == 0) "b" else "r"}_$code") ?: return null
            val cw = strip.width / 8
            val kaibaCell = ChromeArt.chromaGreen(Bitmap.createBitmap(strip, if (lit) cw else 0, 0, cw, strip.height))
            pillCells[key] = kaibaCell
            return kaibaCell
        }
        val sheet = chromeArt.load("duel/phase/pha_s_$code") ?: return null
        val ch = DuelFrame.pillCellHeight(pack.game).toInt()
        if (sheet.width < 80 || sheet.height < 2 * ch) return null
        val x = if (lit) 40 else 0
        val cell = Bitmap.createBitmap(sheet, x, ownerRow, 40, ch)
        val keyed = ChromeArt.chromaGreen(cell)
        pillCells[key] = keyed
        return keyed
    }

    /** Phase banner art on CHANGE only, auto-hidden after 1.5 s. */
    private fun renderBanner(state: DuelState) {
        val changed = PhaseBannerPresenter.isPhaseChange(prevPhase, state.phase)
        prevPhase = state.phase
        // A republish of the SAME phase is not a phase change: leave the
        // running banner (and its shimmer clock) untouched so it keeps the
        // measured dwell instead of being hidden by unrelated state traffic.
        if (!changed) return
        val asset = PhaseBannerPresenter.bannerAsset(state.phase, state.current == 0)
        mainHandler.removeCallbacks(bannerHider)
        mainHandler.removeCallbacks(bannerTick)
        if (asset.isEmpty()) {
            banner.visibility = View.GONE
            bannerShown = ""
            return
        }
        bannerPhase = state.phase
        bannerTurn = state.current == 0
        bannerStartMs = GameClock.now()
        bannerShown = ""
        banner.visibility = View.VISIBLE
        runBannerTick()
        mainHandler.postDelayed(bannerHider, GameClock.delay(PhaseBannerPresenter.SHOW_MS))
    }

    /**
     * T54 (S17): keeps the banner on the sprite [PhaseBannerPresenter]
     * selects - step 0 is the plain phase art, 1..7 are Battle Phase's
     * shipped バトルきらり sparkle frames (`e_ba_<b|r>1..7`), two 30 Hz frames
     * each, exactly the cadence the original capture pulses at.
     */
    private fun runBannerTick() {
        if (!::banner.isInitialized) return
        val frame = PhaseBannerPresenter.frame(
            elapsedMs = GameClock.now() - bannerStartMs,
            phase = bannerPhase,
            playerTurn = bannerTurn,
        )
        if (!frame.visible) {
            banner.visibility = View.GONE
            return
        }
        if (frame.asset != bannerShown) {
            val art = chromeArt.loadColorKey(frame.asset)
            if (art == null) {
                banner.visibility = View.GONE
                return
            }
            banner.setImageBitmap(art)
            bannerShown = frame.asset
        }
        mainHandler.postDelayed(bannerTick, GameClock.delay(16L))
    }

    /**
     * T34 (S13.3): on a turn-side change, flash the blue transition band
     * then drop the "TURNO DEL SIGUIENTE JUGADOR" wordmark whose glyph
     * body cycles cyan -> red -> yellow (measured from the original
     * capture series k093..k101, L71/L73). The wordmark is drawn (no
     * shipped asset) and auto-hides after its dwell.
     */
    private fun renderTurnChange(state: DuelState) {
        val side = state.current
        val prev = prevTurnSide
        prevTurnSide = side
        // First publish seeds the side; a real change fires the sequence.
        if (prev == null || prev == side || state.over) return
        // T41 (S14.4, L78): the original plays ONE turn-change effect,
        // chosen at random - the port used to fire the wordmark + the
        // blue flash + the pill flip TOGETHER. All three are timer
        // driven, so the chosen one advances on its own after the
        // turn_change audio (no tap), matching the original.
        turnBanner.cancel()
        flip.cancel()
        when (kotlin.random.Random.nextInt(3)) {
            0 -> {
                turnBanner.onTurnChanged()
                mainHandler.removeCallbacks(turnBannerTick)
                mainHandler.post(turnBannerTick)
            }
            1 -> {
                turnBanner.flash()
                mainHandler.removeCallbacks(turnBannerTick)
                mainHandler.post(turnBannerTick)
            }
            else -> {
                flip.onOwnerChanged(toOpponent = side == 1)
                mainHandler.removeCallbacks(flipTick)
                mainHandler.post(flipTick)
            }
        }
    }

    /** Drives every pill through the nine-frame flip sheet, then static. */
    private fun runFlipTick() {
        val f = flip.tick()
        if (f != null) {
            renderPillFlip(f)
            flip.dueInMs()?.let { mainHandler.postDelayed(flipTick, GameClock.delay(it)) }
        } else {
            state?.let { renderPhasePills(it) }
        }
    }

    /** One 40x90 frame of `pha_{b|r}_<code>` over every pill slot. */
    private fun renderPillFlip(f: FlipPresenter.Flip) {
        if (pack.game == "joey" || pack.game == "kaiba") { renderTickFlip(f); return }
        val dir = if (f.toRed) "b" else "r"
        for ((i, phase) in DuelFrame.PHASE_ORDER.withIndex()) {
            val code = DuelFrame.PHASE_CODES.getValue(phase)
            val sheet = chromeArt.load("duel/phase/pha_${dir}_$code") ?: continue
            val ch = DuelFrame.pillCellHeight(pack.game).toInt()
            if (sheet.width < f.frame * 40 + 40 || sheet.height < ch) continue
            val cell = ChromeArt.chromaGreen(
                Bitmap.createBitmap(sheet, f.frame * 40, 0, 40, ch),
            )
            phasePills[i].setImageBitmap(cell)
            phasePills[i].visibility = View.VISIBLE
            phasePillLabels[i].visibility = View.GONE
        }
    }

    /**
     * REA normal_duel `_draw_phase_panel` (Joey) and `_draw_phase_panel_kaiba`: each pill starts
     * t = intro - 24k - 64 with intro = 8 per tick. Joey shows the previous owner's idle cell until
     * t >= 0, then its strip backwards (cell 8 - min(t,64)/8). Kaiba swaps strip colour at t = 0x80
     * while the cell is peeled from the left by up to 17 px behind `ph_mask`.
     */
    private fun renderTickFlip(f: FlipPresenter.Flip) {
        val joey = pack.game == "joey"
        val newOwner = if (f.toRed) 1 else 0
        val ch = DuelFrame.pillCellHeight(pack.game).toInt()
        val mask = if (joey) null else chromeArt.load("duel/phase/ph_mask")?.let { ChromeArt.chromaGreen(it) }
        for ((i, phase) in DuelFrame.PHASE_ORDER.withIndex()) {
            val code = DuelFrame.PHASE_CODES.getValue(phase)
            val t = f.frame * 8 - i * 24 - 0x40
            val cell: Bitmap? = if (joey) {
                if (t < 0) {
                    pillCell(code, if (newOwner == 0) ch else 0, false)
                } else {
                    val c = 8 - (minOf(t, 64) shr 3)
                    chromeArt.load("duel/phase/pha_${if (newOwner == 0) "b" else "r"}_$code")
                        ?.takeIf { it.width >= c * 40 + 40 && it.height >= ch }
                        ?.let { ChromeArt.chromaGreen(Bitmap.createBitmap(it, c * 40, 0, 40, ch)) }
                }
            } else {
                val blue = ((if (t < 0x80) 1 else 0) xor newOwner) == 0
                chromeArt.load("duel/phase/ph_${if (blue) "b" else "r"}_$code")?.let { strip ->
                    val cw = strip.width / 8
                    val left = if (t in 1..0xff) ((0x80 - maxOf(kotlin.math.abs(t - 0x80), 0x40)) * 17) / 64 else 0
                    val out = Bitmap.createBitmap(cw, strip.height, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(out)
                    val first = ChromeArt.chromaGreen(Bitmap.createBitmap(strip, 0, 0, cw, strip.height))
                    canvas.drawBitmap(first, Rect(left, 0, cw, strip.height), Rect(0, 0, cw - left, strip.height), null)
                    if (left > 0 && mask != null) canvas.drawBitmap(mask, 0f, -1f, null)
                    out
                }
            }
            if (cell == null) continue
            phasePills[i].setImageBitmap(cell)
            phasePills[i].visibility = View.VISIBLE
            phasePillLabels[i].visibility = View.GONE
        }
    }

    /** Drives the flash sweep + wordmark color cycle; hides when idle. */
    private fun runTurnBannerTick() {
        var more = false
        turnBanner.flashTick()?.let { flash ->
            more = true
            turnFlash.visibility = View.VISIBLE
            turnFlash.alpha = if (flash.progress < 0.5f) {
                (flash.progress * 2f).coerceIn(0f, 1f)
            } else {
                ((1f - flash.progress) * 2f).coerceIn(0f, 1f)
            }
        } ?: run { turnFlash.visibility = View.GONE; turnFlash.alpha = 0f }
        turnBanner.bannerTick()?.let { bannerFrame ->
            more = true
            turnWordmark.setTextColor(bannerFrame.color)
            turnWordmark.visibility = View.VISIBLE
            // Fade the last ~20% of the dwell.
            turnWordmark.alpha = if (bannerFrame.progress > 0.8f) {
                ((1f - bannerFrame.progress) / 0.2f).coerceIn(0f, 1f)
            } else {
                1f
            }
        } ?: run { turnWordmark.visibility = View.GONE }
        if (more) {
            turnBanner.dueInMs()?.let { mainHandler.postDelayed(turnBannerTick, GameClock.delay(it)) }
        }
    }

    private fun renderHandStrip(state: DuelState) {
        handStrip.removeAllViews()
        if (::liftedCard.isInitialized) liftedCard.visibility = View.GONE
        if (::liftedFrame.isInitialized) liftedFrame.visibility = View.GONE
        val cards = state.hand[0]
        // Raw frame px inside the virtual 800x600 frame: dp() here
        // multiplied by density (~2.5 on the emulator) and oversize the
        // cards ~2.5x (L34 root cause 2). Each card fills a PITCH-wide
        // cell with the measured HAND_WIDTH art left-aligned (the 10 px
        // seam matches the original, where the frames touch) so taps
        // anywhere in the cell select the card. Hard-capped per the L35
        // no-uncapped-loop rule.
        val count = minOf(cards.size, DuelFrame.MAX_HAND_CARDS)
        // T20: the row is centred per card count and the pitch compresses
        // once it stops fitting, so no card is ever cut by the frame edge.
        val pitch = DuelFrame.handPitch(count)
        val leading = (DuelFrame.handRowLeft(count) - DuelFrame.HAND_VIEWPORT.left).toInt()
        if (leading > 0) {
            handStrip.addView(View(this), LinearLayout.LayoutParams(leading, 1))
        }
        for (index in 0 until count) {
            val id = cards[index]
            val image = ImageView(this).apply {
                layoutParams = LinearLayout.LayoutParams(
                    pitch.toInt().coerceAtLeast(1),
                    DuelFrame.HAND_HEIGHT.toInt(),
                )
                scaleType = ImageView.ScaleType.FIT_CENTER
                setPadding(0, 0, (pitch - DuelFrame.HAND_WIDTH).toInt().coerceAtLeast(0), 0)
                if (index == selectedHandIndex) {
                    // T42 (S14.5): the lifted copy is drawn by the
                    // overlay OUTSIDE the scroll view (the HSW clipped
                    // the raised card at its top edge); the strip slot
                    // stays invisible but clickable, so tapping the
                    // lifted card reselects the same card.
                    alpha = 0f
                }
                setImageBitmap(fullArt(id))
                setOnClickListener { selectHand(index) }
            }
            // T23 (S12.1): NO aspect lock. The lock counter-scaled the
            // card to sy, leaving it at 55.8 of the measured 93 frame px
            // (9.8% of the field width vs the original's 16.3%): the hand
            // read as thin, cut cards. Frame geometry + full-bleed
            // matches the original's composition exactly (same box,
            // pitch, top and visible fraction as orig_c_frame.png).
            handStrip.addView(image)
        }
        applyDealToHandStrip()
        // T42/T38: the selected card re-drawn lifted over the field.
        val selected = selectedHandIndex
        if (selected in 0 until count && ::liftedCard.isInitialized) {
            val rect = DuelFrame.handCardRect(selected, count)
            liftedCard.layoutParams = frameLayout(rect.left, rect.top, rect.width, rect.height)
            liftedCard.setImageBitmap(fullArt(cards[selected]))
            val ring = if (pack.game == "joey") chromeArt.loadAutoKeyed("duel/card/card_waku#l") else null
            liftedCard.foreground = if (ring == null) stapleDrawable() else null
            liftedCard.translationY = -DuelFrame.HAND_SELECTED_LIFT
            liftedCard.alpha = 1f
            liftedCard.visibility = View.VISIBLE
            if (ring != null) {
                val pad = 4f * rect.width / 100f
                liftedFrame.layoutParams = frameLayout(rect.left - pad, rect.top - pad, rect.width + 2 * pad, rect.height + 2 * pad)
                liftedFrame.setImageBitmap(ring)
                liftedFrame.translationY = -DuelFrame.HAND_SELECTED_LIFT
                liftedFrame.visibility = View.VISIBLE
            }
        }
    }

    /**
     * T38 (S14.1): the original's selection staple over a lifted hand
     * card (measured hv201, L77): a celeste #5CDCE8 top bar across the
     * card + two ~96 px side rails at its edges (the capture shows a
     * 101 px top bar with rails ~4 px outside a 93 px card; the rails
     * sit at the art edges here so the foreground stays unclipped).
     */
    private fun stapleDrawable(): android.graphics.drawable.Drawable =
        object : android.graphics.drawable.Drawable() {
            private val paint = Paint().apply { color = STAPLE_COLOR }
            override fun draw(canvas: Canvas) {
                val w = DuelFrame.HAND_WIDTH.toInt()
                canvas.drawRect(0f, 0f, w.toFloat(), STAPLE_BAR_H, paint)
                canvas.drawRect(0f, 0f, STAPLE_RAIL_W, DuelFrame.HAND_SELECTED_RAIL_H, paint)
                canvas.drawRect(
                    w - STAPLE_RAIL_W, 0f, w.toFloat(), DuelFrame.HAND_SELECTED_RAIL_H, paint,
                )
            }

            override fun setAlpha(alpha: Int) = Unit
            override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) = Unit
            @Deprecated("Deprecated in android.graphics")
            override fun getOpacity(): Int = android.graphics.PixelFormat.TRANSLUCENT
        }

    private fun updateDetail(card: CatalogCard?) {
        val content = DetailPresenter.present(card)
        if (!content.show) {
            detailCard.setImageDrawable(null)
            detailName.text = ""
            detailDesc.text = ""
            detailDivider.visibility = View.GONE
            detailStats.visibility = View.GONE
            return
        }
        // Native 200x290 art filling the panel interior (5,66)-(205,356),
        // stretched with the panel chrome like every T20 fixture element.
        detailCard.setImageBitmap(card?.let { fullArt(it.id) })
        detailName.text = content.name
        detailDesc.text = content.description
        if (content.statsLine != null) {
            detailStats.text = content.statsLine
            detailDivider.visibility = View.VISIBLE
            detailStats.visibility = View.VISIBLE
        } else {
            detailDivider.visibility = View.GONE
            detailStats.visibility = View.GONE
        }
    }

    /** Keeps the panel synced with the selection across state publishes. */
    private fun renderDetailForSelection(state: DuelState) {
        // T11f: while a summon cut-in shows, its card wins over the hand
        // selection (reference: the panel shows the involved card).
        val hold = cutInDetailHold
        if (hold != null) {
            catalogById[hold]?.let { updateDetail(it) }
            return
        }
        if (selectedHandIndex in state.hand[0].indices) {
            updateDetail(catalogById[state.hand[0][selectedHandIndex]])
        }
    }

    override fun onReward(cards: IntArray) {
        NewCardBadge.mark(cards)
        pendingReward = cards
        audioDirector.onReward()
    }

    // ------------------------------------------------------ demo (T9a/S9)

    /** Logs every demo event under the `PoCDemo` tag and overlays the end. */
    override fun onDemoEvent(event: DemoEvent) {
        Log.i(DemoLog.TAG, DemoLog.line(event))
        when (event) {
            is DemoEvent.Finished ->
                showDemoOverlay(if (event.hitCap) DEMO_OVERLAY_FAILED else DEMO_OVERLAY_DONE)
            is DemoEvent.Failed -> showDemoOverlay(DEMO_OVERLAY_FAILED)
            else -> Unit  // Started/Progress are log-only
        }
    }

    private fun showDemoOverlay(text: String) {
        if (!::demoOverlay.isInitialized) return
        demoOverlay.text = text
        demoOverlay.setBackgroundColor(
            if (text == DEMO_OVERLAY_DONE) 0xCC226622.toInt() else 0xCC662222.toInt(),
        )
        demoOverlay.visibility = View.VISIBLE
    }

    override fun onIllegal(kind: String, error: Int) {
        audioDirector.playCue("internal/unable.wav")
        // S21.7: a rejected fusion must not leave a pending animation.
        if (pendingFusionCards != null) {
            pendingFusionCards = null
            mainHandler.removeCallbacks(fusionFxTick)
        mainHandler.removeCallbacks(destroyFxTick)
        mainHandler.removeCallbacks(activateFxTick)
        mainHandler.removeCallbacks(setFxTick)
        mainHandler.removeCallbacks(affectTick)
        mainHandler.removeCallbacks(specialSummonTick)
            fusionFx.cancel()
            duelView.setFusionFx(null)
        }
        mainHandler.removeCallbacks(destroyFxTick)
        destroyFx.cancel()
        duelView.setDestroyFx(emptyList())
        mainHandler.removeCallbacks(activateFxTick)
        activateFx.cancel()
        duelView.setActivateFx(null)
        mainHandler.removeCallbacks(coinFxTick)
        coinFx.cancel()
        duelView.setCoinFx(null)
        mainHandler.removeCallbacks(setFxTick)
        setFx.cancel()
        duelView.setSetFx(null)
        mainHandler.removeCallbacks(tributeFxTick)
        tributeFx.cancel()
        duelView.setTributeFx(null)
        mainHandler.removeCallbacks(diceFxTick)
        diceFxPresenter.cancel()
        duelView.setDiceFx(emptyList())
        mainHandler.removeCallbacks(vijaFxTick)
        vijaFxPresenter.cancel()
        duelView.setVijaFx(emptyList())
        mainHandler.removeCallbacks(affectTick)
        duelView.setAffectIcons(emptyList(), 0f)
        mainHandler.removeCallbacks(specialSummonTick)
        specialSummonFx.cancel()
        duelView.setSpecialSummonFx(null)
        if (fxAttackFrom >= 0) {
            // T32: a rejected action must not leave the attacker parked mid-field.
            fxAttackFrom = -1
            battleFx.cancel()
            mainHandler.removeCallbacks(battleFxTick)
            duelView.setFx(null)
            // T45: same rule for the summon shine.
            summonFx.cancel()
            mainHandler.removeCallbacks(summonFxTick)
            duelView.setSummonFx(null)
            // T53: and for any card caught mid-flip.
            cardFlips.cancel()
            mainHandler.removeCallbacks(cardFlipTick)
        mainHandler.removeCallbacks(fusionFxTick)
        mainHandler.removeCallbacks(destroyFxTick)
        mainHandler.removeCallbacks(activateFxTick)
        mainHandler.removeCallbacks(setFxTick)
        mainHandler.removeCallbacks(affectTick)
        mainHandler.removeCallbacks(specialSummonTick)
            duelView.setCardFlips(emptyList())
        }
        if (!showHelpNotice(error)) {
            Toast.makeText(this, tr("Acción no válida: %s (%s)", kind, ActionErrors.name(error)), Toast.LENGTH_SHORT).show()
        }
    }

    /**
     * The original's `duel/help/helpNN` notice: why the card cannot act (REA `DuelHelp`).
     * Our engine reports the reason as an error code, so the notice appears on rejection
     * instead of on a hover click. Returns false when the pack ships no art for it.
     */
    private fun showHelpNotice(error: Int): Boolean {
        val index = when (error) {
            ActionErrors.NO_MONSTERS_TO_TRIBUTE, ActionErrors.INVALID_TRIBUTES -> 1
            ActionErrors.CANNOT_CHANGE_YET -> 2
            ActionErrors.ALREADY_SUMMONED -> 3
            ActionErrors.ALREADY_CHANGED -> 4
            ActionErrors.ALREADY_ATTACKED -> 9
            ActionErrors.ZONE_FULL -> 12
            ActionErrors.WRONG_PHASE, ActionErrors.INVALID_CARD_TYPE, ActionErrors.NO_EFFECT -> 5
            else -> return false
        }
        val art = chromeArt.load("duel/help/help%02d_%s".format(index, GameLanguage.current.art)) ?: return false
        val notice = ImageView(this).apply {
            setImageBitmap(art)
            scaleType = ImageView.ScaleType.FIT_XY
        }
        lockAspect(notice, register = false)
        popupHost.addView(notice, frameLayout(525f - art.width / 2f, 420f, art.width.toFloat(), art.height.toFloat()))
        mainHandler.postDelayed({ popupHost.removeView(notice) }, 1500)
        return true
    }

    override fun onFatal(message: String) {
        if (dialogShown) return
        dialogShown = true
        AlertDialog.Builder(this)
            .setTitle(if (networkMode) tr("Conexión") else tr("Error"))
            .setMessage(message)
            .setPositiveButton(tr("Salir")) { _, _ -> finish() }
            .setCancelable(false)
            .showThemed(this, intent.getStringExtra(EXTRA_GAME) ?: "yugi")
    }

    private fun refreshField() {
        val state = state ?: return
        val highlights = LinkedHashSet(tributeMarks)
        if (attackFromZone >= 0) highlights.add(attackFromZone)
        // S21.6: field materials picked for the armed fusion.
        fusionSelection?.materials?.forEach { if (it.fromField) highlights.add(it.index) }
        duelView.update(state, highlights)
    }

    // ------------------------------------------------------------ audio

    /** Diff-event sink (main thread): playback + cut-in + battle motion. */
    private fun onDuelEvents(events: List<com.reaprojects.poc.audio.PocEvent>) {
        // A rival fusion plays the fusion sequence (43a460 / Jo4524f0 / 439d20), never reborn.
        val rivalFusion = events.filterIsInstance<com.reaprojects.poc.audio.PocEvent.SpecialSummoned>()
            .any { it.side == 1 && catalogById[it.cardId]?.subType == "Fusion" }
        if (rivalFusion) {
            fun later(tick: Long, cue: String) =
                mainHandler.postDelayed({ audioDirector.playCue(cue) }, GameClock.delay(tick * TICK_MS))
            later(1, "internal/fusion1.wav")
            when (pack.game) {
                "kaiba" -> later(96, "internal/ka13.wav")
                "joey" -> later(16, "internal/joey_12.wav")
                else -> { later(16, "internal/yugi_12.wav"); later(96, "internal/yugi_13.wav") }
            }
            later(96, "internal/fusion2.wav")
            if (pack.game == "kaiba" && events.any { it is com.reaprojects.poc.audio.PocEvent.SpecialSummoned && it.cardId == 379 }) {
                audioDirector.playMusicOnce("m_ulti")
            }
        }
        val wasInFlight = audioDirector.fusionInFlight
        if (rivalFusion) audioDirector.fusionInFlight = true
        audioDirector.onEvents(events)
        audioDirector.fusionInFlight = wasInFlight
        // 0x43a970: the equip card's flight asks for equip.wav on arrival (0xc0, 24 ticks in).
        if (events.any { it is com.reaprojects.poc.audio.PocEvent.SpellActivated && catalogById[it.cardId]?.spellTrapType == "Equip" }) {
            mainHandler.postDelayed({ audioDirector.playCue("internal/equip.wav") }, GameClock.delay(24 * TICK_MS))
        }
        // T11f: second consumer of the SAME detector output - one
        // cut-in model at a time, non-blocking (see CutInPresenter).
        val cutInModel = cutIn.onEvents(events)
        if (cutInModel != null && events.any { it is com.reaprojects.poc.audio.PocEvent.Damage }) {
            // The rival's reaction comes after the strike has landed and the
            // number has held a while (footage: ~1.5 s after the number shows).
            mainHandler.postDelayed({ showCutIn(cutInModel) }, GameClock.delay(CUTIN_REACTION_DELAY_MS))
        } else {
            showCutIn(cutInModel)
        }
        // T32: third consumer - resolve the armed attack / derive the
        // AI battle from the same diff batch.
        resolveBattleFx(events)
        // T45: fourth consumer - the rival's summon shine.
        resolveSummonFx(events)
        // S15.3/T47: a spell/trap activation flashes the kouka rays. T74:
        // traps, flip effects and GY self-triggers come from the native
        // activation log (CardActivated); hand spells keep the inferred
        // SpellActivated too. One flash per snapshot either way.
        // Dice roll: the core logs the result in the activation's zone (1..6),
        // the same payload the web port passes as the Dice fx `amount`.
        val diceRolls = events.filterIsInstance<com.reaprojects.poc.audio.PocEvent.CardActivated>()
            .filter { it.kind == "dice" }
        if (diceRolls.isNotEmpty()) {
            // The web FxSystem uses the `single` policy for Dice: when a batch
            // carries several rolls, the LAST one replaces the earlier ones.
            // Match that instead of drawing every roll with the first result.
            val roll = diceRolls.last().zone
            mainHandler.post {
                diceFxPresenter.onRoll(1, roll)
                // Y43aab0/Jo456b90: dice.wav at ticks 64 and 80 of the roll.
                for (tick in DICE_SOUND_TICKS) {
                    mainHandler.postDelayed({ audioDirector.playCue("internal/dice.wav") }, GameClock.delay(tick * TICK_MS))
                }
                mainHandler.removeCallbacks(diceFxTick)
                mainHandler.post(diceFxTick)
            }
        }
        // Destiny Board win: the Spirit Message zones come from the published
        // state (the core has no vija activation), as in the web fxPush.
        events.filterIsInstance<com.reaprojects.poc.audio.PocEvent.DuelWon>()
            .firstOrNull()?.let { win ->
                val destinyIds = setOf(1528, 1541, 1542, 1543, 1544)
                val zones = state?.st?.getOrNull(win.winner).orEmpty()
                    .mapIndexed { i, card -> i to card?.id }
                    .filter { it.second in destinyIds }
                    .map { it.first }
                if (zones.isNotEmpty()) {
                    mainHandler.post {
                        vijaFxPresenter.onWin(zones)
                        mainHandler.removeCallbacks(vijaFxTick)
                        mainHandler.post(vijaFxTick)
                    }
                }
            }
        // Seal of the Ancients: show the rival's face-down cards (nothing changes on the field).
        if (events.any { it is com.reaprojects.poc.audio.PocEvent.CardActivated && it.kind == "reveal" && it.side == 0 }) {
            val st = state
            if (st != null) {
                val names = { id: Int -> catalogById[id]?.name ?: "#$id" }
                val monsters = st.mon.getOrNull(1).orEmpty().filterNotNull().filter { it.down }.map { names(it.id) }
                val spellTraps = st.st.getOrNull(1).orEmpty().filterNotNull().filter { it.down }.map { names(it.id) }
                RevealPresenter.message(monsters, spellTraps)?.let { text ->
                    mainHandler.post { originalDialog.showMessage(text) {} }
                }
            }
        }
        // A deck shuffle is not a card activation: it has its own animation.
        events.filterIsInstance<com.reaprojects.poc.audio.PocEvent.CardActivated>()
            .firstOrNull { it.kind == "shuffle" }
            ?.let { startShuffleFx(it.side) }
        if (events.any {
                it is com.reaprojects.poc.audio.PocEvent.SpellActivated ||
                    (it is com.reaprojects.poc.audio.PocEvent.CardActivated && it.kind != "shuffle" && it.kind != "coin" && it.kind != "reveal" && it.kind != "dice")
            }) {
            activateFx.onActivated(
                cardId = events.firstNotNullOfOrNull {
                    when (it) {
                        is com.reaprojects.poc.audio.PocEvent.SpellActivated -> it.cardId
                        is com.reaprojects.poc.audio.PocEvent.CardActivated -> it.cardId
                        else -> null
                    }
                } ?: 0,
            )
            mainHandler.removeCallbacks(activateFxTick)
            mainHandler.post(activateFxTick)
        }
        // S15.5/T78: a special summon plays the swirl on its zone.
        events.filterIsInstance<com.reaprojects.poc.audio.PocEvent.SpecialSummoned>()
            .firstOrNull()
            ?.let { event ->
                specialSummonFx.onSummoned(event.side, event.zone, event.defense, event.cardId)
                mainHandler.removeCallbacks(specialSummonTick)
                mainHandler.post(specialSummonTick)
            }
        // S15.2/T75: a face-down arrival is the set flash on that zone.
        for (event in events) {
            when (event) {
                is com.reaprojects.poc.audio.PocEvent.MonsterSet -> {
                    setFx.onSet(event.side, event.zone, monster = true)
                    mainHandler.removeCallbacks(setFxTick)
                    mainHandler.post(setFxTick)
                }
                is com.reaprojects.poc.audio.PocEvent.SpellTrapSet -> {
                    setFx.onSet(event.side, event.zone, monster = false)
                    mainHandler.removeCallbacks(setFxTick)
                    mainHandler.post(setFxTick)
                }
                else -> {}
            }
        }
        // WindowOpen: the popup appears with the next state publish; the
        // audio cue is the only immediate feedback (kept from T7).
    }

    // -------------------------------------------------------- cut-ins (T11f)

    /**
     * Shows one [CutInPresenter.CutInModel]: presents its card in the
     * detail panel (hold), hands the model to the overlay and arms the
     * hide timer (replacing any previous one - one cut-in at a time).
     */
    private fun showCutIn(model: CutInPresenter.CutInModel?) {
        if (model == null || PortSettings.quickPlay) return
        model.artPath?.removePrefix(CutInPresenter.JOEY_SUMMON_PREFIX)?.toIntOrNull()?.takeIf {
            model.artPath.startsWith(CutInPresenter.JOEY_SUMMON_PREFIX)
        }?.let { card ->
            startJoeySummon(card, model)
            return
        }
        if (model.artPath == null && model.scene == null && model.text == null) {
            // A voice line with no picture (the rival's activation of most cards).
            playCutInVoices(model)
            return
        }
        if (model.detailCardId != null) {
            cutInDetailHold = model.detailCardId
            catalogById[model.detailCardId]?.let { updateDetail(it) }
        }
        mainHandler.removeCallbacks(cutInHider)
        mainHandler.removeCallbacks(cutInTick)
        mainHandler.removeCallbacks(battleFxTick)
        cutInOverlay.show(model)
        playCutInVoices(model)  // the rival's line from the exe's sound table
        model.music?.let { audioDirector.playMusicOnce(it.removePrefix("stream/").removeSuffix(".wav"), model.durationMs) }
        mainHandler.postDelayed(cutInHider, GameClock.delay(model.durationMs))
        // A cut-in that shows up mid-battle (the flip of the defender, the damage reaction) must not
        // stop the battle timeline: its clock keeps running, so the next tick draws the right frame
        // and the last one clears the field. Without this the number stayed on the target forever.
        if (battleFx.dueInMs() != null) mainHandler.post(battleFxTick)
    }

    /** Joey's own summon scene (Red-Eyes B. Dragon / Panther Warrior); the cut-in overlay stays out of it. */
    private fun startJoeySummon(card: Int, model: CutInPresenter.CutInModel) {
        val folder = "bust_up/summon/${JoeySummonFx.layout(card)}"
        val art = JoeySummonFx.Art(
            background = chromeArt.load("$folder/kanji_haikei"),
            mask = chromeArt.load("bust_up/summon/mask"),
            portrait = chromeArt.loadAutoKeyed("bust_up/summon/reaction11"),
            mouth1 = chromeArt.loadAutoKeyed("bust_up/summon/reaction11_kuti1"),
            mouth2 = chromeArt.loadAutoKeyed("bust_up/summon/reaction11_kuti2"),
            label = chromeArt.loadAutoKeyed("$folder/moji_s"),
        )
        if (model.detailCardId != null) catalogById[model.detailCardId]?.let { updateDetail(it) }
        playCutInVoices(model)
        audioDirector.playMusicOnce("m_red", JOEY_SCENE_MS)
        joeySummonView.start(
            art,
            CutInPresenter.JOEY_VOICE_TICKS,
            onVoice = { audioDirector.playCue(JoeySummonFx.voice(card)) },
            onEnd = { runCutInTick() },
        )
    }

    /** The cut-in's line, then (strong summons) the card's own line once the first has finished. */
    private fun playCutInVoices(model: CutInPresenter.CutInModel) {
        model.voice?.let { audioDirector.playCue(it) }
        model.voiceAfter?.let { second ->
            val wait = CutInDurations.forVoice(model.voice) ?: CutInPresenter.REACTION_MS
            mainHandler.postDelayed({ audioDirector.playCue(second) }, GameClock.delay(wait))
        }
    }

    /** Hide timer: fade out, release the detail hold, flush pending work. */
    private fun onCutInHidden() {
        cutInOverlay.hideAnimated()
        cutInDetailHold = null  // KEEP the involved card (documented choice)
        runCutInTick()
    }

    /**
     * Rate-limit flush: shows the coalesced LATEST rate-limited event
     * once the window is free; re-arms while something stays pending.
     */
    private fun runCutInTick() {
        val next = cutIn.tick()
        if (next != null) {
            showCutIn(next)
            return
        }
        cutIn.pendingDueInMs()?.let { delay -> mainHandler.postDelayed(cutInTick, GameClock.delay(delay)) }
    }

    // -------------------------------------------------- battle motion (T32)

    /**
     * Verification hook (`--ez fx_demo true`): plays every effect overlay once, 3 s apart, over fixed empty
     * zones, so a screen recording can be diffed against the original footage without depending on the
     * hand or the AI (`python -m parity.video_events`). Each step logs `PocFxDemo <name> <n>` for syncing.
     * No effect on a normal duel.
     */
    private fun runFxDemo() {
        val steps = listOf<Pair<String, () -> Unit>>(
            "set" to {
                setFx.onSet(0, 1, monster = true)
                mainHandler.removeCallbacks(setFxTick)
                mainHandler.post(setFxTick)
            },
            "set_trap" to {
                setFx.onSet(0, 3, monster = false)
                mainHandler.removeCallbacks(setFxTick)
                mainHandler.post(setFxTick)
            },
            "activate" to {
                activateFx.onActivated()
                mainHandler.removeCallbacks(activateFxTick)
                mainHandler.post(activateFxTick)
            },
            "special_summon" to {
                specialSummonFx.onSummoned(0, 2, false)
                mainHandler.removeCallbacks(specialSummonTick)
                mainHandler.post(specialSummonTick)
            },
            "summon_shine" to {
                summonFx.onSummon(1, 2)
                mainHandler.removeCallbacks(summonFxTick)
                mainHandler.post(summonFxTick)
            },
            "destroy" to {
                destroyFx.onDestroyed(0, 3)
                mainHandler.removeCallbacks(destroyFxTick)
                mainHandler.post(destroyFxTick)
            },
            "shuffle_player_deck" to { startShuffleFx(0) },
            "shuffle_rival_deck" to { startShuffleFx(1) },
            "attack_destroy" to {
                battleFx.onAttack(0, 0, 1, 0)
                battleFx.resolve(damage = 1000, victimDestroyed = true, attackerAlive = true)
                mainHandler.removeCallbacks(battleFxTick)
                mainHandler.post(battleFxTick)
            },
            // Cut-ins of the rival's face (card 21 = Summoned Skull, a signature monster; card 0 = Blue-Eyes, ATK 3000).
            "cutin_summon_scene" to { demoCutIn(com.reaprojects.poc.audio.PocEvent.MonsterSummoned(1, 21)) },
            "cutin_o1_spell" to { demoCutIn(com.reaprojects.poc.audio.PocEvent.CardActivated(0, 0, "spell", -1)) },
            "cutin_o2_trap" to { demoCutIn(com.reaprojects.poc.audio.PocEvent.CardActivated(0, 0, "trap", 2)) },
            "cutin_o3_rival_strong" to { demoCutIn(com.reaprojects.poc.audio.PocEvent.MonsterSummoned(1, 0)) },
            "cutin_o4_human_strong" to { demoCutIn(com.reaprojects.poc.audio.PocEvent.MonsterSummoned(0, 0)) },
            "cutin_activate_scene" to { demoCutIn(com.reaprojects.poc.audio.PocEvent.CardActivated(1, 347, "spell", -1)) },
            "cutin_d_rival_damage" to { demoCutIn(com.reaprojects.poc.audio.PocEvent.Damage(1, 2500, true)) },
        )
        steps.forEachIndexed { index, (name, play) ->
            mainHandler.postDelayed(
                {
                    Log.i("PocFxDemo", "$name ${index + 1}")
                    play()
                },
                GameClock.delay(FX_DEMO_FIRST_MS + index * FX_DEMO_GAP_MS),
            )
        }
    }

    private fun startShuffleFx(seat: Int) {
        shuffleFx.onShuffle(seat)
        mainHandler.removeCallbacks(shuffleFxTick)
        mainHandler.post(shuffleFxTick)
    }

    private fun runShuffleFxTick() {
        val frame = shuffleFx.tick()
        duelView.setShuffleFx(frame)
        if (frame?.sound == true) audioDirector.playCue("internal/card_move.wav")
        shuffleFx.dueInMs()?.let { mainHandler.postDelayed(shuffleFxTick, GameClock.delay(it)) }
    }

    private fun demoCutIn(event: com.reaprojects.poc.audio.PocEvent) {
        cutIn.onEvent(event)?.let { showCutIn(it) }
    }

    /** Arms the human attack's motion and starts its ticker. */
    private fun armBattleFx(fromZone: Int, toZone: Int) {
        val id = state?.mon?.get(0)?.getOrNull(fromZone)?.id ?: return
        armSword(0, fromZone, toZone, id)
    }

    private fun runBattleFxTick() {
        duelView.setFx(battleFx.tick())
        battleFx.dueInMs()?.let { delay -> mainHandler.postDelayed(battleFxTick, GameClock.delay(delay)) }
    }

    // ------------------------------------------------ summon shine (T45/T52)

    /**
     * T52: turns a SPECIAL rival summon into the shine.
     *
     * The original shows this effect only for special summons and a few named
     * card interactions; an ordinary summon has no effect at all. Gating on
     * [com.reaprojects.poc.audio.PocEvent.MonsterSummoned.special] is what keeps
     * the port from firing the shine on every rival summon, which was the
     * reported bug. The engine has no special-summon signal yet, so nothing
     * fires today — by design, not by accident.
     */
    private fun resolveSummonFx(events: List<com.reaprojects.poc.audio.PocEvent>) {
        val summon = events.filterIsInstance<com.reaprojects.poc.audio.PocEvent.MonsterSummoned>()
            .firstOrNull { !it.special } ?: return
        val zone = summonedZone(prevState, state, summon.side) ?: return
        summonFx.onSummon(summon.side, zone)
        mainHandler.removeCallbacks(summonFxTick)
        mainHandler.post(summonFxTick)
    }

    private fun runSummonFxTick() {
        duelView.setSummonFx(summonFx.tick())
        summonFx.dueInMs()?.let { delay -> mainHandler.postDelayed(summonFxTick, GameClock.delay(delay)) }
    }

    /**
     * T53 (S16): starts a flip for every monster whose face-down state changed
     * between the previous publish and this one. The original reveals a
     * face-down monster by collapsing it to its bottom edge and unfolding again
     * (measured: 8 frames, see [CardFlipPresenter]); the port did this
     * instantly, so a set monster appeared face-up with no transition at all.
     */
    private fun resolveCardFlips(before: DuelState?, after: DuelState?) {
        if (before == null || after == null) return
        var armed = false
        for (player in 0..1) {
            for (zone in 0..4) {
                val was = before.mon[player].getOrNull(zone) ?: continue
                val now = after.mon[player].getOrNull(zone) ?: continue
                // A different card in the slot is a replacement, not a flip.
                if (was.id != now.id || was.down == now.down) continue
                cardFlips.onFlip(player, zone, toFaceUp = !now.down)
                armed = true
            }
        }
        // Jo43d810 / Ka42fff0: a card reaching the banished pile asks for ignore.wav.
        if (pack.game != "yugi" && (0..1).any { (after.banished.getOrNull(it)?.size ?: 0) > (before.banished.getOrNull(it)?.size ?: 0) }) {
            audioDirector.playCue("internal/ignore.wav")
        }
        // 4062b0 -> 4077f0: a position change asks for card_open (Joey: card_move).
        var repositioned = false
        for (player in 0..1) for (zone in 0..4) {
            val was = before.mon[player].getOrNull(zone) ?: continue
            val now = after.mon[player].getOrNull(zone) ?: continue
            if (was.id == now.id && was.down == now.down && was.pos != now.pos) repositioned = true
        }
        if (repositioned) audioDirector.playCue(if (pack.game == "joey") "internal/card_move.wav" else "internal/card_open.wav")
        if (!armed) return
        audioDirector.playCue("internal/card_open.wav")  // the card turning over
        mainHandler.removeCallbacks(cardFlipTick)
        mainHandler.removeCallbacks(fusionFxTick)
        mainHandler.removeCallbacks(destroyFxTick)
        mainHandler.removeCallbacks(activateFxTick)
        mainHandler.removeCallbacks(setFxTick)
        mainHandler.removeCallbacks(affectTick)
        mainHandler.removeCallbacks(specialSummonTick)
        duelView.setCardFlips(cardFlips.tick())
        mainHandler.post(cardFlipTick)
    }

    // ------------------------------------------------ fusion animation (S21.7)

    /** Starts the measured fusion effect over the zone the result lands in. */
    private fun startFusionFx(zone: Int, cards: List<Pair<Int, FrameRect>>) {
        // 43a460 / Jo4524f0 / 439d20: fusion1 at tick 1, the human's line at 32, fusion2 at 96.
        fun later(tick: Long, cue: String) =
            mainHandler.postDelayed({ audioDirector.playCue(cue) }, GameClock.delay(tick * TICK_MS))
        later(1, "internal/fusion1.wav")
        later(32, when (pack.game) { "kaiba" -> "internal/ka50.wav"; "joey" -> "internal/joey_50.wav"; else -> "internal/yugi_50.wav" })
        later(96, "internal/fusion2.wav")
        // Kaiba 43f2c0: only the Ultimate Dragon (17b) starts m_ulti.
        if (pack.game == "kaiba" && state?.mon?.get(0)?.getOrNull(zone)?.id == 379) audioDirector.playMusicOnce("m_ulti")
        val rect = DuelFrame.zoneRect(0, zone, monsterRow = true)
        fusionFx.start(
            GameClock.now(),
            zone,
            (rect.left + rect.right) / 2f,
            (rect.top + rect.bottom) / 2f,
            cards,
        )
        mainHandler.removeCallbacks(fusionFxTick)
        mainHandler.removeCallbacks(destroyFxTick)
        mainHandler.removeCallbacks(activateFxTick)
        mainHandler.removeCallbacks(setFxTick)
        mainHandler.removeCallbacks(affectTick)
        mainHandler.removeCallbacks(specialSummonTick)
        mainHandler.post(fusionFxTick)
    }

    /** One animation frame; stops by itself once the timeline is over. */
    private fun runFusionFxTick() {
        val frame = fusionFx.frame(GameClock.now())
        duelView.setFusionFx(frame)
        if (frame != null) mainHandler.postDelayed(fusionFxTick, GameClock.delay(33L))
    }

    private fun runCardFlipTick() {
        duelView.setCardFlips(cardFlips.tick())
        cardFlips.dueInMs()?.let { delay -> mainHandler.postDelayed(cardFlipTick, GameClock.delay(delay)) }
    }

    /** First zone of [side] that was empty before the publish and holds a monster now. */
    private fun summonedZone(before: DuelState?, after: DuelState?, side: Int): Int? {
        if (before == null || after == null) return null
        for (z in 0..4) {
            if (before.mon[side].getOrNull(z) == null && after.mon[side].getOrNull(z) != null) return z
        }
        return null
    }

    /**
     * T32: turns one diff batch into battle motion.
     *
     * - Human attack armed in [armBattleFx]: the Damage/MonsterDestroyed
     *   events for side 1 are its outcome (window-delayed attacks resolve
     *   in a later batch); the attacker survives iff its zone still holds
     *   a monster in the just-published state.
     * - Otherwise a battle-derived batch: an AI attack leaves a destroyed
     *   monster AND battle damage for the same side - the victim zone
     *   comes from the prevState/state delta (tribute sacrifices carry no
     *   damage, so they never spawn motion). MVP note: an AI battle that
     *   destroys nothing (won vs defense) has no observable zone delta
     *   and is skipped.
     */
    private fun resolveBattleFx(events: List<com.reaprojects.poc.audio.PocEvent>) {
        val damage = events.filterIsInstance<com.reaprojects.poc.audio.PocEvent.Damage>()
        val destroyed = events.filterIsInstance<com.reaprojects.poc.audio.PocEvent.MonsterDestroyed>()
        if (damage.isEmpty() && destroyed.isEmpty()) return

        if (fxAttackFrom >= 0) {
            val victimSide = 1 - fxAttackSide
            val victimDamage = damage.firstOrNull { it.side == victimSide }
            // The attacker's controller pays when its ATK is below the target's: the original
            // (`06-06-53`, Summoned Skull) still drops the number on the TARGET zone, sword first,
            // number ~1.4 s later, the cut-in 1.5 s after that.
            val attackerDamage = damage.firstOrNull { it.side == fxAttackSide }
            val victimGone = destroyed.any { it.side == victimSide }
            val attackerGone = destroyed.any { it.side == fxAttackSide }
            if (victimDamage == null && attackerDamage == null && !victimGone && !attackerGone) return
            val alive = state?.mon?.get(fxAttackSide)?.getOrNull(fxAttackFrom) != null
            fxAttackFrom = -1
            // Reference: a hit the target survives is reflected back (dmg_ref sweep) and the cards
            // that took it shake. The engine exposes no per-card hit flags, so a survivor that
            // was in the clash counts as hit.
            val targetHit = fxAttackTo >= 0
            val reflect = targetHit && !victimGone
            battleFx.resolve(
                victimDamage?.amount ?: attackerDamage?.amount ?: 0, victimGone, alive,
                reflection = reflect,
                shakeAttacker = alive && attackerDamage != null,
                shakeVictim = targetHit && !victimGone,
            )
            mainHandler.removeCallbacks(battleFxTick)
            mainHandler.post(battleFxTick)
            return
        }

        for (ev in destroyed) {
            if (damage.none { it.side == ev.side }) continue
            val zone = destroyedZone(prevState, state, ev.side) ?: continue
            val amount = damage.firstOrNull { it.side == ev.side }?.amount ?: 0
            battleFx.onImpactOnly(1 - ev.side, zone, amount, victimDestroyed = true)
            mainHandler.removeCallbacks(battleFxTick)
            mainHandler.post(battleFxTick)
            break // one motion at a time
        }

        // S15.4/T48: a destroyed monster with NO damage for its side was
        // removed by a card effect (Dark Hole...), not by a battle. The
        // battle timeline draws nothing for it, so the effect destruction
        // plays the same measured 7-frame explosion on every freed zone.
        val effectDestroyed = destroyed.filter { ev -> damage.none { it.side == ev.side } }
        // `destroy_effect` -> card_normal_brake, `explosion` (battle) -> card_attacked_brake.
        for (ev in destroyed) {
            audioDirector.playCue(if (ev in effectDestroyed) "internal/card_normal_brake.wav" else "internal/card_attacked_brake.wav")
        }
        if (effectDestroyed.isNotEmpty()) {
            var armed = false
            for ((side, events) in effectDestroyed.groupBy { it.side }) {
                for ((index, zone) in destroyedZones(prevState, state, side).take(events.size).withIndex()) {
                    destroyFx.onDestroyed(
                        side, zone, events[index].cardId,
                        prevState?.mon?.get(side)?.getOrNull(zone)?.pos == "def",
                    )
                    armed = true
                }
            }
            if (armed) {
                mainHandler.removeCallbacks(destroyFxTick)
                mainHandler.post(destroyFxTick)
            }
        }
    }

    /** Every zone of [side] that held a monster before the publish and does not anymore. */
    private fun destroyedZones(before: DuelState?, after: DuelState?, side: Int): List<Int> {
        if (before == null || after == null) return emptyList()
        val zones = mutableListOf<Int>()
        for (z in 0..4) {
            if (before.mon[side].getOrNull(z) != null && after.mon[side].getOrNull(z) == null) {
                zones.add(z)
            }
        }
        return zones
    }

    /** S15.4/T48: one frame of every running destruction explosion. */
    private fun runDestroyFxTick() {
        duelView.setDestroyFx(destroyFx.frames())
        destroyFx.dueInMs()?.let { mainHandler.postDelayed(destroyFxTick, GameClock.delay(it)) }
    }

    /** S15.3/T47: one frame of the activation rays. */
    private fun runActivateFxTick() {
        duelView.setActivateFx(activateFx.frame())
        activateFx.dueInMs()?.let { mainHandler.postDelayed(activateFxTick, GameClock.delay(it)) }
    }

    /** One frame of the coin toss. */
    private fun runCoinFxTick() {
        duelView.setCoinFx(coinFx.frame())
        coinFx.dueInMs()?.let { mainHandler.postDelayed(coinFxTick, GameClock.delay(it)) }
    }

    /** S15.2/T75: one frame of the set flash. */
    private fun runSetFxTick() {
        duelView.setSetFx(setFx.frame())
        setFx.dueInMs()?.let { mainHandler.postDelayed(setFxTick, GameClock.delay(it)) }
    }

    /** S24: one frame of the tribute sacrifice flash. */
    private fun runTributeFxTick() {
        duelView.setTributeFx(tributeFx.frame())
        tributeFx.dueInMs()?.let { mainHandler.postDelayed(tributeFxTick, GameClock.delay(it)) }
    }

    /** Approximate dice / vija frames (real art, inferred timing). */
    private fun runDiceFxTick() {
        duelView.setDiceFx(diceFxPresenter.frame()?.ops.orEmpty())
        diceFxPresenter.dueInMs()?.let { mainHandler.postDelayed(diceFxTick, GameClock.delay(it)) }
    }

    private fun runVijaFxTick() {
        duelView.setVijaFx(vijaFxPresenter.frame()?.ops.orEmpty())
        vijaFxPresenter.dueInMs()?.let { mainHandler.postDelayed(vijaFxTick, GameClock.delay(it)) }
    }

    /**
     * S15.6/T77: recompute the affect icons for [current] and keep the pulse
     * running only while at least one icon is on the board.
     */
    private fun refreshAffectIcons(current: DuelState) {
        val marks = affectIcons.marks(current) { id -> catalogById[id]?.spellTrapType ?: "" }
        mainHandler.removeCallbacks(affectTick)
        duelView.setAffectIcons(marks, affectIcons.alpha())
        if (marks.isNotEmpty()) mainHandler.postDelayed(affectTick, GameClock.delay(AffectIconPresenter.FRAME_MS))
    }

    /** S15.5/T78: one frame of the special summon swirl. */
    private fun runSpecialSummonTick() {
        duelView.setSpecialSummonFx(specialSummonFx.frame())
        specialSummonFx.dueInMs()?.let { mainHandler.postDelayed(specialSummonTick, GameClock.delay(it)) }
    }

    private fun runAffectTick() {
        val current = state ?: return
        val marks = affectIcons.marks(current) { id -> catalogById[id]?.spellTrapType ?: "" }
        if (marks.isEmpty()) {
            duelView.setAffectIcons(emptyList(), 0f)
            return
        }
        duelView.setAffectIcons(marks, affectIcons.alpha())
        mainHandler.postDelayed(affectTick, GameClock.delay(AffectIconPresenter.FRAME_MS))
    }

    /** First zone of [side] that held a monster before the publish and does not anymore. */
    private fun destroyedZone(before: DuelState?, after: DuelState?, side: Int): Int? {
        if (before == null || after == null) return null
        for (z in 0..4) {
            if (before.mon[side].getOrNull(z) != null && after.mon[side].getOrNull(z) == null) return z
        }
        return null
    }

    private fun toggleMute() {
        val muted = !audioDirector.muted
        audioDirector.setMuted(muted)
        getSharedPreferences(PREFS_AUDIO, MODE_PRIVATE).edit().putBoolean(KEY_MUTED, muted).apply()
        muteButton.text = if (muted) "🔇" else "🔊"
    }

    // ------------------------------------------------------- mode hints

    private fun refreshHint() {
        val text = when {
            pickRequest != null -> pickRequest!!.message
            fusionSelection != null -> fusionSelection!!.hint()
            // The reference's tribute hint (mobile_pointer): dlg 5 for a single tribute, else dlg 3 for the first and dlg 4 for the next.
            tributeNeeded >= 0 -> when {
                tributeNeeded == 1 -> DialogText.ONE_TRIBUTE
                tributeMarks.isEmpty() -> DialogText.FIRST_TRIBUTE
                else -> DialogText.SECOND_TRIBUTE
            }
            attackMode && attackFromZone < 0 -> tr("Toca tu monstruo para atacar.")
            attackMode -> tr("Toca el monstruo enemigo objetivo.")
            changeMode -> tr("Toca tu monstruo para cambiar su posición.")
            responseCounterIndex >= 0 ->
                tr("Magic Jammer: toca una carta de tu mano para descartarla.")
            else -> null
        }
        val banner = if (tributeNeeded == 1) {
            chromeArt.load("duel/help/help01_" + GameLanguage.current.art)
        } else {
            null
        }
        tributeBanner.setImageBitmap(banner)
        tributeBanner.visibility = if (banner != null && text != null) View.VISIBLE else View.GONE
        if (text == null) {
            hintBar.visibility = View.GONE
        } else {
            hintBar.text = text
            hintBar.visibility = View.VISIBLE
        }
    }

    private fun showRewardDialog() {
        val cards = pendingReward ?: intArrayOf()
        val total = collection.count()
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(8), dp(16), dp(8))
        }
        if (cards.isNotEmpty()) {
            val id = cards[0]
            content.addView(ImageView(this@DuelActivity).apply {
                layoutParams = LinearLayout.LayoutParams(dp(140), dp(203)).apply { gravity = Gravity.CENTER }
                scaleType = ImageView.ScaleType.FIT_CENTER
                setImageBitmap(fullArt(id))
            })
            content.addView(TextView(this@DuelActivity).apply {
                text = catalogById[id]?.name ?: tr("Carta #%s", id)
                textSize = 18f
                gravity = Gravity.CENTER
            })
        }
        content.addView(TextView(this@DuelActivity).apply {
            text = tr("¡Victoria! Ganaste %s carta(s).\nColección: %s cartas", cards.size, total)
            textSize = 15f
            gravity = Gravity.CENTER
        })
        AlertDialog.Builder(this)
            .setTitle(tr("Recompensa"))
            .setView(content)
            .setPositiveButton(tr("Continuar")) { _, _ -> finish() }
            .setCancelable(false)
            .showThemed(this, intent.getStringExtra(EXTRA_GAME) ?: "yugi")
    }

    private fun showEndDialog(title: String, message: String) {
        AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton(tr("Continuar")) { _, _ -> finish() }
            .setCancelable(false)
            .showThemed(this, intent.getStringExtra(EXTRA_GAME) ?: "yugi")
    }

    // ------------------------------------------------------------- art

    // Synchronized: miniArt is called from the field view (main thread,
    // but state publishes can interleave with hand rendering).
    @Synchronized
    private fun miniArt(id: Int): Bitmap? = miniCache.getOrPut(id) { decodeCard(id, mini = true) }

    @Synchronized
    private fun fullArt(id: Int): Bitmap? = fullCache.getOrPut(id) { decodeCard(id, mini = false) }

    private fun decodeCard(id: Int, mini: Boolean): Bitmap? {
        val dir = File(repo.packDir(pack.game), "cards")
        val base = if (mini) "${id}_mini" else id.toString()
        for (ext in arrayOf("webp", "bmp", "png")) {
            val file = File(dir, "$base.$ext")
            if (file.isFile) return BitmapFactory.decodeFile(file.absolutePath)
        }
        // Only ~half the pack ships `<id>_mini`; without this fallback those
        // cards had NO thumbnail in the graveyard viewer (S6). Scale the full
        // face-up art into the thumb slot, like the original's gravelist.
        return if (mini) decodeCard(id, mini = false) else null
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        /** Cards the winner of a best-of-3 match is paid (original 0x434ba0). */
        private const val MATCH_REWARD_CARDS = 3
        private const val TICK_MS = 33L
        private const val JOEY_SCENE_MS = 40 * 33L + 16 * 33L
        private const val ATTACK_DIRECT_TICKS = 12L
        private val DICE_SOUND_TICKS = longArrayOf(64L, 80L)
        const val EXTRA_GAME = "game"

        /**
         * S2/S13 (REA, Yugi_Pc.exe): the Monster Reborn chooser is the same
         * generic list viewer as the graveyard (ctor FUN_0042e820, vtable
         * 0x59b0f8, draw FUN_0042e2c0). Decoded grid: exactly five 40x58
         * thumbnails at x = 397+i*64, y = 300; frame origin is an INFERENCE
         * from that center and the 421x170 PNG (315,215) — the exe's exact
         * +0x2c/+0x30 offset and script params 89/81/141 are UNDECODED.
         * Side 0 = own / 1 = rival is likewise an inference (revive-pick.ts).
         * Frame-local cell x = 62+i*64 (the panel is placed at 315,215).
         */
        const val REVIVE_PER_PAGE = 5
        // D12: Spear Cretin's OnDestroyedSelf window (handler 0x55d7a0).
        private const val SPEAR_CRETIN_ID = 1116
        // D12: Rigras Leever's OnFlipSelf window (handler 0x560880): the
        // answering player picks a card of the OTHER hand, shown face-down.
        private const val RIGRAS_LEEVER_ID = 1256
        private const val DREAMSPRITE_ID = 1522
        private const val ANCIENT_LAMP_ID = 1243
        internal const val RIGRAS_HAND_PICK_PREFIX = "rigras_hand:"
        /** Same shape as the Jammer hand-discard choice: 1 + hand index. */
        internal fun rigrasHandChoice(index: Int): Int = index + 1
        const val REVIVE_CELL_X0 = 62f
        const val REVIVE_CELL_PITCH = 64f
        internal fun reviveCellX(i: Int): Float = REVIVE_CELL_X0 + REVIVE_CELL_PITCH * i
        internal fun reviveMaxScroll(count: Int): Int = maxOf(0, count - REVIVE_PER_PAGE)
        internal fun revivePageStart(scroll: Int, count: Int): Int =
            scroll.coerceIn(0, reviveMaxScroll(count))

        /**
         * Text rows of the generic list viewer (REA FUN_0042e2c0): ATK and DEF
         * are plain digits with NO prefixes, and the level value is never
         * drawn (it only gates/decodes the two numbers; the middle symbol is a
         * fixed glyph from an undecoded font script). The port puts the card
         * NAME on the TOP row and the two digits below it, per the user's
         * correction.
         */
        internal fun listRowText(name: String?, atk: Int?, def: Int?, fallback: String = ""): List<String> =
            // Display order per the user: name on top, ATK then DEF below it.
            // The "ATK "/"DEF " labels are a port readability decision; the
            // original's own digits carry no prefix.
            listOf(
                name ?: fallback,
                atk?.let { "ATK $it" } ?: "",
                def?.let { "DEF $it" } ?: "",
            )

        /**
         * T34 (S13.3): turn-change wordmark. The original ships no asset
         * for it (verified across every duel/ and shared chrome dir) - it
         * renders a runtime glyph run tinted per-cycle. The port draws it
         * with the measured string and per-cycle palette.
         */
        val TURN_WORDMARK: String get() = tr("TURNO DEL SIGUIENTE JUGADOR")
        const val TURN_WORDMARK_SIZE_PX = 34f

        /** T38 (S14.1): selection staple colors/geometry (measured hv201). */
        private val STAPLE_COLOR = 0xFF5CDCE8.toInt()
        private const val STAPLE_BAR_H = 3f
        private const val STAPLE_RAIL_W = 3f

        /** T37: delay before the end sequence (WIN_MS 1600 + cut-in fade). */
        private const val VICTORY_START_DELAY_MS = 1800L

        /** The counter starts to fall once the strike lands and the number has held still. */
        private const val CUTIN_REACTION_DELAY_MS =
            BattleFxPresenter.SWORD_MS + BattleFxPresenter.IMPACT_MS + LpRoll.HOLD_MS

        private const val LP_ROLL_DELAY_MS =
            BattleFxPresenter.SWORD_MS + BattleFxPresenter.IMPACT_MS + LpRoll.HOLD_MS

        /**
         * S22 replay prompt: the matte of `deck_c/replay_s/w_replay_q.bmp`,
         * sampled from its four corners (181,65,255) - not one of the two
         * canonical keys, so it is passed explicitly.
         */

        const val EXTRA_AI_LEVEL = "ai_level"
        private const val KIND_SUMMON_WINDOW = "summon"
        private const val ACTION_ACTIVATE_SET = "act_set"
        /** S23: Magic Jammer (1029) is the only counter whose cost is a chosen discard. */
        private const val MAGIC_JAMMER_ID = 1029
        const val EXTRA_FULL_DECK = "full_deck"

        /**
         * T11b/S11.6: who opens the duel - the RPS winner (0 = player,
         * 1 = AI; default 0 keeps the demo/adb path byte-identical).
         */
        const val EXTRA_STARTING_PLAYER = "starting_player"

        /**
         * S21.3: verification hook - `adb shell am start ... --ez no_shuffle true`
         * keeps the saved deck in id order, so the opening hand is the first
         * five ids and a UI path (a fusion, a specific board) can be reached
         * deterministically. Default false: real duels always shuffle.
         */
        const val EXTRA_NO_SHUFFLE = "no_shuffle"

        /** Verification hook: with no_shuffle, swaps this card id into the first slot of the player's deck (40 copies when none is saved). */
        const val EXTRA_TOP_CARD = "top_card"
        const val EXTRA_REPLAY_FILE = "replay_file"

        /** Verification hook: plays every effect overlay in turn, see [runFxDemo]. */
        const val EXTRA_FX_DEMO = "fx_demo"
        private const val FX_DEMO_FIRST_MS = 6000L
        private const val FX_DEMO_GAP_MS = 4000L

        /** Verification hook: jumps straight to the S22 victory screen. */
        const val EXTRA_VICTORY_DEMO = "victory_demo"

        /** With [EXTRA_VICTORY_DEMO]: leave the replay prompt open instead of answering NO. */
        const val EXTRA_VICTORY_HOLD = "victory_hold"

        /** S21.6: confirm/cancel the manual fusion material step. */
        const val FUSION_EXEC = "fusion_exec"
        const val FUSION_CANCEL = "fusion_cancel"

        /** Demo auto-play (T9a/S9): `adb shell am start ... --ez demo true`. */
        const val EXTRA_DEMO = "demo"

        /** S18/T55: "host" | "guest"; the deal itself travels via LanHandoff. */
        const val EXTRA_LAN_ROLE = "lan_role"

        /** Logcat tag of the LAN diagnostic lines (device verification). */
        const val LAN_TAG = "PoCLan"
        const val DEMO_OVERLAY_DONE = "DEMO COMPLETADA"
        const val DEMO_OVERLAY_FAILED = "DEMO FALLIDA"
        const val DEFAULT_AI_LEVEL = 5

        /** Audio mute persistence (S7/T7). */
        const val PREFS_AUDIO = "poc_audio"
        const val KEY_MUTED = "muted"

        private val PILL_LABELS = mapOf(
            "draw" to "DP", "standby" to "SP", "main1" to "MP1",
            "battle" to "BP", "main2" to "MP2", "end" to "EP",
        )

        fun start(
            context: android.content.Context,
            game: String,
            aiLevel: Int = DEFAULT_AI_LEVEL,
            fullDeck: Boolean = false,
            startingPlayer: Int = 0,
        ) {
            context.startActivity(
                Intent(context, DuelActivity::class.java)
                    .putExtra(EXTRA_GAME, game)
                    .putExtra(EXTRA_AI_LEVEL, aiLevel)
                    .putExtra(EXTRA_FULL_DECK, fullDeck)
                    .putExtra(EXTRA_STARTING_PLAYER, startingPlayer),
            )
        }

        /** LAN entry point (S18/T55): the lobby already parked the deal. */
        fun startLan(context: android.content.Context, game: String, role: LanRole) {
            context.startActivity(
                Intent(context, DuelActivity::class.java)
                    .putExtra(EXTRA_GAME, game)
                    .putExtra(EXTRA_LAN_ROLE, role.extra),
            )
        }
    }
}

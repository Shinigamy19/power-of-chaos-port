package com.reaprojects.poc.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.reaprojects.poc.audio.AudioDirector
import com.reaprojects.poc.audio.DuelEventListener
import com.reaprojects.poc.audio.SoundBank
import com.reaprojects.poc.data.CatalogCard
import com.reaprojects.poc.data.CollectionStore
import com.reaprojects.poc.data.PackMissingException
import com.reaprojects.poc.data.PackRepository
import com.reaprojects.poc.deck.DeckStore
import com.reaprojects.poc.deck.DeckValidator
import com.reaprojects.poc.duel.DemoEvent
import com.reaprojects.poc.duel.DemoLog
import com.reaprojects.poc.duel.DuelController
import com.reaprojects.poc.engine.ActionErrors
import com.reaprojects.poc.engine.DuelState
import com.reaprojects.poc.engine.NativeEngine
import java.io.File
import java.util.Random
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * The playable duel screen (S6/T6a). Layers ordinary Android Views (LPs,
 * phase, action buttons, hand strip, window prompts) on top of the GL
 * field ([DuelView]); all engine work runs on the controller's background
 * executor.
 *
 * Touch flow (documented, simple):
 * - Tap a hand card -> the action bar enables the legal actions for THAT
 *   card (Invocar / Set / Activar).
 * - Summon with tributes: "Invocar"/"Set" enters tribute-select mode; tap
 *   your own field monsters to mark (tap again to unmark); confirming
 *   automatically when the required count is marked.
 * - Battle: tap "Atacar", tap your monster, then tap an enemy target (or
 *   "Directo" when their monster zones are empty).
 * - "Cambiar" flips your selected monster's battle position - on a
 *   FACE-DOWN monster it performs a FLIP SUMMON (era-2003: illegal the
 *   turn it was set; the engine rejects, the toast explains).
 * - "Principal 2" (enabled only in the Battle phase, player's turn, no
 *   window) enters Main Phase 2 - legal even with zero attacks.
 * - Trigger window: per-candidate-zone trap buttons + "No".
 * Illegal actions arrive as toasts; they never crash.
 *
 * Demo mode (T9a/S9): the `demo` boolean intent extra (default false,
 * launchable via `adb shell am start ... --ez demo true --es game yugi`)
 * hands the duel to [com.reaprojects.poc.duel.DemoRunner] after creation:
 * both seats play themselves, every step is logged under the `PoCDemo`
 * tag (see [DemoLog]) and the run ends with a "DEMO COMPLETADA" /
 * "DEMO FALLIDA" overlay. Touch input is ignored during a demo and the
 * interactive path (demo=false) is byte-for-byte the previous flow.
 */
class DuelActivity : Activity(), DuelController.Listener, DuelView.SlotTapListener {

    private lateinit var repo: PackRepository
    private lateinit var pack: PackRepository.Pack
    private lateinit var collection: CollectionStore
    private lateinit var controller: DuelController
    private lateinit var duelView: DuelView
    private lateinit var catalogById: Map<Int, CatalogCard>

    // Audio (S7/T7): event-derived playback, never engine-driven.
    private lateinit var audioDirector: AudioDirector
    private lateinit var audioEvents: DuelEventListener
    private var duelBegun = false

    private val mainHandler = Handler(Looper.getMainLooper())
    private val executor: ExecutorService = Executors.newSingleThreadExecutor()
    private var poolsHandle = 0L

    private val miniCache = HashMap<Int, Bitmap?>()
    private val fullCache = HashMap<Int, Bitmap?>()

    private var state: DuelState? = null
    private var selectedHandIndex = -1
    private val tributeMarks = LinkedHashSet<Int>()
    private var tributeNeeded = -1       // >= 0 while choosing tributes
    private var tributeAction = ""       // KIND_SUMMON or KIND_SET_MONSTER
    private var attackMode = false
    // One-tap battle entry: ATACAR pressed in Main1 enters the Battle phase
    // first, then this flag drops straight into attack mode when the
    // refreshed battle-phase state arrives (bug fixed on device: nothing
    // called enter_battle, so interactive battles were unreachable).
    private var pendingAttackAfterBattle = false
    private var attackFromZone = -1
    private var changeMode = false
    private var dialogShown = false
    private var pendingReward: IntArray? = null

    /** Demo auto-play (T9a/S9); true only when launched with `demo=true`. */
    private var demoMode = false
    private lateinit var demoOverlay: TextView

    private lateinit var lpMe: TextView
    private lateinit var lpOpp: TextView
    private lateinit var infoMe: TextView
    private lateinit var infoOpp: TextView
    private lateinit var phaseText: TextView
    private lateinit var opponentOverlay: TextView
    private lateinit var banner: TextView
    private lateinit var handStrip: LinearLayout
    private lateinit var windowBar: LinearLayout
    private lateinit var btnSummon: Button
    private lateinit var btnSet: Button
    private lateinit var btnActivate: Button
    private lateinit var btnAttack: Button
    private lateinit var btnChange: Button
    private lateinit var btnDirect: Button
    private lateinit var btnEndTurn: Button
    private lateinit var btnMain2: Button
    private lateinit var muteButton: ImageButton

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        NativeEngine.ensureLoaded()
        val game = intent.getStringExtra(EXTRA_GAME) ?: "yugi"
        val aiLevel = intent.getIntExtra(EXTRA_AI_LEVEL, DEFAULT_AI_LEVEL)
        val fullDeck = intent.getBooleanExtra(EXTRA_FULL_DECK, false)
        // T11b/S11.6: who the RPS said starts (0 = player, 1 = AI). The
        // demo adb path never passes it and keeps the previous behavior.
        val startingPlayer = intent.getIntExtra(EXTRA_STARTING_PLAYER, 0)
        demoMode = intent.getBooleanExtra(EXTRA_DEMO, false)

        collection = CollectionStore(NativeEngine, File(filesDir, "collection.bin")).also { it.load() }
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
        catalogById = pack.catalog.associateBy { it.id }
        val (ids, props) = PackRepository.catalogArrays(pack.catalog)
        NativeEngine.setCatalog(ids, props)
        poolsHandle = NativeEngine.poolsFromBytes(pack.poolsBin)

        // Audio (S7/T7): event-derived playback from the bundle's Voice.dat files.
        audioDirector = AudioDirector(
            SoundBank(File(repo.packDir(pack.game), "audio/${pack.game}"), pack.game),
        )
        audioDirector.setMuted(getSharedPreferences(PREFS_AUDIO, MODE_PRIVATE).getBoolean(KEY_MUTED, false))
        audioEvents = DuelEventListener { events -> onDuelEvents(events) }

        val random = Random()
        // Saved deck (S6/S10): validated against THIS game's pool; an
        // invalid/corrupt deck falls back to a random bundle deck with the
        // rejection reason surfaced as a toast (never silent).
        val deckPlan = DeckValidator.plan(
            DeckStore.forApp(filesDir).load(game),
            game,
            PackRepository.poolsMasks(pack.poolsBin),
            Games.bit(game),
        )
        deckPlan.notice?.let {
            Toast.makeText(this, it, Toast.LENGTH_LONG).show()
        }
        val playerDeck = repo.opponentDeck(pack, random)  // random fallback
        val aiDeck = repo.opponentDeck(pack, random)

        buildUi()
        duelView.slotTapListener = this

        controller = DuelController(
            engine = NativeEngine,
            playerDeckYdc = playerDeck,
            playerDeckIds = deckPlan.ids,
            aiDeckYdc = aiDeck,
            aiLevel = aiLevel,
            seed = System.nanoTime(),
            poolsHandle = poolsHandle,
            gameOrdinal = Games.ordinal(game),
            fullDeck = fullDeck,
            startingPlayer = startingPlayer,
            collectionHandle = collection.handle,
            onPersistCollection = { collection.persist() },
            executor = executor,
            deliver = { runnable -> mainHandler.post(runnable) },
            listener = this,
            demo = demoMode,
            demoGame = game,
        )
        controller.start()
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::controller.isInitialized) controller.shutdown()
        if (::audioDirector.isInitialized) audioDirector.release()
        if (poolsHandle != 0L) NativeEngine.destroyPools(poolsHandle)
        if (::collection.isInitialized) collection.close()
    }

    // ----------------------------------------------------------- layout

    private fun buildUi() {
        val root = FrameLayout(this)

        duelView = DuelView(this) { id -> miniArt(id) }
        root.addView(
            duelView,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT),
        )

        lpMe = TextView(this).apply { setTextColor(android.graphics.Color.WHITE); textSize = 20f }
        lpOpp = TextView(this).apply { setTextColor(android.graphics.Color.WHITE); textSize = 20f }
        infoMe = TextView(this).apply { setTextColor(android.graphics.Color.LTGRAY); textSize = 13f }
        infoOpp = TextView(this).apply { setTextColor(android.graphics.Color.LTGRAY); textSize = 13f }
        phaseText = TextView(this).apply { setTextColor(android.graphics.Color.YELLOW); textSize = 16f; gravity = Gravity.CENTER }

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(lpMe, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(phaseText, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.4f))
            addView(lpOpp, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
        val topCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(top)
            addView(LinearLayout(this@DuelActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                addView(infoMe, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(infoOpp, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            })
        }
        root.addView(topCol, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP))

        opponentOverlay = TextView(this).apply {
            setTextColor(android.graphics.Color.WHITE)
            setBackgroundColor(0x99000000.toInt())
            textSize = 24f
            gravity = Gravity.CENTER
            text = "Turno del oponente..."
            visibility = View.GONE
        }
        root.addView(
            opponentOverlay,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER),
        )

        // Master mute (S7/T7): persists across sessions via SharedPreferences.
        muteButton = ImageButton(this).apply {
            setImageResource(
                if (audioDirector.muted) {
                    android.R.drawable.ic_lock_silent_mode
                } else {
                    android.R.drawable.ic_lock_silent_mode_off
                },
            )
            contentDescription = "Silenciar sonido"
            setBackgroundColor(0x66000000.toInt())
            setPadding(dp(6), dp(6), dp(6), dp(6))
            setOnClickListener { toggleMute() }
        }
        root.addView(
            muteButton,
            FrameLayout.LayoutParams(dp(44), dp(44), Gravity.TOP or Gravity.END),
        )

        banner = TextView(this).apply {
            setTextColor(android.graphics.Color.WHITE)
            setBackgroundColor(0xAA333333.toInt())
            textSize = 15f
            gravity = Gravity.CENTER
            visibility = View.GONE
        }
        root.addView(
            banner,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL or Gravity.BOTTOM),
        )

        // Demo end overlay (T9a/S9): "DEMO COMPLETADA" / "DEMO FALLIDA",
        // shown over the field when the auto-play run reaches its end.
        demoOverlay = TextView(this).apply {
            setTextColor(android.graphics.Color.WHITE)
            setBackgroundColor(0xCC226622.toInt())
            textSize = 28f
            gravity = Gravity.CENTER
            visibility = View.GONE
        }
        root.addView(
            demoOverlay,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER),
        )

        windowBar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        root.addView(
            windowBar,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = 96 },
        )

        btnSummon = actionButton("Invocar") { onSummonClicked() }
        btnSet = actionButton("Set") { onSetClicked() }
        btnActivate = actionButton("Activar") {
            val index = selectedHandIndex
            if (index >= 0) controller.activateSpell(index)
        }
        btnAttack = actionButton("Atacar") {
            val current = state
            if (current != null && current.phase == "main1" && current.canAct.enterBattle) {
                // Enter the Battle phase first; attack mode arms on the next
                // battle-phase publish (see updateButtons).
                pendingAttackAfterBattle = true
                controller.enterBattle()
            } else {
                attackMode = true
                changeMode = false
                attackFromZone = -1
                refreshBanner()
                refreshField()
            }
        }
        btnChange = actionButton("Cambiar") {
            changeMode = true
            attackMode = false
            refreshBanner()
        }
        btnDirect = actionButton("Directo") {
            if (attackFromZone >= 0) controller.attack(attackFromZone, -1)
            exitModes()
        }
        btnEndTurn = actionButton("Fin de turno") {
            controller.endTurn()
            clearSelection()
        }
        // Main Phase 2 (T4b-3): sits next to "Fin de turno"; enabled only
        // in the Battle phase of the PLAYER's turn with no window open
        // (era rule: legal even with zero attacks).
        btnMain2 = actionButton("Principal 2") {
            controller.enterMain2()
            exitModes()
        }
        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(btnSummon)
            addView(btnSet)
            addView(btnActivate)
            addView(btnAttack)
            addView(btnChange)
            addView(btnDirect)
            addView(btnMain2)
            addView(btnEndTurn)
        }
        root.addView(
            actions,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.END or Gravity.CENTER_VERTICAL),
        )

        handStrip = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        root.addView(
            HorizontalScrollView(this).apply { addView(handStrip) },
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM),
        )

        setContentView(root)
    }

    private fun actionButton(label: String, onClick: () -> Unit): Button = Button(this).apply {
        text = label
        setOnClickListener { onClick() }
    }

    // ------------------------------------------------------ interaction

    private fun onSummonClicked() {
        val card = selectedCard() ?: return
        if (tributeNeeded >= 0) return  // already choosing
        val needed = tributesFor(card.level)
        if (needed == 0) {
            controller.summonHand(selectedHandIndex, intArrayOf())
        } else {
            tributeNeeded = needed
            tributeAction = DuelController.KIND_SUMMON
            tributeMarks.clear()
            attackMode = false
            changeMode = false
            refreshBanner()
            refreshField()
        }
    }

    private fun onSetClicked() {
        val card = selectedCard() ?: return
        if (tributeNeeded >= 0) return
        if (isMonster(card)) {
            val needed = tributesFor(card.level)
            if (needed == 0) {
                controller.setMonster(selectedHandIndex, intArrayOf())
            } else {
                tributeNeeded = needed
                tributeAction = DuelController.KIND_SET_MONSTER
                tributeMarks.clear()
                attackMode = false
                changeMode = false
                refreshBanner()
                refreshField()
            }
        } else {
            controller.setSpellTrap(selectedHandIndex)
        }
    }

    override fun onSlotTap(player: Int, zone: Int, monsterRow: Boolean) {
        if (demoMode) return  // the demo harness owns both seats; taps do nothing
        val state = state ?: return
        when {
            tributeNeeded >= 0 && player == 0 && monsterRow -> {
                if (!tributeMarks.remove(zone)) tributeMarks.add(zone)
                if (tributeMarks.size == tributeNeeded) {
                    val zones = tributeMarks.toIntArray()
                    if (tributeAction == DuelController.KIND_SUMMON) {
                        controller.summonHand(selectedHandIndex, zones)
                    } else {
                        controller.setMonster(selectedHandIndex, zones)
                    }
                    clearSelection()
                } else {
                    refreshBanner()
                    refreshField()
                }
            }
            attackMode && player == 0 && monsterRow -> {
                attackFromZone = zone
                refreshBanner()
                refreshField()
                // btnDirect visibility is computed in updateButtons (it now
                // depends on attackFromZone); without this the "Directo"
                // button stayed GONE until the next state publish.
                updateButtons(state)
            }
            attackMode && player == 1 && monsterRow && attackFromZone >= 0 -> {
                controller.attack(attackFromZone, zone)
                exitModes()
            }
            changeMode && player == 0 && monsterRow -> {
                controller.changePos(zone)
                exitModes()
            }
            else -> clearSelection()
        }
        // Keep overlay tap state in sync even when the tap changed nothing.
        if (state.over) refreshField()
    }

    private fun selectHand(index: Int) {
        if (demoMode) return  // no human input during auto-play
        selectedHandIndex = index
        clearModes()
        state?.let {
            renderHandStrip(it)
            updateButtons(it)
        }
    }

    private fun clearSelection() {
        selectedHandIndex = -1
        clearModes()
        state?.let {
            renderHandStrip(it)
            updateButtons(it)
        }
        refreshField()
    }

    private fun clearModes() {
        tributeNeeded = -1
        tributeMarks.clear()
        attackMode = false
        pendingAttackAfterBattle = false
        attackFromZone = -1
        changeMode = false
        refreshBanner()
    }

    private fun exitModes() {
        clearModes()
        refreshField()
    }

    private fun selectedCard(): CatalogCard? {
        val state = state ?: return null
        if (selectedHandIndex < 0 || selectedHandIndex >= state.hand[0].size) return null
        return catalogById[state.hand[0][selectedHandIndex]]
    }

    private fun isMonster(card: CatalogCard) = card.typeCode != "Spell" && card.typeCode != "Trap"
    private fun isSpell(card: CatalogCard) = card.typeCode == "Spell"

    private fun tributesFor(level: Int) = when {
        level <= 4 -> 0
        level <= 6 -> 1
        else -> 2
    }

    // ------------------------------------------------------- rendering

    override fun onState(state: DuelState) {
        this.state = state
        if (!duelBegun) {
            // The first published state means the duel exists: start the music.
            duelBegun = true
            audioDirector.onDuelBegin()
        }
        audioEvents.onState(state)
        if (state.over) audioDirector.onDuelEnd()
        lpMe.text = "LP ${state.lp[0]}"
        lpOpp.text = "Rival ${state.lp[1]}"
        infoMe.text = "Mazo ${state.deck[0]} · Cem. ${state.gy[0].size} · Mano ${state.hand[0].size}"
        infoOpp.text = "Mazo ${state.deck[1]} · Cem. ${state.gy[1].size} · Mano ${state.hand[1].size}"
        phaseText.text = PHASE_NAMES[state.phase] ?: state.phase
        opponentOverlay.visibility = if (state.current == 1 && !state.over) View.VISIBLE else View.GONE
        renderHandStrip(state)
        updateButtons(state)
        renderWindowBar(state)
        refreshField()
        if (state.over && !dialogShown) {
            dialogShown = true
            if (state.winner == 0) {
                // The controller delivers onReward right after this state.
                mainHandler.post { showRewardDialog() }
            } else {
                showEndDialog(
                    "Derrota",
                    if (state.winner == 1) "El oponente ganó el duelo." else "Sin mazo: perdiste por robo.",
                )
            }
        }
    }

    override fun onReward(cards: IntArray) {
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
        Toast.makeText(this, "Acción no válida: $kind (${ActionErrors.name(error)})", Toast.LENGTH_SHORT).show()
    }

    override fun onFatal(message: String) {
        if (dialogShown) return
        dialogShown = true
        AlertDialog.Builder(this)
            .setTitle("Error")
            .setMessage(message)
            .setPositiveButton("Salir") { _, _ -> finish() }
            .setCancelable(false)
            .show()
    }

    private fun refreshField() {
        val state = state ?: return
        val highlights = LinkedHashSet(tributeMarks)
        if (attackFromZone >= 0) highlights.add(attackFromZone)
        duelView.update(state, highlights)
    }

    // ------------------------------------------------------------ audio

    /** Diff-event sink (main thread): playback + trap-prompt flash. */
    private fun onDuelEvents(events: List<com.reaprojects.poc.audio.PocEvent>) {
        audioDirector.onEvents(events)
        if (events.any { it is com.reaprojects.poc.audio.PocEvent.WindowOpen }) flashTrapPrompt()
    }

    /** Briefly pulses the window bar so an opened trap prompt cannot be missed. */
    private fun flashTrapPrompt() {
        windowBar.animate().cancel()
        windowBar.alpha = 1f
        windowBar.animate().alpha(0.2f).setDuration(150).withEndAction {
            windowBar.animate().alpha(1f).setDuration(150).start()
        }.start()
    }

    private fun toggleMute() {
        val muted = !audioDirector.muted
        audioDirector.setMuted(muted)
        getSharedPreferences(PREFS_AUDIO, MODE_PRIVATE).edit().putBoolean(KEY_MUTED, muted).apply()
        muteButton.setImageResource(if (muted) android.R.drawable.ic_lock_silent_mode else android.R.drawable.ic_lock_silent_mode_off)
    }

    private fun renderHandStrip(state: DuelState) {
        handStrip.removeAllViews()
        val cards = state.hand[0]
        for (index in cards.indices) {
            val id = cards[index]
            val image = ImageView(this).apply {
                layoutParams = LinearLayout.LayoutParams(dp(56), dp(84)).apply { setMargins(dp(2), 0, dp(2), 0) }
                scaleType = ImageView.ScaleType.FIT_CENTER
                setBackgroundColor(if (index == selectedHandIndex) 0xFF4488CC.toInt() else 0xFF222222.toInt())
                setImageBitmap(miniArt(id))
                setOnClickListener { selectHand(index) }
            }
            handStrip.addView(image)
        }
    }

    private fun updateButtons(state: DuelState) {
        if (demoMode) {
            // Auto-play (T9a/S9): both seats are AI-driven; no action bar.
            btnSummon.isEnabled = false
            btnSet.isEnabled = false
            btnActivate.isEnabled = false
            btnAttack.isEnabled = false
            btnChange.isEnabled = false
            btnDirect.visibility = View.GONE
            btnMain2.isEnabled = false
            btnEndTurn.isEnabled = false
            return
        }
        val card = selectedCard()
        val choosingTributes = tributeNeeded >= 0
        // Arm attack mode after the ATACAR-initiated battle entry lands.
        if (pendingAttackAfterBattle && state.current == 0) {
            if (state.phase == "battle") {
                pendingAttackAfterBattle = false
                attackMode = true
                attackFromZone = -1
                refreshBanner()
            } else if (state.phase != "main1") {
                pendingAttackAfterBattle = false
            }
        }
        btnSummon.isEnabled = choosingTributes ||
            (card != null && isMonster(card) && state.canAct.summon)
        btnSet.isEnabled = choosingTributes ||
            (card != null && (if (isMonster(card)) state.canAct.setMonster else state.canAct.setSt))
        btnActivate.isEnabled = card != null && isSpell(card) && state.canAct.activateSpell
        // ATACAR: attackable in Battle, or the battle entry in Main1 (engine
        // allows entering Battle even with an empty field; the mode's banner
        // then explains what to tap).
        btnAttack.isEnabled = !attackMode &&
            (state.canAct.attack || state.canAct.enterBattle)
        btnChange.isEnabled = state.canAct.changePos && !changeMode
        val enemyFieldEmpty = state.mon[1].all { it == null }
        btnDirect.visibility = if (attackMode && attackFromZone >= 0 && enemyFieldEmpty) View.VISIBLE else View.GONE
        // Main Phase 2 (T4b-3): Battle phase + player's turn + no open
        // window (can_act carries no enter_main2 key, so the phase/current
        // fields of DuelState drive this - the engine still validates).
        btnMain2.isEnabled = state.phase == "battle" && state.current == 0 &&
            !state.window.open && !state.over
        btnEndTurn.isEnabled = state.canAct.endTurn
    }

    private fun refreshBanner() {
        val text = when {
            tributeNeeded >= 0 ->
                "Sacrifica $tributeNeeded monstruo(s): toca los tuyos para marcar (toca de nuevo para quitar). Quedan ${tributeNeeded - tributeMarks.size}."
            attackMode && attackFromZone < 0 -> "Toca tu monstruo para atacar."
            attackMode -> "Toca el monstruo enemigo objetivo (o «Directo»)."
            changeMode -> "Toca tu monstruo para cambiar su posición."
            else -> null
        }
        if (text == null) {
            banner.visibility = View.GONE
        } else {
            banner.text = text
            banner.visibility = View.VISIBLE
        }
    }

    private fun renderWindowBar(state: DuelState) {
        windowBar.removeAllViews()
        if (demoMode) return  // the harness answers every window via aiStep
        if (!state.window.open || state.window.owner != 0 || state.window.zones.isEmpty()) return
        windowBar.addView(TextView(this).apply {
            setTextColor(android.graphics.Color.WHITE)
            setBackgroundColor(0xAA660000.toInt())
            textSize = 16f
            text = "¿Activar trampa?"
        })
        for (zone in state.window.zones) {
            val name = state.st[0].getOrNull(zone)?.let { catalogById[it.id]?.name } ?: "Trampa"
            windowBar.addView(Button(this).apply {
                text = "Sí: $name"
                setOnClickListener { controller.activateTrap(zone) }
            })
        }
        windowBar.addView(Button(this).apply {
            text = "No"
            setOnClickListener { controller.resolveWindow() }
        })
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
                text = catalogById[id]?.name ?: "Carta #$id"
                textSize = 18f
                gravity = Gravity.CENTER
            })
        }
        content.addView(TextView(this@DuelActivity).apply {
            text = "¡Victoria! Ganaste ${cards.size} carta(s).\nColección: $total cartas"
            textSize = 15f
            gravity = Gravity.CENTER
        })
        AlertDialog.Builder(this)
            .setTitle("Recompensa")
            .setView(content)
            .setPositiveButton("Continuar") { _, _ -> finish() }
            .setCancelable(false)
            .show()
    }

    private fun showEndDialog(title: String, message: String) {
        AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton("Continuar") { _, _ -> finish() }
            .setCancelable(false)
            .show()
    }

    // ------------------------------------------------------------- art

    // Synchronized: miniArt is called from the GL thread (DuelView texture
    // cache) and from the main thread (hand strip rendering).
    @Synchronized
    private fun miniArt(id: Int): Bitmap? = miniCache.getOrPut(id) { decodeCard(id, mini = true) }

    @Synchronized
    private fun fullArt(id: Int): Bitmap? = fullCache.getOrPut(id) { decodeCard(id, mini = false) }

    private fun decodeCard(id: Int, mini: Boolean): Bitmap? {
        val dir = File(repo.packDir(pack.game), "cards")
        val base = if (mini) "${id}_mini" else id.toString()
        for (ext in arrayOf("bmp", "png")) {
            val file = File(dir, "$base.$ext")
            if (file.isFile) return BitmapFactory.decodeFile(file.absolutePath)
        }
        return if (mini) null else decodeCard(id, mini = true)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        const val EXTRA_GAME = "game"
        const val EXTRA_AI_LEVEL = "ai_level"
        const val EXTRA_FULL_DECK = "full_deck"

        /**
         * T11b/S11.6: who opens the duel - the RPS winner (0 = player,
         * 1 = AI; default 0 keeps the demo/adb path byte-identical).
         */
        const val EXTRA_STARTING_PLAYER = "starting_player"

        /** Demo auto-play (T9a/S9): `adb shell am start ... --ez demo true`. */
        const val EXTRA_DEMO = "demo"
        const val DEMO_OVERLAY_DONE = "DEMO COMPLETADA"
        const val DEMO_OVERLAY_FAILED = "DEMO FALLIDA"
        const val DEFAULT_AI_LEVEL = 5

        /** Audio mute persistence (S7/T7). */
        const val PREFS_AUDIO = "poc_audio"
        const val KEY_MUTED = "muted"

        private val PHASE_NAMES = mapOf(
            "draw" to "Fase de Robo",
            "standby" to "Fase de Espera",
            "main1" to "Fase Principal 1",
            "battle" to "Fase de Batalla",
            "main2" to "Fase Principal 2",
            "end" to "Fase Final",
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
    }
}

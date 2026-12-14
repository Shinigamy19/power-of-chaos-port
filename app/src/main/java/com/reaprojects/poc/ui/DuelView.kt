package com.reaprojects.poc.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import com.reaprojects.poc.data.PackRepository
import com.reaprojects.poc.engine.DuelState
import java.io.File

/**
 * T11c/S11.2 (L31 exact parity, L38 full-bleed): the duel field layer of
 * the virtual 800x600 frame. This REPLACES the old GLSurfaceView batcher:
 * a plain Canvas view living INSIDE the frame-transformed container, so it
 * draws at the original coordinates ([DuelFrame]) and its taps resolve
 * through the very same geometry - no separate hit math to drift out of
 * sync.
 *
 * L38: the container scales this layer PER-AXIS (sx, sy), so sprites and
 * text drawn here counter-scale their width by [aspectCounter] around
 * their slot center ([withAspect]) - net aspect stays uniform at sy.
 * Zone hitboxes and their grid frames stay UNCOMPENSATED: they stretch
 * together with the painted field art underneath, which is intended.
 *
 * Draws only cards/piles/counters; the marble background, panel and all
 * chrome come from the original bitmaps layered underneath by
 * [DuelActivity]. Card art comes from the bundle via the `art` lambda
 * (mini art, the 50x72 thumbnails); backs use the pack's REAL official
 * back (T11e — `cards/back.bmp` 200x290 / `cards/back_mini.bmp` 50x72,
 * emitted by packbuild from the game's own `card_ura.bmp`; the older
 * "no card-back bitmap exists" note was wrong — `list/back_*` are
 * navigation buttons, but `card_ura.bmp` IS the back). Size per target
 * slot via [PackRepository.preferMiniBack], aspect-fit centered through
 * the same [withAspect] path as [drawCard]. The procedural vortex
 * remains ONLY as fallback when no installed bundle ships the back
 * (pre-T11e bundle — documented).
 */
class DuelView(
    context: Context,
    private val art: (Int) -> Bitmap?,
    /** Real ATK/DEF for a card id (catalog lookup); only consulted for FACE-UP monsters so face-down info never leaks. */
    private val statsOf: (Int) -> Pair<Int, Int>? = { null },
) : View(context) {

    interface SlotTapListener {
        /** player 1 = opponent, 0 = human; monsterRow false = spell/trap row. */
        fun onSlotTap(player: Int, zone: Int, monsterRow: Boolean)
    }

    var slotTapListener: SlotTapListener? = null

    /** A tap on a graveyard or on a Fusion Deck opens its contents. */
    interface PileTapListener {
        /** player 1 = opponent, 0 = human. */
        fun onPileTap(player: Int, fusion: Boolean)
    }

    var pileTapListener: PileTapListener? = null

    /** A second tap on the own deck within [DECK_DOUBLE_TAP_MS] asks to give the duel up. */
    var deckDoubleTapListener: (() -> Unit)? = null
    private var lastDeckTapAt = 0L

    /**
     * L38 counter-scale (= sy/sx of the container transform), published
     * by [DuelActivity.applyFrameTransform]. Sprite/text draws wrap in
     * [withAspect] so their width is drawn at `width * aspectCounter`
     * around the slot center: the container's sx then yields a net
     * uniform scale `aspectCounter * sx = sy`. 1 before the first
     * transform (nothing is scaled yet either), so draws stay consistent.
     */
    var aspectCounter: Float = 1f

    @Volatile
    private var state: DuelState? = null
    @Volatile
    private var highlights: Set<Int> = emptySet()

    /** Zones a field pick may answer (outlined while the pick is open). */
    private var pickTargets: List<DuelFrame.ZoneRef> = emptyList()

    fun setPickTargets(targets: List<DuelFrame.ZoneRef>) {
        pickTargets = targets
        invalidate()
    }

    /** T32 (S13.1): live battle motion frame (null = idle). */
    @Volatile
    private var fx: BattleFxPresenter.Fx? = null
    private var summonFx: SummonFxPresenter.Fx? = null

    /** T53 (S16): zones mid-flip, keyed by player and zone. */
    private var cardFlips: List<CardFlipPresenter.Flip> = emptyList()

    /** S21.7: fusion animation frame + its art. */
    private var fusionFx: FusionFxPresenter.Fx? = null

    /** S15.4/T48: non-battle destruction explosions, drawn over their zones. */
    private var destroyFx: List<DestroyFxPresenter.Fx> = emptyList()

    /** S15.3/T47: activation rays frame + the four kouka layers. */
    private var activateFx: ActivateFxPresenter.Fx? = null

    /** The coin toss: this tick's blits and the six art pieces (see [CoinFxModel]). */
    private var coinFx: List<CoinFxModel.Op> = emptyList()
    private var coinRot: Bitmap? = null
    private var coinSha: Bitmap? = null
    private var coinRip: Bitmap? = null
    private var coinKir: Bitmap? = null
    private var coinRef: Bitmap? = null
    private var coinMask: Bitmap? = null
    private val coinMaskPaint = Paint().apply {
        xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_IN)
    }
    private val coinGlintPaint = Paint().apply {
        xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.ADD)
    }

    /** Approximate dice / vija FX: real dice.txt and vija.txt art, inferred timing. */
    private var diceFx: List<DiceFx.Op> = emptyList()
    private val diceArt = HashMap<String, Bitmap?>()
    private var vijaFx: List<VijaFx.Op> = emptyList()
    private val vijaArt = HashMap<String, Bitmap?>()

    /** S15.2/T75: set flash frame + art. */
    private var setFx: SetFxPresenter.Fx? = null
    /** S24: tribute sacrifice flash (sacrifice.txt), one Set frame per zone. */
    private var tributeFx: List<TributeFxPresenter.Mark>? = null
    private var tributeHighlight: Bitmap? = null

    /** S15.6/T77: affect icons over face-up S/T cards. */
    private var affectIcons: List<AffectIconPresenter.Mark> = emptyList()

    /** S15.5/T78: special summon swirl frame + its two four-frame sets. */
    private var specialSummonFx: SpecialSummonFxPresenter.Fx? = null
    private var spSumAttack: List<Bitmap> = emptyList()
    private var spSumDefense: List<Bitmap> = emptyList()
    private var affectAlpha = 0f
    private var icoEquip: Bitmap? = null
    private var icoConti: Bitmap? = null
    private var icoField: Bitmap? = null
    private var shuffleFx: ShuffleFxPresenter.Fx? = null
    private var shufflePanel: Bitmap? = null
    private var shuffleFrames: List<Bitmap> = emptyList()
    private var setFlashYellow: Bitmap? = null
    private var setFlashBlue: Bitmap? = null
    private var setStarsYellow: List<Bitmap> = emptyList()
    private var setStarsBlue: List<Bitmap> = emptyList()
    private var koukaBlue: List<Bitmap> = emptyList()
    private var koukaYellow: List<Bitmap> = emptyList()
    private var fusionUzu: Bitmap? = null
    private var fusionCir: Bitmap? = null
    private var fusionSparkles: List<Bitmap> = emptyList()
    private val spritePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    private fun flipOf(player: Int, zone: Int): CardFlipPresenter.Flip? =
        cardFlips.firstOrNull { it.player == player && it.zone == zone }

    fun setFx(frame: BattleFxPresenter.Fx?) {
        fx = frame
        invalidate()
    }

    /** The normal summon effect, null when not drawing. */
    fun setSummonFx(frame: SummonFxPresenter.Fx?) {
        summonFx = frame
        invalidate()
    }

    /** T53 (S16): cards currently flipping, empty when the board is at rest. */
    fun setCardFlips(flips: List<CardFlipPresenter.Flip>) {
        cardFlips = flips
        invalidate()
    }

    /** S15.4/T48: effect-driven destruction explosions (one per zone). */
    fun setDestroyFx(frames: List<DestroyFxPresenter.Fx>) {
        destroyFx = frames
        invalidate()
    }

    /** S21.7: the fusion animation frame, null when it is not running. */
    fun setFusionFx(frame: FusionFxPresenter.Fx?) {
        fusionFx = frame
        invalidate()
    }

    /** S15.3/T47: the magic/trap activation rays frame. */
    fun setActivateFx(frame: ActivateFxPresenter.Fx?) {
        activateFx = frame
        invalidate()
    }

    /** The deck shuffle animation: panel (`deck_shuf_waku_?`) and the five deck frames. */
    fun setShuffleArt(panel: Bitmap?, frames: List<Bitmap>) {
        shufflePanel = panel
        shuffleFrames = frames
        invalidate()
    }

    fun setShuffleFx(frame: ShuffleFxPresenter.Fx?) {
        shuffleFx = frame
        invalidate()
    }

    /** S15.2/T75: the set flash frame. */
    /** S24: `card_pika_h` highlight over each offered tribute zone. */
    fun setTributeArt(highlight: Bitmap?) {
        tributeHighlight = highlight
        invalidate()
    }

    fun setTributeFx(frame: List<TributeFxPresenter.Mark>?) {
        tributeFx = frame
        invalidate()
    }

    /** Dice roll overlay (approximation, see DiceFx). */
    fun setDiceFx(ops: List<DiceFx.Op>) {
        diceFx = ops
        invalidate()
    }

    fun setDiceArt(art: Map<String, Bitmap?>) {
        diceArt.clear()
        diceArt.putAll(art)
        invalidate()
    }

    /** Destiny Board overlay (approximation, see VijaFx). */
    fun setVijaFx(ops: List<VijaFx.Op>) {
        vijaFx = ops
        invalidate()
    }

    fun setVijaArt(art: Map<String, Bitmap?>) {
        vijaArt.clear()
        vijaArt.putAll(art)
        invalidate()
    }

    fun setSetFx(frame: SetFxPresenter.Fx?) {
        setFx = frame
        invalidate()
    }

    /** S15.5/T78: the special summon swirl frame. */
    fun setSpecialSummonFx(frame: SpecialSummonFxPresenter.Fx?) {
        specialSummonFx = frame
        invalidate()
    }

    /** S15.5/T78: `sp_sum_a1..4` and `sp_sum_d1..4`. */
    fun setSpecialSummonArt(attack: List<Bitmap>, defense: List<Bitmap>) {
        spSumAttack = attack
        spSumDefense = defense
        invalidate()
    }

    /** S15.6/T77: the affect icons and their animated alpha. */
    fun setAffectIcons(marks: List<AffectIconPresenter.Mark>, alpha: Float) {
        affectIcons = marks
        affectAlpha = alpha
        invalidate()
    }

    /** S15.6/T77: `ico_equip`/`ico_conti`/`ico_field` (50x50). */
    fun setAffectArt(equip: Bitmap?, conti: Bitmap?, field: Bitmap?) {
        icoEquip = equip
        icoConti = conti
        icoField = field
        invalidate()
    }

    /** S15.2/T75: `eff_set_y/b` plus the `eff_star0/1` specks. */
    fun setSetArt(yellow: Bitmap?, blue: Bitmap?, starsYellow: List<Bitmap>, starsBlue: List<Bitmap>) {
        setFlashYellow = yellow
        setFlashBlue = blue
        setStarsYellow = starsYellow
        setStarsBlue = starsBlue
        invalidate()
    }

    /**
     * S15.3/T47: `duel/effect/activate.txt` - `kouka_ue_*`/`kouka_sita_*`,
     * blue for magic/traps and yellow for monster effects (164x164 each).
     */
    fun setActivateArt(
        blueUpper: Bitmap?,
        blueLower: Bitmap?,
        yellowUpper: Bitmap?,
        yellowLower: Bitmap?,
    ) {
        koukaBlue = listOfNotNull(blueUpper, blueLower)
        koukaYellow = listOfNotNull(yellowUpper, yellowLower)
        invalidate()
    }

    /** The coin toss: this tick's blits, empty when the effect is not running. */
    fun setCoinFx(ops: List<CoinFxModel.Op>?) {
        coinFx = ops ?: emptyList()
        invalidate()
    }

    /**
     * `duel/effect/coin.txt`: the 14-frame spin strip (green-keyed), the shadow, ripple and sparkle sheets,
     * the glint band (`coin_ref`) and its clip (`coin_mask`, a blue disc on black: its blue channel is the alpha).
     */
    fun setCoinArt(rot: Bitmap?, sha: Bitmap?, rip: Bitmap?, kir: Bitmap?, ref: Bitmap?, mask: Bitmap?) {
        coinRot = rot
        coinSha = sha
        coinRip = rip
        coinKir = kir
        coinRef = ref
        coinMask = mask?.let {
            val px = IntArray(it.width * it.height)
            it.getPixels(px, 0, it.width, 0, 0, it.width, it.height)
            for (i in px.indices) px[i] = if (Color.blue(px[i]) > 128) Color.WHITE else Color.TRANSPARENT
            Bitmap.createBitmap(px, it.width, it.height, Bitmap.Config.ARGB_8888)
        }
        invalidate()
    }

    /**
     * S21.7: the original's fusion art - `duel/effect/fusion_uzu` (spiral),
     * `duel/effect/fusion_cir` (white ring) and the six `fu_kira_*` sparkles.
     * Loaded by the activity off the UI thread and handed over here.
     */
    fun setFusionArt(uzu: Bitmap?, cir: Bitmap?, sparkles: List<Bitmap>) {
        fusionUzu = uzu
        fusionCir = cir
        fusionSparkles = sparkles
        invalidate()
    }

    private val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val backPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glyphPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val pilePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f
        color = Color.rgb(255, 224, 80)
    }

    /**
     * T31: composed pile art + T30 glyph sheets, all loaded by the
     * activity's chrome loader (same pack resolution as every other
     * chrome bitmap) and handed over through [setSheetArt]. Null = the
     * pack does not ship the sheet -> the view falls back to the
     * pre-T30/T31 procedural drawing.
     */
    data class SheetArt(
        val deck: Bitmap?,
        val grave: Bitmap?,
        val shadow: Bitmap?,
        val statsAtk: Bitmap?,
        val statsDef: Bitmap?,
        val statsSlash: Bitmap?,
        val counts: Bitmap?,
        /** Removed-from-play pile art `[own, rival]` (Kaiba and Joey only; empty elsewhere). */
        val excluded: List<Bitmap?> = emptyList(),
        /** Joey seats its Fusion Deck and graveyard a few pixels off the classic spots (REA `JoeyPile`). */
        val joeyPiles: Boolean = false,
        /** Joey: the 20-cell Type strip (`card/icon_syuzoku`) drawn on a face-up DNA Surgery / Regulation of Tribe. */
        val raceIcons: Bitmap? = null,
        /** Pile centres `[own, rival]`, and the sprite's anchor inside its image (null = centred). */
        val excludedCenter: List<Pair<Int, Int>> = emptyList(),
        val excludedAnchor: List<Pair<Int, Int>?> = emptyList(),
        /** T32: red damage digits (`font/damage00`, green matte). */
        val damageDigits: Bitmap? = null,
        /** T32: impact sprite (`effect/atk_eff`, 80x80 with alpha). */
        val atkEff: Bitmap? = null,
        /** The sword that flies from the attacker (`effect/atk_icon`, 35x71, green matte). */
        val atkIcon: Bitmap? = null,
        /** The blade left on the target while the impact fades (`effect/atk_icon2`). */
        val atkIcon2: Bitmap? = null,
        /** The sweep drawn over a monster when a hit is reflected (`effect/dmg_ref`). */
        val dmgRef: Bitmap? = null,
        /** T32: the shipped 7-frame explosion (`effect/expl1..7`). */
        val expl: List<Bitmap>? = null,
        /**
         * T45: `duel/effect/summon.txt` layer stack, in manifest order -
         * `eff_rainbow` then `eff_star0_y`, `eff_star1_y`.
         */
        val summonRainbow: Bitmap? = null,
    )

    @Volatile
    private var sheetArt: SheetArt? = null

    fun setSheetArt(art: SheetArt?) {
        sheetArt = art
        invalidate()
    }

    /**
     * T31 composed pile bitmaps: 60x82 chassis per (kind, mirrored),
     * built on first use per pack set. kind "deck" uses deck.bmp, kind
     * "grave" grave.bmp; the mirrored variant (for the opponent's
     * piles) is a horizontal flip of the plain one - the original
     * mirrors the whole composition for the far pile (pages on the
     * right, measured, s10/orig_c_frame.png).
     */

    /**
     * T11e real-back loader, self-contained because this view's only
     * construction site passes no pack context: the pack roots are the
     * same two every screen uses (external files dir -> internal
     * filesDir, L19b), resolved lazily on FIRST DRAW so the L35 rule
     * (no file I/O before the window is up) still holds, then
     * [PackRepository.findCardBack] scans the packs for `cards/back[_mini].bmp`.
     * Scanning without a game key is safe: the three games ship
     * byte-identical backs (sha256-verified T11e). Decode happens once
     * per size on the main thread — the same established pattern as
     * `DuelActivity.miniArt`. Bitmaps cached per size including misses
     * (null = no pack ships the back -> procedural fallback).
     * Main-thread-only (onDraw), like every other draw path here.
     */
    private val realBacks = HashMap<Boolean, Bitmap?>()
    private val realBackLoaded = HashSet<Boolean>()
    private val packRoots: List<File> by lazy {
        listOfNotNull(context.getExternalFilesDir(null), context.filesDir)
    }

    /** Procedural vortex, built ONLY when no installed pack ships a back. */
    private val proceduralBack: Bitmap by lazy { buildBack() }
    private val rotationMatrix = Matrix()

    fun update(state: DuelState?, highlights: Set<Int>) {
        this.state = state
        this.highlights = highlights
        invalidate()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        // HIT INVERSE (L38 per axis): the events arrive in FRAME
        // coordinates already - the container's inverse matrix is applied
        // by Android's touch dispatch (ViewGroup dispatches through the
        // child's inverse transform, exactly the mechanism the letterbox
        // build relied on), so under sx/sy each coordinate is mapped as
        // x/sx, y/sy before we see it. FrameMapper.toFrameX/toFrameY pin
        // that same per-axis inverse on the JVM.
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            // S20.1: the graveyard piles are bodies OUTSIDE the 330..717 zone
            // grid, so they are hit first and never shadow a zone.
            if (DuelFrame.MY_DECK.contains(event.x, event.y)) {
                val now = event.eventTime
                val second = now - lastDeckTapAt <= DECK_DOUBLE_TAP_MS
                lastDeckTapAt = if (second) 0L else now
                if (second) {
                    deckDoubleTapListener?.invoke()
                    return true
                }
            }
            DuelFrame.hitPile(event.x, event.y, sheetArt?.joeyPiles == true)?.let { ref ->
                pileTapListener?.onPileTap(ref.player, ref.fusion)
                return true
            }
            DuelFrame.hitZone(event.x, event.y)?.let { ref ->
                slotTapListener?.onSlotTap(ref.player, ref.zone, ref.monsterRow)
                return true
            }
        }
        // No zone hit: do NOT consume, so empty-field taps fall through to
        // the frame container (contextual field popup / dismissal).
        return false
    }

    /**
     * L38 sprite compensation: run [draw] translated to (cx, cy) with
     * x scaled by [aspectCounter] - a sprite drawn CENTERED at the origin
     * comes out with net uniform aspect (`counter*sx = sy` on screen)
     * while its anchor/center keeps its proportional frame position.
     * Zone grid frames/highlights deliberately do NOT use this.
     */
    private inline fun withAspect(canvas: Canvas, cx: Float, cy: Float, draw: Canvas.() -> Unit) {
        canvas.save()
        canvas.translate(cx, cy)
        canvas.scale(aspectCounter, 1f)
        canvas.draw()
        canvas.restore()
    }

    /** Opening deal: rival cards already landed ([Int.MAX_VALUE] = all, i.e. no deal running). */
    var oppDealLanded: Int = Int.MAX_VALUE

    /** Opening deal: 0..1 progress of the rival card in the air, -1 = none. */
    var oppDealFlight: Float = -1f

    override fun onDraw(canvas: Canvas) {
        val state = state ?: return
        // Opponent hand: face-down backs in the measured top row
        // (hard-capped per the L35 no-uncapped-loop rule).
        val oppCount = minOf(state.hand[1].size, DuelFrame.MAX_OPP_HAND_CARDS)
        for (i in 0 until minOf(oppCount, oppDealLanded)) {
            drawOppHandBack(canvas, DuelFrame.oppHandCardRect(i))
        }
        // Opening deal: the card in the air drops into its slot from above.
        if (oppDealFlight >= 0f && oppDealLanded < oppCount) {
            val slot = DuelFrame.oppHandCardRect(oppDealLanded)
            val lift = (1f - oppDealFlight) * (slot.height + 40f)
            drawOppHandBack(canvas, FrameRect(slot.left, slot.top - lift, slot.right, slot.bottom - lift))
        }
        // Field piles + counters (T31): each pile is the COMPOSED
        // chassis (pages strip + shelf + shadow + back) drawn so the
        // back lands on the pile slot; the pages face screen-centre
        // per mirrored side. The count label is drawn from the
        // duel_fonts glyph sheet, centred on the composition with its
        // glyph tops at slot.bottom + 7 - per-pile dx/dy anchors are
        // GONE with the old text drawing. Fallback: bare back + no
        // count when the pack does not ship the chassis art.
        for (side in 0..1) {
            val own = side == 0
            val deckBase = if (own) 760 to 460 else 290 to 140
            val joey = sheetArt?.joeyPiles == true
            val fusionSlot = DuelFrame.fusionSlot(side, joey)
            val graveSlot = DuelFrame.graveSlot(side, joey)
            val fusionX = fusionSlot.centerX
            val graveY = graveSlot.centerY
            drawClassicPile(canvas, fusionX, fusionSlot.centerY, false, state.fusion.getOrElse(side) { 0 }, 0, false, false)
            drawClassicPile(canvas, deckBase.first.toFloat(), deckBase.second.toFloat(), false, state.deck[side], 0, false, true)
            val dead = state.gy[side]
            drawClassicPile(canvas, graveSlot.centerX, graveY, true, dead.size, dead.lastOrNull() ?: 0, true, true)
            drawExcludedPile(canvas, side, state.banished.getOrNull(side)?.size ?: 0)
        }
        // Zone cards, opponent rows first. T28: the sprite is the
        // measured native 50x72 placement (zoneCardRect), not a fit of
        // the whole slot. T30: the ATK/DEF digits keep the aspect lock,
        // now for ANY face-up monster (the user's original screenshot
        // shows the opponent's face-up card carrying its own
        // "1400 / 1200" line); face-down monsters keep no stats.
        for (player in intArrayOf(1, 0)) {
            for (zone in 0..4) {
                // The attacker never leaves its zone (its sword flies instead).
                run {
                    state.mon[player].getOrNull(zone)?.let { mon ->
                        val slot = DuelFrame.zoneRect(player, zone, monsterRow = true)
                        // A face-down monster is in defense, so it lies horizontal too; its ATK/DEF line
                        // shows only to its owner (original footage `12-44-46`, 8.0 s).
                        val def = mon.pos == "def"
                        val withStats = !mon.down || player == 0
                        val base = if (def) DuelFrame.zoneCardRotatedRect(slot, withStats)
                        else DuelFrame.zoneCardRect(slot, withStats)
                        val target = shakeOf(player, zone).let { dx ->
                            if (dx == 0f) base else base.copy(left = base.left + dx, right = base.right + dx)
                        }
                        // T53: a flipping card shows the face the animation is
                        // currently on, squashed towards its bottom edge.
                        val flip = flipOf(player, zone)
                        drawCard(
                            canvas, target, mon.id,
                            down = if (flip != null) !flip.front else mon.down,
                            rotate = def,
                            squash = flip?.height ?: 1f,
                        )
                        if (withStats) {
                            val (atk, defv) = statsOf(mon.id) ?: (null to null)
                            if (atk != null) {
                                drawStatsText(canvas, slot, atk, defv)
                            }
                        }
                        // S8: the original leaves the `atk_icon` sword resting on
                        // every monster that can still attack in the Battle Phase.
                        // The art is measured; the resting offset follows the
                        // user's capture 4 (no decoded per-zone coordinate exists).
                        if (player == 0 && state.phase == "Battle"
                            && PopupPresenter.canAttackWith(mon, state.canAct)) {
                            sheetArt?.atkIcon?.let { bmp ->
                                val sx = slot.left + slot.width * 0.18f
                                val sy = slot.top + slot.height * 0.72f
                                withAspect(canvas, sx, sy) {
                                    drawBitmap(
                                        bmp, null,
                                        RectF(-bmp.width * 0.3f, -bmp.height * 0.3f,
                                              bmp.width * 0.3f, bmp.height * 0.3f),
                                        glyphPaint,
                                    )
                                }
                            }
                        }
                    }
                }
                state.st[player].getOrNull(zone)?.let { set ->
                    val slot = DuelFrame.zoneRect(player, zone, monsterRow = false)
                    drawCard(
                        canvas, DuelFrame.zoneCardRect(slot, withStats = false),
                        set.id, set.down, rotate = false,
                    )
                    // REA 0x419b70: the named Type sits on the owner's upper corner of the card.
                    val icons = sheetArt?.raceIcons
                    if (icons != null && !set.down && set.race in 1..20) {
                        val card = DuelFrame.zoneCardRect(slot, withStats = false)
                        val cell = icons.width / 20
                        val cx = if (player == 0) card.left else card.right
                        val cy = if (player == 0) card.top else card.bottom
                        canvas.drawBitmap(
                            icons,
                            android.graphics.Rect((set.race - 1) * cell, 0, set.race * cell, icons.height),
                            android.graphics.RectF(
                                cx - cell / 2f, cy - icons.height / 2f, cx + cell / 2f, cy + icons.height / 2f,
                            ),
                            null,
                        )
                    }
                }
            }
        }
        // The field zones: the active Forest / Mountain / Umi... of each side.
        for (side in 0..1) {
            val id = state.field.getOrNull(side) ?: 0
            if (id > 0) {
                val slot = if (side == 0) DuelFrame.MY_FIELD else DuelFrame.OPP_FIELD
                // Joey seats the field zone a few pixels off (REA `JOEY_FIELD`: 286,353 / 766,236).
                val at = if (sheetArt?.joeyPiles == true) {
                    val cx = if (side == 0) 286f else 766f
                    val cy = if (side == 0) 353f else 236f
                    FrameRect(cx - 25f, cy - 36f, cx + 25f, cy + 36f)
                } else {
                    slot
                }
                drawCard(canvas, at, id, false, rotate = false)
            }
        }
        // T32: battle motion on top of the settled field (displaced
        // attacker, impact sprite, red damage digits, explosion frames).
        drawBattleFx(canvas, state)
        // T45: the rival summon shine, over the just-landed card.
        drawSummonFx(canvas)
        // S21.7: the fusion vortex / ring / sparkles, over the field.
        drawFusionFx(canvas)
        // S15.4/T48: explosions for effect-driven destruction.
        drawDestroyFx(canvas)
        // S15.3/T47: the activation rays over the field centre.
        drawActivateFx(canvas)
        // The coin toss, over the field.
        drawCoinFx(canvas)
        // Approximate dice / vija overlays (real art, inferred timing).
        drawDiceFx(canvas)
        drawVijaFx(canvas)
        // S15.2/T75: the set flash.
        drawSetFx(canvas)
        drawTributeFx(canvas)
        drawShuffleFx(canvas)
        // S15.6/T77: the affect icons over face-up S/T cards.
        drawAffectIcons(canvas)
        // S15.5/T78: the special summon swirl.
        drawSpecialSummonFx(canvas)
        // Highlight marks (tributes / attack source). L38: drawn from the
        // zone rects WITHOUT aspect compensation - the grid frames stretch
        // with the painted field art, and the marks must sit on those
        // stretched cells.
        for (zone in highlights) {
            val rect = DuelFrame.zoneRect(0, zone, monsterRow = true)
            canvas.drawRect(rect.left + 2f, rect.top + 2f, rect.right - 2f, rect.bottom - 2f, borderPaint)
        }
        for (target in pickTargets) {
            val rect = DuelFrame.zoneRect(target.player, target.zone, target.monsterRow)
            canvas.drawRect(rect.left + 2f, rect.top + 2f, rect.right - 2f, rect.bottom - 2f, borderPaint)
        }
    }

    /**
     * T32 (S13.1): battle motion layers over the settled field - the
     * displaced attacker sliding toward its target (original capture
     * `k118`), the impact sprite (`effect/atk_eff`), the red damage
     * digits over the victim (`font/damage00`, glyph order `0..9,+,-`)
     * and the 7-frame explosion (`effect/expl1..7`). The flying card
     * keeps plain frame geometry (T23); bitmap layers keep the aspect
     * lock.
     */
    private fun drawBattleFx(canvas: Canvas, state: DuelState?) {
        val f = fx ?: return
        val victimSlot = if (f.toZone >= 0) {
            DuelFrame.zoneRect(f.victimPlayer, f.toZone, monsterRow = true)
        } else {
            // Direct attack: strike the enemy row in the attacker's column.
            DuelFrame.zoneRect(f.victimPlayer, f.fromZone, monsterRow = true)
        }
        // A direct attack lands on the rival's top edge (footage 2026-11-12_06-05-40:
        // the sword rests at about (512,60); mirrored for a hit on the player).
        val vcx = if (f.toZone >= 0) (victimSlot.left + victimSlot.right) / 2f else DIRECT_TARGET_X
        val vcy = if (f.toZone >= 0) (victimSlot.top + victimSlot.bottom) / 2f
        else if (f.victimPlayer == 1) DIRECT_TARGET_Y else 600f - DIRECT_TARGET_Y
        val art = sheetArt
        val from = DuelFrame.zoneRect(f.attackerPlayer, f.fromZone, monsterRow = true)
        val fromCx = (from.left + from.right) / 2f
        val fromCy = (from.top + from.bottom) / 2f
        // The sprite is drawn blade-up, so 0 degrees points up.
        val aim = Math.toDegrees(Math.atan2((vcx - fromCx).toDouble(), (fromCy - vcy).toDouble())).toFloat()
        if (f.sword) {
            // Turns in place from the attacker's facing toward the target, then flies.
            val facing = if (f.victimPlayer == 0) 180f else 0f
            val turn = ((aim - facing + 540f) % 360f) - 180f
            val angle = if (f.counter <= 128) facing + turn * f.counter / 128f else aim
            art?.atkIcon?.let { drawTurned(canvas, it, fromCx + (vcx - fromCx) * f.offset, fromCy + (vcy - fromCy) * f.offset, angle) }
        }
        if (f.impact) {
            val alpha = ((512 - f.counter) * 2).coerceIn(0, 255)
            glyphPaint.alpha = alpha
            art?.atkEff?.let { bmp ->
                val half = 40f * (f.counter - 256).coerceAtLeast(0) / 128f
                withAspect(canvas, vcx, vcy) { drawBitmap(bmp, null, RectF(-half, -half, half, half), glyphPaint) }
            }
            // An inferred attack has no origin zone, so its blade points at the defender's side.
            val angle = if (f.slide) aim else if (f.victimPlayer == 0) 180f else 0f
            art?.atkIcon2?.let { drawTurned(canvas, it, vcx, vcy, angle) }
            glyphPaint.alpha = 255
        }
        if (f.explFrame >= 0) {
            drawExplosion(canvas, f.explFrame, vcx, vcy)
        }
        if (f.reflectionCounter >= 0 && f.toZone >= 0) drawDamageReflection(canvas, victimSlot, f.reflectionCounter)
        f.number?.let { text ->
            if (f.toZone >= 0) {
                drawDamageNumber(canvas, vcx, vcy, text, f.numberProgress)
            } else {
                // Direct attack: the original floats the number near the top
                // centre over the rival (mirrored below for the player).
                drawDamageNumber(canvas, DIRECT_NUMBER_X, if (f.victimPlayer == 1) DIRECT_NUMBER_Y else 600f - DIRECT_NUMBER_Y, text, f.numberProgress)
            }
        }
    }

    /** Horizontal shake in frame px for the card in ([player], [zone]) while a hit is landing. */
    private fun shakeOf(player: Int, zone: Int): Float {
        val f = fx ?: return 0f
        if (f.shakeOffset == 0) return 0f
        val attacker = f.shakeAttacker && player == f.attackerPlayer && zone == f.fromZone
        val victim = f.shakeVictim && f.toZone >= 0 && player == f.victimPlayer && zone == f.toZone
        return if (attacker || victim) f.shakeOffset.toFloat() else 0f
    }

    /** Reference `dmg_ref`: the sheet slides across the hit zone, clipped to it, 16 ticks. */
    private fun drawDamageReflection(canvas: Canvas, slot: FrameRect, counter: Int) {
        val bmp = sheetArt?.dmgRef ?: return
        val left = slot.left.toInt()
        val right = slot.right.toInt()
        val movingLeft = ((right * (256 - counter) + (left - bmp.width) * counter) / 256)
        val visibleLeft = maxOf(left, movingLeft)
        val visibleRight = minOf(right, movingLeft + bmp.width)
        if (visibleRight <= visibleLeft) return
        val h = minOf(slot.height.toInt(), bmp.height)
        val cropY = maxOf(0, (bmp.height - h) / 2)
        val cy = (slot.top + slot.bottom) / 2f
        canvas.drawBitmap(
            bmp,
            Rect(visibleLeft - movingLeft, cropY, visibleRight - movingLeft, cropY + h),
            RectF(visibleLeft.toFloat(), cy - h / 2f, visibleRight.toFloat(), cy + h / 2f),
            glyphPaint,
        )
    }

    /** The normal summon: the card zooms over its zone, then the rainbow scrolls (see [SummonFxPresenter]). */
    private fun drawSummonFx(canvas: Canvas) {
        val f = summonFx ?: return
        val slot = DuelFrame.zoneRect(f.player, f.zone, monsterRow = true)
        val cx = (slot.left + slot.right) / 2f
        val cy = (slot.top + slot.bottom) / 2f
        spritePaint.alpha = f.alpha
        if (f.cardPhase) {
            val id = state?.mon?.getOrNull(f.player)?.getOrNull(f.zone)?.id
            id?.let(art)?.let { bmp ->
                withAspect(canvas, cx, cy) {
                    drawBitmap(bmp, null, RectF(-100f * f.scale, -145f * f.scale, 100f * f.scale, 145f * f.scale), spritePaint)
                }
            }
        } else {
            sheetArt?.summonRainbow?.let { bmp ->
                // A card-sized 50x72 window, drawn in two strips when it wraps past the bottom.
                val top = f.scrollY(bmp.height)
                val first = minOf(RAINBOW_H, bmp.height - top)
                withAspect(canvas, cx, cy) {
                    var y = -RAINBOW_H / 2f
                    for ((from, rows) in listOf(top to first, 0 to RAINBOW_H - first)) {
                        if (rows <= 0) continue
                        drawBitmap(bmp, Rect(0, from, RAINBOW_W, from + rows), RectF(-RAINBOW_W / 2f, y, RAINBOW_W / 2f, y + rows), spritePaint)
                        y += rows
                    }
                }
            }
        }
        spritePaint.alpha = 255
    }

    private fun drawTurned(canvas: Canvas, bmp: Bitmap, cx: Float, cy: Float, degrees: Float) {
        withAspect(canvas, cx, cy) {
            rotate(degrees)
            drawBitmap(bmp, null, RectF(-bmp.width / 2f, -bmp.height / 2f, bmp.width / 2f, bmp.height / 2f), glyphPaint)
        }
    }

    private fun drawCentre(canvas: Canvas, bmp: Bitmap, cx: Float, cy: Float) {
        withAspect(canvas, cx, cy) {
            drawBitmap(
                bmp, null,
                RectF(-bmp.width / 2f, -bmp.height / 2f, bmp.width / 2f, bmp.height / 2f),
                glyphPaint,
            )
        }
    }

    /** T32: red damage digits sliced from `font/damage00` (12 glyphs x 16px). */
    /**
     * Reference `_damage_number` (45d890 / 460790): glyphs laid out right to left, each one
     * starting [progress] units later than its right neighbour and bouncing on a cosine.
     */
    private fun drawDamageNumber(canvas: Canvas, cx: Float, cy: Float, text: String, progress: Int) {
        val sheet = sheetArt?.damageDigits ?: return
        val gw = DAMAGE_GLYPH_W
        val gh = sheet.height
        val count = text.length
        val step = 64 / maxOf(count - 1, 1)
        withAspect(canvas, cx, cy) {
            var right = count * gw / 2
            for (index in 0 until count) {
                val value = progress - index * step
                right -= gw
                if (value < 0) continue
                var y = -gh / 2
                if (value < 128) {
                    y -= (damageCos(value * 2 - 128) * gh) shr 16
                } else if (value < 192) {
                    y -= (damageCos(value * 4 - 128) * (gh / 4)) shr 16
                }
                val ch = text[count - 1 - index]
                val idx = when (ch) {
                    in '0'..'9' -> ch - '0'
                    '+' -> 10
                    '-' -> 11
                    else -> continue
                }
                drawBitmap(
                    sheet, Rect(idx * gw, 0, idx * gw + gw, gh),
                    RectF(right.toFloat(), y.toFloat(), (right + gw).toFloat(), (y + gh).toFloat()), glyphPaint,
                )
            }
        }
    }

    /** The original's 512-step fixed-point cosine (65536 = 1.0). */
    private fun damageCos(angle: Int): Int = (kotlin.math.cos((angle and 511) * Math.PI / 256.0) * 65536.0).toInt()

    companion object {
        const val DECK_DOUBLE_TAP_MS = 400L

        /** T32: `font/damage00.bmp` is 192x40 = 12 glyphs of 16x40. */
        private const val DAMAGE_GLYPH_W = 16
        private const val RAINBOW_W = 50
        private const val RAINBOW_H = 72

        /** Frame-space spot of the damage number after a direct attack (footage 2026-11-12_06-05-40). */
        private const val DIRECT_TARGET_X = 512f
        private const val DIRECT_TARGET_Y = 62f
        private const val DIRECT_NUMBER_X = 528f
        private const val DIRECT_NUMBER_Y = 135f

        /**
         * S21.7: six sparkle positions around the fusion vortex, measured on
         * the recording's peak frame (240) relative to the vortex centre.
         */
        private val SPARKLE_OFFSETS = listOf(
            -75f to -105f, 155f to -95f, -155f to 10f,
            205f to 35f, -100f to 135f, 100f to 150f,
        )

        /** `fu_kira_*` art is 10..22 px; drawn ~1.2x so it reads. */
        private const val SPARKLE_SCALE = 1.2f
    }

    /**
     * T23 (S12.1): NO aspect compensation for card sprites - cards draw
     * at frame geometry and stretch with the field, exactly like the
     * original's framebuffer under full-bleed; TEXT keeps withAspect.
     *
     * T28: [rect] is already the measured placement - the native 50x72
     * sprite box inside the zone slot ([DuelFrame.zoneCardRect], or the
     * 72x50 rotated box for defense), so fit-center keeps art/backs of
     * any source size inside it without inventing slot-relative sizing.
     */
    private fun drawCard(
        canvas: Canvas,
        rect: FrameRect,
        id: Int,
        down: Boolean,
        rotate: Boolean,
        squash: Float = 1f,
        alpha: Float = 1f,
    ) {
        val bitmap = if (down) backFor(rect) else art(id) ?: backFor(rect)
        val previousAlpha = cardPaint.alpha
        cardPaint.alpha = (255f * alpha.coerceIn(0f, 1f)).toInt()
        val cx = (rect.left + rect.right) / 2f
        val cy = (rect.top + rect.bottom) / 2f
        canvas.save()
        canvas.translate(cx, cy)
        if (rotate) {
            // Defense position: 90° rotated, drawn into the 72x50 box.
            rotationMatrix.reset()
            rotationMatrix.postRotate(90f, bitmap.width / 2f, bitmap.height / 2f)
            val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, rotationMatrix, true)
            canvas.drawBitmap(
                rotated, null,
                RectF(-rect.width / 2f, -rect.height / 2f, rect.width / 2f, rect.height / 2f),
                cardPaint,
            )
        } else {
            // Fit-center inside the measured 50x72 sprite box. T53: during a
            // flip the width stays full and the height collapses towards the
            // card's BOTTOM edge (measured geometry, see [CardFlipPresenter]).
            val scale = minOf(rect.width / bitmap.width, rect.height / bitmap.height)
            val w = bitmap.width * scale
            val h = bitmap.height * scale
            if (squash >= 1f) {
                canvas.drawBitmap(bitmap, null, RectF(-w / 2, -h / 2, w / 2, h / 2), cardPaint)
            } else {
                val bottom = h / 2f
                canvas.drawBitmap(
                    bitmap, null,
                    RectF(-w / 2f, bottom - h * squash, w / 2f, bottom),
                    cardPaint,
                )
            }
        }
        canvas.restore()
        cardPaint.alpha = previousAlpha
    }

    /**
     * S21.7: the fusion effect over the field. The material cards fly to the
     * vortex's sides (they are drawn with the pack's own card art), the
     * spiral grows and fades, the white ring flashes and the six sparkle
     * frames cycle - geometry and durations measured in the fusion recording
     * (see [FusionFxPresenter]).
     */
    private fun drawFusionFx(canvas: Canvas) {
        val f = fusionFx ?: return
        fusionUzu?.let { bitmap ->
            if (f.uzuScale > 0f && f.uzuAlpha > 0f) drawTurnedSprite(canvas, bitmap, f.centerX, f.centerY, f.uzuScale, f.uzuAlpha, f.degrees)
        }
        fusionCir?.let { bitmap ->
            if (f.circleScale > 0f && f.circleAlpha > 0f) drawTurnedSprite(canvas, bitmap, f.centerX, f.centerY, f.circleScale, f.circleAlpha, f.degrees)
        }
        for (sparkle in f.sparkles) {
            val bitmap = fusionSparkles.getOrNull(sparkle.image) ?: continue
            drawFxSprite(canvas, bitmap, sparkle.x, sparkle.y, 1f, 1f)
        }
        for (card in f.cards) {
            if (card.alpha <= 0f) continue
            drawCard(canvas, card.rect, card.cardId, down = false, rotate = false, alpha = card.alpha)
        }
    }

    private fun drawTurnedSprite(canvas: Canvas, bitmap: Bitmap, cx: Float, cy: Float, scale: Float, alpha: Float, degrees: Float) {
        spritePaint.alpha = (255f * alpha.coerceIn(0f, 1f)).toInt()
        withAspect(canvas, cx, cy) {
            rotate(degrees)
            val hw = bitmap.width * scale / 2f
            val hh = bitmap.height * scale / 2f
            drawBitmap(bitmap, null, RectF(-hw, -hh, hw, hh), spritePaint)
        }
    }

    /**
     * S15.5/T78: the decoded `sp_summon` swirl, centred on the summoned zone
     * and cycling the four frames of the a/d set with the cosine alpha.
     */
    private fun drawSpecialSummonFx(canvas: Canvas) {
        val frame = specialSummonFx ?: return
        val slot = DuelFrame.zoneRect(frame.side, frame.zone, monsterRow = true)
        val cx = (slot.left + slot.right) / 2f
        val cy = (slot.top + slot.bottom) / 2f
        specialSummonCard(frame)?.let { card ->
            val rows = frame.jitter
            val w = card.width.toFloat().coerceAtMost(if (frame.defense) 72f else 50f)
            val h = if (frame.defense) 50f else 72f
            if (rows != null) {
                // The distortion phase: every row shifted, lightened 25%.
                withAspect(canvas, cx, cy) {
                    for (r in rows.indices) {
                        val from = r * card.height / rows.size
                        val to = maxOf((r + 1) * card.height / rows.size, from + 1)
                        drawBitmap(
                            card, Rect(0, from, card.width, to),
                            RectF(-w / 2f + rows[r], -h / 2f + r, w / 2f + rows[r], -h / 2f + r + 1f),
                            lightenPaint,
                        )
                    }
                }
            } else if (frame.cardWhole) {
                withAspect(canvas, cx, cy) {
                    drawBitmap(card, null, RectF(-w / 2f, -h / 2f, w / 2f, h / 2f), glyphPaint)
                }
            }
        }
        if (frame.alpha <= 0f) return
        val layers = if (frame.defense) spSumDefense else spSumAttack
        val bitmap = layers.getOrNull(frame.frame) ?: return
        spritePaint.alpha = (255f * frame.alpha.coerceIn(0f, 1f)).toInt()
        canvas.drawBitmap(
            bitmap, null,
            RectF(cx - bitmap.width / 2f, cy - bitmap.height / 2f, cx + bitmap.width / 2f, cy + bitmap.height / 2f),
            spritePaint,
        )
    }

    private val lightenPaint = android.graphics.Paint().apply {
        colorFilter = android.graphics.ColorMatrixColorFilter(
            android.graphics.ColorMatrix(
                floatArrayOf(
                    0.75f, 0f, 0f, 0f, 63.75f,
                    0f, 0.75f, 0f, 0f, 63.75f,
                    0f, 0f, 0.75f, 0f, 63.75f,
                    0f, 0f, 0f, 1f, 0f,
                ),
            ),
        )
    }
    private var spCardKey = ""
    private var spCardBitmap: Bitmap? = null

    /** The summoned card turned like its zone: a quarter turn for defense, a half turn for the rival. */
    private fun specialSummonCard(frame: SpecialSummonFxPresenter.Fx): Bitmap? {
        if (frame.cardId <= 0) return null
        val key = "${frame.cardId}:${frame.defense}:${frame.side}"
        if (key != spCardKey) {
            val base = art(frame.cardId)
            val turns = (if (frame.defense) 1 else 0) + frame.side * 2
            spCardBitmap = base?.let {
                if (turns == 0) it else Bitmap.createBitmap(
                    it, 0, 0, it.width, it.height,
                    android.graphics.Matrix().apply { postRotate(turns * 90f) }, true,
                )
            }
            spCardKey = key
        }
        return spCardBitmap
    }

    /**
     * S15.6/T77: the affect icon over its face-up S/T card, centred on the
     * card's sprite box (the placement the decoded blit arguments describe).
     */
    private fun drawAffectIcons(canvas: Canvas) {
        if (affectIcons.isEmpty() || affectAlpha <= 0f) return
        spritePaint.alpha = (255f * affectAlpha.coerceIn(0f, 1f)).toInt()
        for (mark in affectIcons) {
            val bitmap = when (mark.icon) {
                AffectIconPresenter.Icon.EQUIP -> icoEquip
                AffectIconPresenter.Icon.CONTINUOUS -> icoConti
                AffectIconPresenter.Icon.FIELD -> icoField
            } ?: continue
            val slot = DuelFrame.zoneRect(mark.side, mark.zone, monsterRow = false)
            val box = DuelFrame.zoneCardRect(slot, withStats = false)
            val cx = (box.left + box.right) / 2f
            val cy = (box.top + box.bottom) / 2f
            canvas.drawBitmap(
                bitmap, null,
                RectF(
                    cx - bitmap.width / 2f,
                    cy - bitmap.height / 2f,
                    cx + bitmap.width / 2f,
                    cy + bitmap.height / 2f,
                ),
                spritePaint,
            )
        }
    }

    /**
     * S15.2/T75: the set flash + ring of stars over the card's zone. The
     * flash art (79x78) is drawn at the decoded size (up to 176 px) and the
     * eight stars at their native size on the measured ring.
     */
    /**
     * The shuffle panel flies from the seat's deck zone to the centre and back (`0x43a5c0`), and while it rests
     * there the five deck frames cycle inside it.
     */
    private fun drawShuffleFx(canvas: Canvas) {
        val frame = shuffleFx ?: return
        val panel = shufflePanel ?: return
        val deck = if (frame.seat == 0) DuelFrame.MY_DECK else DuelFrame.OPP_DECK
        val startX = (deck.left + deck.right) / 2f
        val startY = (deck.top + deck.bottom) / 2f
        val progress = frame.t / 256f
        val cx = if (frame.flying) startX + (ShuffleFxPresenter.CENTER_X - startX) * progress else ShuffleFxPresenter.CENTER_X
        val cy = if (frame.flying) startY + (ShuffleFxPresenter.CENTER_Y - startY) * progress else ShuffleFxPresenter.CENTER_Y
        val scale = if (frame.flying) frame.scale else 1f
        // The reference fades the flying panel with the same weight that sizes it (alpha = transition * 4).
        spritePaint.alpha = if (frame.flying) minOf(255, frame.t) else 255
        withAspect(canvas, cx, cy) {
            drawBitmap(
                panel, null,
                RectF(-panel.width * scale / 2f, -panel.height * scale / 2f, panel.width * scale / 2f, panel.height * scale / 2f),
                spritePaint,
            )
        }
        spritePaint.alpha = 255
        if (!frame.flying) {
            val deckArt = shuffleFrames.getOrNull(frame.frame - 1) ?: return
            withAspect(canvas, ShuffleFxPresenter.CENTER_X, ShuffleFxPresenter.FRAME_CENTER_Y) {
                drawBitmap(
                    deckArt, null,
                    RectF(-deckArt.width / 2f, -deckArt.height / 2f, deckArt.width / 2f, deckArt.height / 2f),
                    spritePaint,
                )
            }
        }
    }

    private fun drawSetFx(canvas: Canvas) {
        val frame = setFx ?: return
        drawFlashFrame(canvas, frame)
    }

    /** Tribute marks of the reference: card_pika_h glow, spinning eff_set_y, rising stars. */
    private fun drawTributeFx(canvas: Canvas) {
        val marks = tributeFx ?: return
        for (mark in marks) {
            val slot = DuelFrame.zoneRect(mark.side, mark.zone, monsterRow = true)
            val cx = (slot.left + slot.right) / 2f
            val cy = (slot.top + slot.bottom) / 2f
            for (glow in mark.glow) drawTributeSprite(canvas, tributeHighlight, cx, cy, glow)
            drawTributeSprite(canvas, setFlashYellow, cx, cy, mark.ring)
            for (star in mark.stars) {
                val bitmap = setStarsYellow.getOrNull(star.image) ?: continue
                spritePaint.alpha = star.alpha.coerceIn(0, 255)
                canvas.drawBitmap(
                    bitmap, null,
                    RectF(
                        cx + star.x - bitmap.width / 2f, cy + star.y - bitmap.height / 2f,
                        cx + star.x + bitmap.width / 2f, cy + star.y + bitmap.height / 2f,
                    ),
                    spritePaint,
                )
            }
        }
        spritePaint.alpha = 255
    }

    private fun drawTributeSprite(canvas: Canvas, bitmap: Bitmap?, cx: Float, cy: Float, sprite: TributeFxPresenter.Sprite) {
        bitmap ?: return
        if (sprite.scale <= 0 || sprite.alpha <= 0) return
        val scale = sprite.scale / 65536f
        spritePaint.alpha = sprite.alpha.coerceIn(0, 255)
        withAspect(canvas, cx, cy) {
            rotate(sprite.angle * 360f / 512f)
            drawBitmap(
                bitmap, null,
                RectF(-bitmap.width * scale / 2f, -bitmap.height * scale / 2f, bitmap.width * scale / 2f, bitmap.height * scale / 2f),
                spritePaint,
            )
        }
    }

    private val additivePaint = Paint().apply {
        xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.ADD)
    }

    /** Reference `_render_set`: the lit copy of the card, the turning flash and the rising stars. */
    private fun drawFlashFrame(canvas: Canvas, frame: SetFxPresenter.Fx) {
        val slot = DuelFrame.zoneRect(frame.side, frame.zone, monsterRow = frame.monster)
        val cx = (slot.left + slot.right) / 2f
        val cy = (slot.top + slot.bottom) / 2f
        realBack(true)?.let { back ->
            val w = if (frame.defense) 72f else 50f
            val h = if (frame.defense) 50f else 72f
            additivePaint.alpha = (255f * frame.cardAlpha.coerceIn(0f, 1f)).toInt()
            withAspect(canvas, cx, cy) {
                drawBitmap(back, null, RectF(-w / 2f, -h / 2f, w / 2f, h / 2f), additivePaint)
            }
        }
        val flash = if (frame.monster) setFlashYellow else setFlashBlue
        if (flash != null) {
            spritePaint.alpha = (255f * frame.flashAlpha.coerceIn(0f, 1f)).toInt()
            withAspect(canvas, cx, cy) {
                rotate(frame.flashAngle)
                val hw = flash.width * frame.flashScale / 2f
                val hh = flash.height * frame.flashScale / 2f
                drawBitmap(flash, null, RectF(-hw, -hh, hw, hh), spritePaint)
            }
        }
        val stars = if (frame.monster) setStarsYellow else setStarsBlue
        additivePaint.alpha = (255f * frame.starAlpha.coerceIn(0f, 1f)).toInt()
        for (star in frame.stars) {
            val bitmap = stars.getOrNull(star.image) ?: continue
            canvas.drawBitmap(
                bitmap, null,
                RectF(
                    cx + star.x - bitmap.width / 2f, cy + star.y - bitmap.height / 2f,
                    cx + star.x + bitmap.width / 2f, cy + star.y + bitmap.height / 2f,
                ),
                additivePaint,
            )
        }
        spritePaint.alpha = 255
    }

    /** The coin toss: every blit of the current tick, in the order the original draws them. */
    private fun drawCoinFx(canvas: Canvas) {
        for (op in coinFx) {
            val dst = RectF(op.x.toFloat(), op.y.toFloat(), (op.x + op.w).toFloat(), (op.y + op.h).toFloat())
            spritePaint.alpha = (255f * op.alpha.coerceIn(0f, 1f)).toInt()
            when (op.sprite) {
                CoinFxModel.Sprite.ROT -> fxStrip(canvas, coinRot, op.frame, CoinFxModel.FRAME_W, dst)
                CoinFxModel.Sprite.SHA -> fxStrip(canvas, coinSha, op.frame, CoinFxModel.SHADOW, dst)
                CoinFxModel.Sprite.KIR -> fxStrip(canvas, coinKir, op.frame, CoinFxModel.SPARK, dst)
                CoinFxModel.Sprite.RIP -> coinRip?.let { canvas.drawBitmap(it, null, dst, spritePaint) }
                CoinFxModel.Sprite.GLINT -> drawCoinGlint(canvas, op, dst)
            }
        }
        spritePaint.alpha = 255
    }

    /** Die roll: every blit of the current tick, using the real dice.txt sheets. */
    private fun drawDiceFx(canvas: Canvas) {
        for (op in diceFx) {
            val sheet = DiceFx.sheet(op)
            val dst = RectF(op.x.toFloat(), op.y.toFloat(), (op.x + op.w).toFloat(), (op.y + op.h).toFloat())
            spritePaint.alpha = (255f * op.alpha.coerceIn(0f, 1f)).toInt()
            fxStrip(canvas, diceArt[sheet.asset], sheet.frame, sheet.sheetW, dst)
        }
        spritePaint.alpha = 255
    }

    /** Destiny Board overlay: the five vija.txt strips for each Spirit Message. */
    private fun drawVijaFx(canvas: Canvas) {
        for (op in vijaFx) {
            val dst = RectF(op.x.toFloat(), op.y.toFloat(), (op.x + op.w).toFloat(), (op.y + op.h).toFloat())
            spritePaint.alpha = (255f * op.alpha.coerceIn(0f, 1f)).toInt()
            fxStrip(canvas, vijaArt[op.asset], op.frame, op.sheetW, dst)
        }
        spritePaint.alpha = 255
    }

    private fun fxStrip(canvas: Canvas, strip: Bitmap?, frame: Int, frameW: Int, dst: RectF) {
        val bmp = strip ?: return
        val x = frame * frameW
        canvas.drawBitmap(bmp, Rect(x, 0, x + frameW, bmp.height), dst, spritePaint)
    }

    /** `coin_ref` (a diagonal white band) slides across the coin, clipped to the coin disc and added to it. */
    private fun drawCoinGlint(canvas: Canvas, op: CoinFxModel.Op, dst: RectF) {
        val ref = coinRef ?: return
        val mask = coinMask ?: return
        val buf = Bitmap.createBitmap(op.w, op.h, Bitmap.Config.ARGB_8888)
        val g = Canvas(buf)
        g.drawBitmap(ref, op.frame.toFloat(), 0f, null)
        g.drawBitmap(mask, 0f, 0f, coinMaskPaint)
        canvas.drawBitmap(buf, null, dst, coinGlintPaint)
        buf.recycle()
    }

    /**
     * S15.3/T47: the kouka rays at the measured (525, 300) anchor, scaled by
     * the decoded cosine envelope. Both layers share the centre: the `ue`
     * art draws the upper rays and the `sita` art the lower ones.
     */
    private fun drawActivateFx(canvas: Canvas) {
        val frame = activateFx ?: return
        val cx = ActivateFxPresenter.CENTER_X
        val cy = ActivateFxPresenter.CENTER_Y
        if (frame.cardId > 0 && frame.cardScale > 0f && frame.cardAlpha > 0f) {
            art(frame.cardId)?.let { card ->
                spritePaint.alpha = (255f * frame.cardAlpha).toInt()
                val hw = 200f * frame.cardScale / 2f
                val hh = 290f * frame.cardScale / 2f
                withAspect(canvas, cx, cy) { drawBitmap(card, null, RectF(-hw, -hh, hw, hh), spritePaint) }
            }
        }
        if (!frame.rays || frame.rayScale <= 0f) return
        // Reference order: lower rays, white flash, upper rays.
        val layers = if (frame.monsterEffect) koukaYellow else koukaBlue
        val upper = layers.getOrNull(0)
        val lower = layers.getOrNull(1)
        fun ray(bitmap: Bitmap?, degrees: Float) {
            bitmap ?: return
            spritePaint.alpha = (255f * frame.rayAlpha).toInt()
            val half = ActivateFxPresenter.ART_SIZE * frame.rayScale / 2f
            withAspect(canvas, cx, cy) {
                rotate(degrees)
                drawBitmap(bitmap, null, RectF(-half, -half, half, half), spritePaint)
            }
        }
        ray(lower, frame.lowerAngle)
        activateFlashPaint.alpha = (255f * frame.flashAlpha).toInt()
        withAspect(canvas, cx, cy) {
            drawRect(
                -ActivateFxPresenter.FLASH_W / 2f, -ActivateFxPresenter.FLASH_H / 2f,
                ActivateFxPresenter.FLASH_W / 2f, ActivateFxPresenter.FLASH_H / 2f, activateFlashPaint,
            )
        }
        ray(upper, frame.upperAngle)
        spritePaint.alpha = 255
    }

    private val activateFlashPaint = Paint().apply { color = Color.WHITE }

    /**
     * S15.4/T48: the shipped 7-frame explosion over a zone whose monster was
     * removed by a card effect (no battle). Placement matches the battle
     * explosion: centred on the zone slot.
     */
    private fun drawDestroyFx(canvas: Canvas) {
        for (frame in destroyFx) {
            val slot = DuelFrame.zoneRect(frame.side, frame.zone, monsterRow = true)
            val cx = (slot.left + slot.right) / 2f
            val cy = (slot.top + slot.bottom) / 2f
            val counter = frame.counter
            breakShine?.let { shine ->
                for (s in BreakFx.shines(counter)) {
                    additivePaint.alpha = s.alpha
                    withAspect(canvas, cx + s.x, cy + s.y) {
                        drawBitmap(shine, null, RectF(-shine.width / 2f, -shine.height / 2f, shine.width / 2f, shine.height / 2f), additivePaint)
                    }
                }
            }
            breakCard(frame)?.let { card ->
                withAspect(canvas, cx, cy) {
                    for (p in BreakFx.pieces(card.width, card.height, counter)) {
                        val left = -card.width / 2f + p.x + p.dx
                        val top = -card.height / 2f + p.y + p.dy
                        drawBitmap(card, Rect(p.x, p.y, p.x + p.w, p.y + p.h), RectF(left, top, left + p.w, top + p.h), glyphPaint)
                    }
                }
            }
        }
    }

    private var breakShine: Bitmap? = null
    fun setBreakArt(shine: Bitmap?) {
        breakShine = shine
    }

    private var breakCardKey = ""
    private var breakCardBitmap: Bitmap? = null

    /** The destroyed card at field size (50x72), turned like its zone. */
    private fun breakCard(frame: DestroyFxPresenter.Fx): Bitmap? {
        if (frame.cardId <= 0) return null
        val key = "${frame.cardId}:${frame.defense}:${frame.side}"
        if (key != breakCardKey) {
            breakCardBitmap = art(frame.cardId)?.let { base ->
                val scaled = Bitmap.createScaledBitmap(base, 50, 72, true)
                val turns = (if (frame.defense) 1 else 0) + frame.side * 2
                if (turns == 0) scaled else Bitmap.createBitmap(
                    scaled, 0, 0, scaled.width, scaled.height,
                    Matrix().apply { postRotate(turns * 90f) }, true,
                )
            }
            breakCardKey = key
        }
        return breakCardBitmap
    }

    private fun drawExplosion(canvas: Canvas, tick: Int, cx: Float, cy: Float) {
        val expl = sheetArt?.expl ?: return
        for (layer in ExplosionFx.layers(tick)) {
            val bmp = expl.getOrNull(layer.frame) ?: continue
            val w = bmp.width * layer.scale / 2f
            val h = bmp.height * layer.scale / 2f
            glyphPaint.alpha = layer.alpha
            withAspect(canvas, cx, cy) {
                rotate(layer.degrees)
                drawBitmap(bmp, null, RectF(-w, -h, w, h), glyphPaint)
            }
        }
        glyphPaint.alpha = 255
    }

    /** Draws [bitmap] centred at (cx,cy) scaled by [scale] with [alpha]. */
    private fun drawFxSprite(
        canvas: Canvas,
        bitmap: Bitmap,
        cx: Float,
        cy: Float,
        scale: Float,
        alpha: Float,
    ) {
        val w = bitmap.width * scale
        val h = bitmap.height * scale
        spritePaint.alpha = (255f * alpha.coerceIn(0f, 1f)).toInt()
        canvas.drawBitmap(
            bitmap, null,
            RectF(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f),
            spritePaint,
        )
    }

    /**
     * T28→T30: ATK/DEF digits under face-up monsters. T30: the real
     * glyphs come from the shipped bitmap-font sheets, keyed to their
     * shared green matte (141,179,40) at load: `duel_fontm_b` carries
     * the cyan ATK digits, `duel_fontm_r` the maroon DEF digits and
     * `duel_fontm_k` the dark slash / digits - outlines baked into the
     * glyphs, so the drawn composition needs no paint colors at all.
     * Each 7x10 glyph line is drawn STRETCHED to 7x12 (measured: ink
     * rows 393..402 for a slot bottom 403), glyph top = slot.bottom -
     * 11, whole line = atkLen*7 + 15 slash zone + defLen*7 centred on
     * the slot's X centre. Text keeps the aspect lock around the line
     * centre (L60 rule). When the sheets are missing (pack without
     * `duel/font`), the pre-T30 measured text render is the fallback.
     */
    private fun drawStatsText(canvas: Canvas, slot: FrameRect, atk: Int, def: Int?) {
        val art = sheetArt
        val atkSheet = art?.statsAtk
        val defSheet = art?.statsDef
        val slashSheet = art?.statsSlash
        if (atkSheet == null || defSheet == null || slashSheet == null) {
            drawStatsFallbackText(canvas, slot, atk, def)
            return
        }
        val atkStr = atk.toString()
        val defStr = (def ?: 0).toString()
        val gw = DuelFrame.STATS_GLYPH_W
        val drawH = DuelFrame.STATS_GLYPH_DRAW_H
        val centre = (slot.left + slot.right) / 2f
        val top = slot.bottom - DuelFrame.STATS_TOP_GAP
        withAspect(canvas, centre, top + drawH / 2f) {
            // Sheet digits draw at start x per MEASURED cluster offset
            // from the slot centre (FrameMapper.T30 note), pitch 7.
            fun drawRow(sheet: Bitmap, str: String, startX: Float) {
                for (i in str.indices) {
                    val d = str[i] - '0'
                    if (d < 0 || d > 9) continue
                    val slice = Rect(d * gw, 0, d * gw + gw, DuelFrame.STATS_GLYPH_SHEET_H)
                    val x = startX + i * gw
                    drawBitmap(sheet, slice, RectF(x, -drawH / 2f, x + gw, drawH / 2f), glyphPaint)
                }
            }
            drawRow(atkSheet, atkStr, DuelFrame.STATS_ATK_OFFSET)
            drawBitmap(
                slashSheet, Rect(10 * gw, 0, 10 * gw + gw, DuelFrame.STATS_GLYPH_SHEET_H),
                RectF(DuelFrame.STATS_SLASH_OFFSET, -drawH / 2f, DuelFrame.STATS_SLASH_OFFSET + gw, drawH / 2f),
                glyphPaint,
            )
            drawRow(defSheet, defStr, DuelFrame.STATS_DEF_OFFSET)
        }
    }

    /**
     * T28 fallback (only when the font sheets fail to load): the
     * measured text render, centred line, baseline = slot.bottom - 2
     * (T28 measured). T39 (S14.2): all glyphs WHITE - the original
     * only colors ATK/DEF when the value is MODIFIED; the fallback
     * shows unmodified stats, so celeste/maroon are gone here too.
     */
    private fun drawStatsFallbackText(canvas: Canvas, slot: FrameRect, atk: Int, def: Int?) {
        val atkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 15f
            color = Color.WHITE
            setShadowLayer(1.5f, 1.5f, 1.5f, Color.rgb(0, 0, 0))
        }
        val slashPaint = Paint(atkPaint).apply { color = Color.WHITE }
        val defPaint = Paint(atkPaint).apply {
            color = Color.WHITE
            setShadowLayer(1.5f, 1.5f, 1.5f, Color.rgb(0, 0, 0))
        }
        val atkStr = "$atk"
        val midStr = " / "
        val defStr = "${def ?: 0}"
        val total = atkPaint.measureText(atkStr) + slashPaint.measureText(midStr) + defPaint.measureText(defStr)
        val centre = (slot.left + slot.right) / 2f
        val baseline = slot.bottom - 2f
        withAspect(canvas, centre, baseline) {
            var x = -total / 2f
            drawText(atkStr, x, 0f, atkPaint)
            x += atkPaint.measureText(atkStr)
            drawText(midStr, x, 0f, slashPaint)
            x += slashPaint.measureText(midStr)
            drawText(defStr, x, 0f, defPaint)
        }
    }

    private fun drawBack(canvas: Canvas, rect: FrameRect) {
        val bitmap = backFor(rect)
        // T23: no aspect compensation either - the real back fills the
        // 50x72 pile slot at frame geometry and stretches with the field
        // (fit-center of the 50x72 mini into a 50x72 slot = scale 1).
        val cx = (rect.left + rect.right) / 2f
        val cy = (rect.top + rect.bottom) / 2f
        canvas.save()
        canvas.translate(cx, cy)
        val scale = minOf(rect.width / bitmap.width, rect.height / bitmap.height)
        val w = bitmap.width * scale
        val h = bitmap.height * scale
        canvas.drawBitmap(bitmap, null, RectF(-w / 2, -h / 2, w / 2, h / 2), backPaint)
        canvas.restore()
    }

    /**
     * T11e: the back for a slot of this size — the pack's REAL official
     * back, mini (50x72) when it fills the slot at native scale or below
     * ([PackRepository.preferMiniBack]), full (200x290) for larger slots
     * like the face-down field zones, so nothing upscales into blur.
     * Falls back to the OTHER real size when only one shipped, and ONLY
     * when no installed pack ships any back (pre-T11e bundle) to the
     * procedural vortex (documented).
     */
    private fun backFor(rect: FrameRect): Bitmap {
        val wantMini = PackRepository.preferMiniBack(rect.width, rect.height)
        return realBack(wantMini)
            ?: realBack(!wantMini)
            ?: proceduralBack
    }

    /** Cached real back per size; misses cached too (documented fallback). */
    private fun realBack(mini: Boolean): Bitmap? {
        if (mini in realBackLoaded) return realBacks[mini]
        val file = PackRepository.findCardBack(packRoots, game = null, mini = mini)
        val bitmap = file?.let { BitmapFactory.decodeFile(it.absolutePath) }
        realBackLoaded += mini
        realBacks[mini] = bitmap
        return bitmap
    }

    /**
     * T27 opponent hand: the original draws the back at the slot's NATIVE
     * width (93) and clips the strip to 72 px, with the back's BOTTOM
     * anchored to the slot's bottom - the visible band is the card's
     * LOWER half (vortex hole at the strip's top, arcs below, KONAMI on
     * the bottom rim). The earlier [drawBack] fit the whole back into
     * 50x72; L53 then anchored the native-width back at the TOP, which
     * showed the upper half and read as upside down (user report,
     * side-by-side proof in `s10/backs_sbs.png`).
     */
    private fun drawOppHandBack(canvas: Canvas, rect: FrameRect) {
        val bitmap = backFor(rect)
        val cx = (rect.left + rect.right) / 2f
        // T27 (user report: "Te quedaron dadas vueltas las cartas del
        // rival"): the original anchors the back's BOTTOM to the slot
        // bottom - its strip shows the card's LOWER half (vortex hole at
        // the strip's top, swirl arcs below, KONAMI text on the bottom
        // rim). Anchoring the TOP (L53's reading) showed the upper half
        // instead: the hole sitting low, no text - it read as flipped.
        // Side-by-side proof: s10/backs_sbs.png (pre-fix vs original).
        canvas.save()
        canvas.translate(cx, rect.bottom)
        canvas.clipRect(-rect.width / 2f, -rect.height, rect.width / 2f, 0f)
        val w = rect.width
        val h = w * bitmap.height / bitmap.width.toFloat()
        canvas.drawBitmap(bitmap, null, RectF(-w / 2f, -h, w / 2f, 0f), backPaint)
        canvas.restore()
    }

    /**
     * T31: the pile is the composed 60x82 chassis (pages strip toward
     * the field's centre per side, shelf + cast shadow under the back)
     * with the back landing on the pile slot, plus the count label in
     * duel_fonts glyphs centred on the chassis. The count is drawn
     * whenever the label rendering is available (including a 0-count
     * pile, matching the always-visible label behavior) - the BACK only
     * when cards remain (T11c rule). Fallback (no chassis art in the
     * pack): bare back for the slot, no count.
     */
    /**
     * `ClassicPile.plan` (Yugi 42f0e0): a shadow strip and the pile's wall, both as deep as
     * the pile is tall (one step per four cards, 10 at forty), then the top card shifted
     * by that depth toward the screen edge and up. The graveyard wall is its own sheet and
     * shows its top card face up; the deck and the Fusion Deck show a back. Only the deck
     * and the graveyard print their count (`FUN_0042f0e0`).
     */
    private fun drawClassicPile(
        canvas: Canvas, cx: Float, cy: Float, grave: Boolean, count: Int, topId: Int, faceUp: Boolean, counter: Boolean,
    ) {
        if (count <= 0) return
        val art = sheetArt
        val depth = if (count >= 40) 10 else (count - 1) / 4
        val right = cx > 400f
        val left = cx.toInt() - 25
        val upper = cy.toInt() - 36
        art?.shadow?.let { shadow ->
            val src = if (right) Rect(0, 72 - depth, 50 + depth, 72 + depth) else Rect(0, 0, 50 + depth, 72 + depth)
            val y = if (right) upper + 72 - depth else upper
            pilePaint.alpha = 128
            canvas.drawBitmap(shadow, src, Rect(left, y, left + src.width(), y + src.height()), pilePaint)
        }
        (if (grave) art?.grave else art?.deck)?.let { wall ->
            val src = if (right) Rect(10 - depth, 0, 60, 72 + depth) else Rect(60, 0, 110 + depth, 72 + depth)
            val x = if (right) left else left - depth
            val y = upper - depth
            pilePaint.alpha = 255
            canvas.drawBitmap(wall, src, Rect(x, y, x + src.width(), y + src.height()), pilePaint)
        }
        val tx = cx + if (right) depth else -depth
        val ty = cy - depth
        drawCard(canvas, FrameRect(tx - 25f, ty - 36f, tx + 25f, ty + 36f), topId, !faceUp, rotate = false)
        if (counter) drawPileCount(canvas, cx.toInt(), cy.toInt(), count)
    }

    /**
     * `FUN_004604f0`: the digits of `duel_fonts` (11 glyphs of 6x8), right to left in steps
     * of 7 from the pile centre + 7, tops on the card's bottom edge.
     */
    /** Kaiba/Joey removed-from-play pile: one sprite, the count centred on it (REA `_excluded_pile`). */
    private fun drawExcludedPile(canvas: Canvas, side: Int, count: Int) {
        val art = sheetArt ?: return
        val image = art.excluded.getOrNull(side) ?: return
        val center = art.excludedCenter.getOrNull(side) ?: return
        if (count <= 0) return
        val anchor = art.excludedAnchor.getOrNull(side)
        val x = center.first - (anchor?.first ?: (image.width / 2))
        val y = center.second - (anchor?.second ?: (image.height / 2))
        pilePaint.alpha = 255
        canvas.drawBitmap(image, x.toFloat(), y.toFloat(), pilePaint)
        drawPileCount(canvas, center.first, center.second, count, centered = true)
    }

    private fun drawPileCount(canvas: Canvas, cx: Int, cy: Int, count: Int, centered: Boolean = false) {
        val sheet = sheetArt?.counts ?: return
        if (centered) {
            val gw = DuelFrame.COUNT_GLYPH_W
            val gh = DuelFrame.COUNT_GLYPH_H
            val digits = count.toString()
            withAspect(canvas, cx.toFloat(), cy - 1f) {
                for (i in digits.indices) {
                    val d = digits[i] - '0'
                    val x = -digits.length * 7 / 2f + i * 7
                    drawBitmap(sheet, Rect(d * gw, 0, d * gw + gw, gh), RectF(x, -gh / 2f, x + gw, gh / 2f), glyphPaint)
                }
            }
            return
        }
        val gw = DuelFrame.COUNT_GLYPH_W
        val gh = DuelFrame.COUNT_GLYPH_H
        val digits = count.toString()
        val run = (digits.length - 1) * 7 + gw
        val right = cx + gw
        withAspect(canvas, right - run / 2f, cy + 36f + gh / 2f) {
            for (i in digits.indices) {
                val d = digits[i] - '0'
                val x = -run / 2f + i * 7
                drawBitmap(sheet, Rect(d * gw, 0, d * gw + gw, gh), RectF(x, -gh / 2f, x + gw, gh / 2f), glyphPaint)
            }
        }
    }

    /** Procedural back styled after the original's dark-red vortex (no asset exists). */
    private fun buildBack(): Bitmap {
        val bitmap = Bitmap.createBitmap(50, 72, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.rgb(58, 12, 18))
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f
            color = Color.rgb(196, 120, 40)
        }
        canvas.drawRect(3f, 3f, 46f, 68f, paint)
        val inner = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.5f
            color = Color.rgb(140, 40, 30)
        }
        for (r in listOf(6f, 10f, 14f, 18f)) canvas.drawCircle(25f, 36f, r, inner)
        return bitmap
    }
}

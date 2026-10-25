package com.reaprojects.poc.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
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

    private val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val backPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f
        color = Color.rgb(255, 224, 80)
    }
    private val countPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 12f
        setShadowLayer(2f, 1f, 1f, Color.BLACK)
    }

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

    override fun onDraw(canvas: Canvas) {
        val state = state ?: return
        // Opponent hand: face-down backs in the measured top row
        // (hard-capped per the L35 no-uncapped-loop rule).
        for (i in 0 until minOf(state.hand[1].size, DuelFrame.MAX_OPP_HAND_CARDS)) {
            drawOppHandBack(canvas, DuelFrame.oppHandCardRect(i))
        }
        // Field piles + counters (deck drawn when cards remain). The
        // count labels sit under their piles at the measured offsets
        // (T11c-cal2: deck counts centered-right below the deck stack,
        // graveyard counts near the GY back's lower-left); each label is
        // aspect-compensated around its anchor so the digits keep their
        // uniform net size while the anchor stretches proportionally (L38).
        drawPile(canvas, DuelFrame.OPP_DECK, state.deck[1] > 0)
        drawPile(canvas, DuelFrame.OPP_GY, state.gy[1].isNotEmpty())
        drawPile(canvas, DuelFrame.MY_DECK, state.deck[0] > 0)
        drawPile(canvas, DuelFrame.MY_GY, state.gy[0].isNotEmpty())
        withAspect(canvas, DuelFrame.OPP_DECK.left + DuelFrame.OPP_DECK_COUNT_DX, DuelFrame.OPP_DECK.bottom + DuelFrame.OPP_DECK_COUNT_DY) {
            drawText("${state.deck[1]}", 0f, 0f, countPaint)
        }
        withAspect(canvas, DuelFrame.OPP_GY.left + DuelFrame.OPP_GY_COUNT_DX, DuelFrame.OPP_GY.bottom + DuelFrame.OPP_GY_COUNT_DY) {
            drawText("${state.gy[1].size}", 0f, 0f, countPaint)
        }
        withAspect(canvas, DuelFrame.MY_DECK.left + DuelFrame.MY_DECK_COUNT_DX, DuelFrame.MY_DECK.bottom + DuelFrame.MY_DECK_COUNT_DY) {
            drawText("${state.deck[0]}", 0f, 0f, countPaint)
        }
        withAspect(canvas, DuelFrame.MY_GY.left + DuelFrame.MY_GY_COUNT_DX, DuelFrame.MY_GY.bottom + DuelFrame.MY_GY_COUNT_DY) {
            drawText("${state.gy[0].size}", 0f, 0f, countPaint)
        }
        // Zone cards, opponent rows first. T28: the sprite is the
        // measured native 50x72 placement (zoneCardRect), not a fit of
        // the whole slot; ATK/DEF digits keep the aspect lock (text.
        for (player in intArrayOf(1, 0)) {
            for (zone in 0..4) {
                state.mon[player].getOrNull(zone)?.let { mon ->
                    val slot = DuelFrame.zoneRect(player, zone, monsterRow = true)
                    val def = !mon.down && mon.pos == "def"
                    val withStats = player == 0 && !mon.down
                    val target = if (def) DuelFrame.zoneCardRotatedRect(slot, withStats)
                    else DuelFrame.zoneCardRect(slot, withStats)
                    drawCard(canvas, target, mon.id, mon.down, rotate = def)
                    if (withStats) {
                        // Original shows ATK/DEF under own face-up monsters
                        // ("2000 / 600", T28 measured placement).
                        val (atk, defv) = statsOf(mon.id) ?: (null to null)
                        if (atk != null) {
                            drawStatsText(canvas, slot, atk, defv)
                        }
                    }
                }
                state.st[player].getOrNull(zone)?.let { set ->
                    val slot = DuelFrame.zoneRect(player, zone, monsterRow = false)
                    drawCard(
                        canvas, DuelFrame.zoneCardRect(slot, withStats = false),
                        set.id, set.down, rotate = false,
                    )
                }
            }
        }
        // Highlight marks (tributes / attack source). L38: drawn from the
        // zone rects WITHOUT aspect compensation - the grid frames stretch
        // with the painted field art, and the marks must sit on those
        // stretched cells.
        for (zone in highlights) {
            val rect = DuelFrame.zoneRect(0, zone, monsterRow = true)
            canvas.drawRect(rect.left + 2f, rect.top + 2f, rect.right - 2f, rect.bottom - 2f, borderPaint)
        }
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
    private fun drawCard(canvas: Canvas, rect: FrameRect, id: Int, down: Boolean, rotate: Boolean) {
        val bitmap = if (down) backFor(rect) else art(id) ?: backFor(rect)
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
            // Fit-center inside the measured 50x72 sprite box.
            val scale = minOf(rect.width / bitmap.width, rect.height / bitmap.height)
            val w = bitmap.width * scale
            val h = bitmap.height * scale
            canvas.drawBitmap(bitmap, null, RectF(-w / 2, -h / 2, w / 2, h / 2), cardPaint)
        }
        canvas.restore()
    }

    /**
     * T28: ATK/DEF digits under own face-up monsters, measured on
     * `s10/orig_c_frame.png` ("2000 / 600" under the MY_MON zone-1
     * monster at y 387..401): cyan-light ATK core with a deep-blue
     * shadow (glyph samples (108..132, 217..255, 255) over (3,60,128)),
     * a dark "/" separator, and a maroon DEF core with a maroon shadow
     * ((160,113..138, 121..160) over (72,0,18)). The line is centred on
     * the slot's X centre with the glyph bottoms 2 px above the slot
     * bottom (measured baseline 401 for a slot ending at 403). Text
     * keeps the aspect lock around the line centre (L60 rule).
     */
    private fun drawStatsText(canvas: Canvas, slot: FrameRect, atk: Int, def: Int?) {
        val atkPaint = Paint(countPaint).apply {
            textSize = 15f
            color = Color.rgb(120, 240, 255)
            setShadowLayer(1.5f, 1.5f, 1.5f, Color.rgb(3, 60, 128))
        }
        val slashPaint = Paint(countPaint).apply {
            textSize = 15f
            color = Color.rgb(70, 70, 70)
            setShadowLayer(1.5f, 1.5f, 1.5f, Color.BLACK)
        }
        val defPaint = Paint(countPaint).apply {
            textSize = 15f
            color = Color.rgb(200, 120, 155)
            setShadowLayer(1.5f, 1.5f, 1.5f, Color.rgb(72, 0, 18))
        }
        val atkStr = "$atk"
        val midStr = " / "
        val defStr = "${def ?: 0}"
        val total = atkPaint.measureText(atkStr) + slashPaint.measureText(midStr) + defPaint.measureText(defStr)
        val centre = (slot.left + slot.right) / 2f
        val baseline = slot.bottom - DuelFrame.ZONE_STATS_BASELINE_GAP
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

    private fun drawPile(canvas: Canvas, rect: FrameRect, show: Boolean) {
        if (show) drawBack(canvas, rect)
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

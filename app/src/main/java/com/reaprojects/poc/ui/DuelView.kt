package com.reaprojects.poc.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import com.reaprojects.poc.engine.DuelState

/**
 * T11c/S11.2 (L31 exact parity): the duel field layer of the virtual
 * 800x600 frame. This REPLACES the old GLSurfaceView batcher: a plain
 * Canvas view living INSIDE the frame-transformed container, so it draws
 * at the original coordinates ([DuelFrame]) and its taps resolve through
 * the very same geometry - no separate hit math to drift out of sync.
 *
 * Draws only cards/piles/counters; the marble background, panel and all
 * chrome come from the original bitmaps layered underneath by
 * [DuelActivity]. Card art comes from the bundle via the `art` lambda
 * (mini art, the 50x72 thumbnails); backs are procedural (no original
 * card-back bitmap exists in the packs - `list/back_*` are navigation
 * buttons; documented simplification).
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
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 11f
        setShadowLayer(2f, 1f, 1f, Color.BLACK)
    }
    private val countPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 12f
        setShadowLayer(2f, 1f, 1f, Color.BLACK)
    }
    private val backBitmap: Bitmap = buildBack()
    private val rotationMatrix = Matrix()

    fun update(state: DuelState?, highlights: Set<Int>) {
        this.state = state
        this.highlights = highlights
        invalidate()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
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

    override fun onDraw(canvas: Canvas) {
        val state = state ?: return
        // Opponent hand: face-down backs in the measured top row
        // (hard-capped per the L35 no-uncapped-loop rule).
        for (i in 0 until minOf(state.hand[1].size, DuelFrame.MAX_OPP_HAND_CARDS)) {
            drawBack(canvas, DuelFrame.oppHandCardRect(i))
        }
        // Field piles + counters (deck drawn when cards remain). The
        // count labels sit under their piles at the measured offsets
        // (T11c-cal2: deck counts centered-right below the deck stack,
        // graveyard counts near the GY back's lower-left).
        drawPile(canvas, DuelFrame.OPP_DECK, state.deck[1] > 0)
        drawPile(canvas, DuelFrame.OPP_GY, state.gy[1].isNotEmpty())
        drawPile(canvas, DuelFrame.MY_DECK, state.deck[0] > 0)
        drawPile(canvas, DuelFrame.MY_GY, state.gy[0].isNotEmpty())
        canvas.drawText("${state.deck[1]}", DuelFrame.OPP_DECK.left + DuelFrame.OPP_DECK_COUNT_DX, DuelFrame.OPP_DECK.bottom + DuelFrame.OPP_DECK_COUNT_DY, countPaint)
        canvas.drawText("${state.gy[1].size}", DuelFrame.OPP_GY.left + DuelFrame.OPP_GY_COUNT_DX, DuelFrame.OPP_GY.bottom + DuelFrame.OPP_GY_COUNT_DY, countPaint)
        canvas.drawText("${state.deck[0]}", DuelFrame.MY_DECK.left + DuelFrame.MY_DECK_COUNT_DX, DuelFrame.MY_DECK.bottom + DuelFrame.MY_DECK_COUNT_DY, countPaint)
        canvas.drawText("${state.gy[0].size}", DuelFrame.MY_GY.left + DuelFrame.MY_GY_COUNT_DX, DuelFrame.MY_GY.bottom + DuelFrame.MY_GY_COUNT_DY, countPaint)
        // Zone cards, opponent rows first.
        for (player in intArrayOf(1, 0)) {
            for (zone in 0..4) {
                state.mon[player].getOrNull(zone)?.let { mon ->
                    drawCard(
                        canvas, DuelFrame.zoneRect(player, zone, monsterRow = true),
                        mon.id, mon.down, rotate = !mon.down && mon.pos == "def",
                    )
                    if (player == 0 && !mon.down) {
                        // Original shows ATK/DEF under own face-up monsters ("1600/ 0").
                        val (atk, def) = statsOf(mon.id) ?: (null to null)
                        if (atk != null) {
                            val rect = DuelFrame.zoneRect(player, zone, monsterRow = true)
                            canvas.drawText(
                                "$atk / ${def ?: 0}",
                                rect.left + 4f, rect.bottom + 12f, labelPaint,
                            )
                        }
                    }
                }
                state.st[player].getOrNull(zone)?.let { set ->
                    drawCard(
                        canvas, DuelFrame.zoneRect(player, zone, monsterRow = false),
                        set.id, set.down, rotate = false,
                    )
                }
            }
        }
        // Highlight marks (tributes / attack source).
        for (zone in highlights) {
            val rect = DuelFrame.zoneRect(0, zone, monsterRow = true)
            canvas.drawRect(rect.left + 2f, rect.top + 2f, rect.right - 2f, rect.bottom - 2f, borderPaint)
        }
    }

    private fun drawCard(canvas: Canvas, rect: FrameRect, id: Int, down: Boolean, rotate: Boolean) {
        val bitmap = if (down) backBitmap else art(id) ?: backBitmap
        val cx = (rect.left + rect.right) / 2f
        val cy = (rect.top + rect.bottom) / 2f
        if (rotate) {
            // Defense position: 90° rotated, centered on the slot.
            rotationMatrix.reset()
            rotationMatrix.postRotate(90f, bitmap.width / 2f, bitmap.height / 2f)
            val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, rotationMatrix, true)
            val h = rect.width * (rotated.height / rotated.width.toFloat())
            canvas.drawBitmap(
                rotated, null,
                RectF(cx - rect.height / 2f, cy - h / 2f, cx + rect.height / 2f, cy + h / 2f),
                cardPaint,
            )
        } else {
            // Fit-center, aspect preserved (mini art is 50x72).
            val scale = minOf(rect.width / bitmap.width, rect.height / bitmap.height)
            val w = bitmap.width * scale
            val h = bitmap.height * scale
            canvas.drawBitmap(bitmap, null, RectF(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2), cardPaint)
        }
    }

    private fun drawBack(canvas: Canvas, rect: FrameRect) {
        canvas.drawBitmap(backBitmap, null, android.graphics.RectF(rect.left, rect.top, rect.right, rect.bottom), backPaint)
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

package com.reaprojects.poc.ui

import com.reaprojects.poc.data.GameClock
import kotlin.random.Random

/**
 * The special summon effect as the reference draws it (duel_basic_effects.gd `_special`,
 * Yugi 438c60 / 4394a0): the counter climbs 8 per native tick and the effect lives 41 ticks.
 *
 * - counter < 192: `sp_sum_[ad]1..4`, frame `(counter / 16) % 4`, cosine alpha;
 * - 64 < counter < 320: the summoned card drawn row by row, each row shifted by a random
 *   amount of at most `cos(counter - 192) >> 13` pixels, lightened by 25%;
 * - counter >= 320: the card itself, undistorted.
 *
 * The reference draws the row shifts from the duel's RNG; this port uses a visual-only RNG so a
 * special summon never changes how the duel's random numbers fall.
 */
class SpecialSummonFxPresenter(
    private val clock: () -> Long = { GameClock.now() },
    private val random: Random = Random.Default,
) {

    /** [frame] 0..3 selects sp_sum_[ad]1..4; -1 once the counter passes the sprite phase. */
    data class Fx(
        val side: Int,
        val zone: Int,
        val defense: Boolean,
        val frame: Int,
        val alpha: Float,
        val counter: Int = 0,
        val cardId: Int = 0,
        /** Horizontal shift of every row of the card, null outside the distortion phase. */
        val jitter: IntArray? = null,
    ) {
        /** The card is drawn whole from this counter on. */
        val cardWhole: Boolean get() = counter >= CARD_WHOLE
    }

    private var startAt = -1L
    private var side = 0
    private var zone = -1
    private var defense = false
    private var cardId = 0
    private var jitters: List<IntArray?> = emptyList()

    val active: Boolean get() = startAt >= 0

    fun onSummoned(side: Int, zone: Int, defense: Boolean, cardId: Int = 0) {
        if (zone < 0 || side !in 0..1) return
        startAt = clock()
        this.side = side
        this.zone = zone
        this.defense = defense
        this.cardId = cardId
        val rows = if (defense) ROWS_DEFENSE else ROWS_PORTRAIT
        jitters = (0 until TICKS).map { tick ->
            val counter = tick * STEP
            if (counter <= 63 || counter >= CARD_WHOLE) {
                null
            } else {
                val width = TributeFxPresenter.cosFx(counter - 192) shr 13
                IntArray(rows) { if (width > 0) random.nextInt(width) - width / 2 else 0 }
            }
        }
    }

    fun frame(): Fx? {
        if (startAt < 0) return null
        val tick = ((clock() - startAt) / TICK_MS).toInt()
        if (tick >= TICKS) {
            startAt = -1L
            return null
        }
        val counter = STEP * tick
        val frame = if (counter < SPRITE_END) (counter shr 4) and 3 else -1
        val alpha = if (frame < 0) 0f else (TributeFxPresenter.cosFx(counter - 96) shr 8).coerceIn(0, 255) / 255f
        return Fx(side, zone, defense, frame, alpha, counter, cardId, jitters.getOrNull(tick))
    }

    /** Ms until the next tick (ticker); null when idle. */
    fun dueInMs(): Long? {
        if (startAt < 0) return null
        val elapsed = clock() - startAt
        if (elapsed / TICK_MS + 1 >= TICKS) {
            startAt = -1L
            return null
        }
        return TICK_MS - elapsed % TICK_MS
    }

    fun cancel() {
        startAt = -1L
    }

    companion object {
        const val TICK_MS = 33L

        /** `counter += 8` per rendered frame. */
        const val STEP = 8

        /** 438c60: alive while the counter is <= 320, i.e. 41 ticks. */
        const val TICKS = 41

        /** The `sp_sum` sprites stop at counter 192. */
        const val SPRITE_END = 192

        /** The undistorted card replaces the distortion at counter 320. */
        const val CARD_WHOLE = 320

        /** Field-card art rows when upright / turned to defense. */
        const val ROWS_PORTRAIT = 72
        const val ROWS_DEFENSE = 50
    }
}

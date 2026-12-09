package com.reaprojects.poc.ui
import com.reaprojects.poc.data.GameClock

/**
 * The deck shuffle animation of the original (`duel/effect/shuffle.txt`), pure Kotlin, JVM-tested by
 * [ShuffleFxPresenterTest]. Decoded from `Yugi_Pc.exe` (see `odd/analysis/animations.md`):
 *
 * - action 0x60 (jump table 0x53b0d8, handler 0x406710) creates the effect (ctor 0x43da90) for a seat
 *   whose deck is not empty and shuffles the deck for real once the effect is over;
 * - step `0x438dd0` adds 8 to the counter at `[this+0x14]` every tick and keeps the object alive while it
 *   is below 0x144, so the counter reads 8, 16, ... 320: [TOTAL_TICKS] ticks at 30 Hz;
 * - draw `0x43a5c0`: for a counter under 0x40 or over 0x100 the framed panel (`deck_shuf_waku_?`, "Barajando
 *   Deck...") flies between the seat's deck zone and the screen centre (525, 300), growing from half to full
 *   size (`t = 4 * min(c, 0x140 - c)`, size `(t / 2 + 128) / 256`); from 0x40 to 0x100 it rests at the centre
 *   and the deck frame `deck_shuf1..5` (150x73) is drawn at (525, 326), frame `(c / 8) % 5 + 1`; the sound
 *   `card_move` (index 15) plays every time `c % 64 == 0` inside that window.
 */
class ShuffleFxPresenter(
    private val clock: () -> Long = { GameClock.now() },
) {

    /** One rendered frame. [flying] = the panel travels (size [scale]); otherwise [frame] 1..5 is the deck art. */
    data class Fx(
        val seat: Int,
        val flying: Boolean,
        /** 0..256: how far the panel is from the deck zone towards the centre (flying only). */
        val t: Int,
        /** Panel size factor 0.5..1.0. */
        val scale: Float,
        /** Shuffle art frame 1..5 (resting phase). */
        val frame: Int,
        /** The tick whose counter is a multiple of 64 inside the resting window: play `card_move`. */
        val sound: Boolean,
    )

    private var startAt = 0L
    private var active = false
    private var seat = 0
    private var lastSoundCounter = -1

    /** Starts the animation for [seat]'s deck (0 = the player, 1 = the rival). */
    fun onShuffle(seat: Int) {
        this.seat = seat
        startAt = clock()
        active = true
        lastSoundCounter = -1
    }

    fun cancel() {
        active = false
    }

    fun tick(): Fx? {
        if (!active) return null
        val counter = counterNow()
        if (counter >= END_COUNTER) {
            active = false
            return null
        }
        return frameFor(seat, counter, soundDue(counter))
    }

    private fun soundDue(counter: Int): Boolean {
        val due = counter in REST_START..REST_END && counter % 64 == 0 && counter != lastSoundCounter
        if (due) lastSoundCounter = counter
        return due
    }

    private fun counterNow(): Int = STEP * ((clock() - startAt) / TICK_MS + 1).toInt()

    /** Ms until the next tick; null when idle. */
    fun dueInMs(): Long? {
        if (!active) return null
        val elapsed = clock() - startAt
        return TICK_MS - elapsed % TICK_MS
    }

    companion object {
        const val TICK_MS = 33L
        const val STEP = 8
        /** The object dies once the counter reaches this (the exe tests `< 0x144`, counters are multiples of 8). */
        const val END_COUNTER = 0x144
        /** Resting window of the panel at the centre (counter 0x40..0x100). */
        const val REST_START = 0x40
        const val REST_END = 0x100
        const val TOTAL_TICKS = 40
        const val CENTER_X = 525f
        const val CENTER_Y = 300f
        const val FRAME_CENTER_Y = 326f

        /** The frame drawn for [counter] (exposed for tests). */
        fun frameFor(seat: Int, counter: Int, sound: Boolean = false): Fx {
            val resting = counter in REST_START..REST_END
            val travel = 4 * if (counter <= REST_END) counter else 0x140 - counter
            val t = travel.coerceIn(0, 256)
            return Fx(
                seat = seat,
                flying = !resting,
                t = t,
                scale = (t / 2 + 128) / 256f,
                frame = (counter shr 3) % 5 + 1,
                sound = sound,
            )
        }
    }
}

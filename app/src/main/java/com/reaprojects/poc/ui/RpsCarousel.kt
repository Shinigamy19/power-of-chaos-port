package com.reaprojects.poc.ui

/**
 * The pick screen's scrolling rows, measured off the original's capture
 * (`app/build/janken_capture.mkv`, 15 fps, 800x600):
 *  - the hands row scrolls LEFT and the opponent's eyes row scrolls RIGHT,
 *    both at 4 px per captured frame (60 px/s);
 *  - the hand art repeats paper, rock, scissors (period 600 = 3 tiles of 200);
 *  - the speed eases in from a standstill over ~14 frames, drops to ~1 px per
 *    frame while a tile is hovered or held, and eases to a stop when a hand is
 *    picked (before the scene slides out).
 *
 * Pure logic (no Android) so the numbers are pinned by tests.
 */
class RpsCarousel {

    /** Distance travelled so far, in frame pixels (always grows). */
    var position = 0f
        private set

    /** Current speed in frame pixels per second. */
    var speed = 0f
        private set

    /** Where the speed is heading. */
    var target = CRUISE
        private set

    /** Hover or hold on a tile: the row slows down. */
    fun hold(held: Boolean) {
        if (target != 0f) target = if (held) HELD else CRUISE
    }

    /** A hand was picked: ease to a stop. */
    fun stop() {
        target = 0f
    }

    /** Back to cruising (a tie re-prompts the pick). */
    fun resume() {
        target = CRUISE
    }

    fun step(dtSeconds: Float) {
        val dt = dtSeconds.coerceIn(0f, 0.1f)
        val delta = ACCEL * dt
        speed = if (speed < target) minOf(target, speed + delta) else maxOf(target, speed - delta)
        position += speed * dt
    }

    /** Horizontal shift of a row inside its 200 px pitch (0..200). */
    fun shift(): Float = position % TILE

    /** How many whole tiles have scrolled by: picks the art of each slot. */
    fun base(): Int = (position / TILE).toInt()

    /** The hand drawn in slot [slot] (0 = leftmost) of the hands row. */
    fun handAt(slot: Int): RpsPresenter.Hand = CYCLE[Math.floorMod(base() + slot, CYCLE.size)]

    companion object {
        const val TILE = 200f

        /** 4 px per 15 fps captured frame. */
        const val CRUISE = 60f

        /** Hover/hold: ~1 px per captured frame. */
        const val HELD = 15f

        /** 0 -> 4 px/frame in ~14 frames at 15 fps. */
        const val ACCEL = 64f

        /** Left-to-right order of the repeating art in the capture. */
        val CYCLE = listOf(
            RpsPresenter.Hand.PAPER,
            RpsPresenter.Hand.ROCK,
            RpsPresenter.Hand.SCISSORS,
        )
    }
}

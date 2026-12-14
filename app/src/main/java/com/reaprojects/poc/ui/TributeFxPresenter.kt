package com.reaprojects.poc.ui

import com.reaprojects.poc.data.GameClock
import kotlin.math.cos
import kotlin.random.Random

/**
 * The tribute mark of the original (`duel/effect/sacrifice.txt`), as the reference draws it
 * (duel_presentation.gd `_new_sacrifice` / `_tick_sacrifice` / `_render_sacrifice`,
 * FUN_004650d0 / 00464b00 / 00464d30).
 *
 * Every chosen tribute zone owns a mark whose counter climbs 8 per native tick but parks at
 * 0x80 until the summon releases it; then it runs on to 0x181 and dies. `ikenie` plays at 0x88.
 * Pure Kotlin, pinned by [TributeFxPresenterTest].
 */
class TributeFxPresenter(
    private val clock: () -> Long = { GameClock.now() },
    private val random: Random = Random.Default,
    private val onSound: () -> Unit = {},
) {
    /** One sprite draw: [scale] 65536 = natural size, [alpha] 0..255, [angle] 512 = a full turn. */
    data class Sprite(val scale: Int, val alpha: Int, val angle: Int)

    data class Star(val x: Float, val y: Float, val image: Int, val alpha: Int)

    data class Mark(
        val side: Int,
        val zone: Int,
        val glow: List<Sprite>,
        val ring: Sprite,
        val stars: List<Star>,
    )

    private class State(val side: Int, val zone: Int, val defense: Boolean, val points: List<Pair<Int, Int>>) {
        var counter = 0
        var rot = 0
        var release = false
    }

    private val marks = LinkedHashMap<Int, State>()
    private var lastTickAt = -1L

    /** True while any mark is alive. */
    val active: Boolean get() = marks.isNotEmpty()

    /** Keeps one unreleased mark per chosen zone: adds the new ones, drops the unchosen. */
    fun sync(side: Int, zones: Collection<Int>, defense: (Int) -> Boolean) {
        marks.entries.removeAll { (zone, s) -> !s.release && zone !in zones }
        for (zone in zones) if (zone in 0..4 && zone !in marks) marks[zone] = newState(side, zone, defense(zone))
        if (marks.isNotEmpty() && lastTickAt < 0) lastTickAt = clock()
    }

    /** The summon went through: every parked mark runs to its end. */
    fun release() {
        marks.values.forEach { it.release = true }
    }

    fun cancel() {
        marks.clear()
        lastTickAt = -1L
    }

    /** Runs the native ticks elapsed since the last call, then draws the live marks. */
    fun frame(): List<Mark>? {
        if (marks.isEmpty()) return null
        val now = clock()
        while (marks.isNotEmpty() && now - lastTickAt >= TICK_MS) {  // step() resets the clock when the last mark dies
            lastTickAt += TICK_MS
            step()
        }
        return marks.values.map(::render).ifEmpty { null }
    }

    /** Ms until the next native tick; null when idle. */
    fun dueInMs(): Long? {
        if (marks.isEmpty()) return null
        return (lastTickAt + TICK_MS - clock()).coerceAtLeast(1L)
    }

    private fun newState(side: Int, zone: Int, defense: Boolean): State {
        val points = (0 until 8).map { index ->
            val radius = (random.nextInt() and 31) + 16
            ((cosFx(index * 64) * radius) shr 16) to ((cosFx(index * 64 - 128) * radius) shr 16)
        }
        return State(side, zone, defense, points)
    }

    private fun step() {
        val it = marks.values.iterator()
        while (it.hasNext()) {
            val s = it.next()
            if (s.release || s.counter <= 0x7f) s.counter += 8
            if (s.counter == 0x88) onSound()
            if (s.counter >= 0x181) {
                it.remove()
                continue
            }
            s.rot += ringTurn(s.counter)
        }
        if (marks.isEmpty()) lastTickAt = -1L
    }

    /** The per-draw spin of `eff_set_y`. */
    private fun ringTurn(c: Int): Int {
        val after = c - 0x80
        return when {
            after < 0 -> (cosFx(after) shl 2) shr 16
            after == 0 -> 4
            else -> ((cosFx(after / 2 - 0x80) shl 2) shr 16) + 4
        }
    }

    private fun render(s: State): Mark {
        val c = s.counter
        val after = c - 0x80
        val def = if (s.defense) 1 else 0
        val glow = ArrayList<Sprite>(2)
        if (after > 0) {
            val alpha = minOf(cosFx(c - 0x100) shr 8, 0xff)
            var angle = def shl 7
            var scale = 0x10000
            if (after >= 0x80) {
                scale = (0x180 - after) * 0x100
                angle = (def - 3) * 0x80 + after * 3
                glow.add(Sprite(scale, alpha / 2, angle - (c - 0x100) / 2))
            }
            glow.add(Sprite(scale, alpha, angle))
        }
        val ring = when {
            after < 0 -> Sprite(c shl 9, (cosFx(after) shl 7) shr 16, -s.rot)
            after == 0 -> Sprite(0x10000, 0x80, -s.rot)
            else -> Sprite(
                if (after < 0x80) 0x10000 else after * 0x200,
                (cosFx(after / 2) * 0xb0) shr 16,
                -s.rot,
            )
        }
        val stars = ArrayList<Star>()
        if (after > 0) {
            val alpha = minOf(cosFx(c - 0x100) shr 8, 0xff)
            var e = after
            for ((px, py) in s.points) {
                if (e >= 0) {
                    val t = e / 8
                    stars.add(Star(px.toFloat(), (py - t * t / 16).toFloat(), t and 1, alpha))
                }
                e -= 0x10
            }
        }
        return Mark(s.side, s.zone, glow, ring, stars)
    }

    companion object {
        const val TICK_MS = 33L

        /** The original's 512-step fixed-point cosine (65536 = 1.0). */
        fun cosFx(angle: Int): Int = (cos((angle and 511) * 2 * Math.PI / 512) * 65536).toInt()
    }
}

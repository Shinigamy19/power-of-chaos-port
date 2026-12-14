package com.reaprojects.poc.ui

import kotlin.math.abs

/**
 * The fusion effect as the reference draws it (duel_special_effects.gd `_fusion` / `fusion_state`,
 * Yugi 438da0 / 439d20): 160 native ticks of `counter = 4 * tick`, always around (400, 300).
 *
 * The materials orbit the centre (radius 256 shrinking by a cosine from counter 128), the
 * `fusion_uzu` swirl grows, holds and shrinks away by counter 448, `fusion_cir` flashes between
 * 384 and 448 and `fu_kira` sparkles trail out from the centre in rings of 32 counter units.
 * The materials are replaced by the result card from counter 384; the result itself is the
 * duel state, so only the materials are drawn here.
 */
class FusionFxPresenter {

    /** One material card orbiting the vortex. */
    data class FlyingCard(
        val cardId: Int,
        val rect: FrameRect,
        val alpha: Float,
    )

    /** A `fu_kira` sparkle: [image] 0..2 = a1..a3, 3..5 = b1..b3. */
    data class Sparkle(val x: Float, val y: Float, val image: Int)

    data class Fx(
        val zone: Int,
        val centerX: Float,
        val centerY: Float,
        val cards: List<FlyingCard>,
        val uzuScale: Float,
        val uzuAlpha: Float,
        /** Degrees, shared by the swirl and the ring. */
        val degrees: Float,
        val circleScale: Float,
        val circleAlpha: Float,
        val sparkles: List<Sparkle>,
    )

    private var startMs = -1L
    private var zone = -1
    private var materials: List<Pair<Int, FrameRect>> = emptyList()

    val running: Boolean get() = startMs >= 0

    /**
     * Arms the timeline at [nowMs]. [materials] are the physical cards the fusion consumed; only
     * their ids are used, the reference puts them straight onto the orbit.
     */
    fun start(
        nowMs: Long,
        zone: Int,
        @Suppress("UNUSED_PARAMETER") centerX: Float,
        @Suppress("UNUSED_PARAMETER") centerY: Float,
        materials: List<Pair<Int, FrameRect>>,
    ) {
        this.startMs = nowMs
        this.zone = zone
        this.materials = materials
    }

    fun cancel() {
        startMs = -1L
        zone = -1
        materials = emptyList()
    }

    fun frame(nowMs: Long): Fx? {
        if (startMs < 0) return null
        val elapsed = nowMs - startMs
        if (elapsed < 0) return null
        val tick = (elapsed / TICK_MS).toInt()
        if (tick >= TICKS) {
            cancel()
            return null
        }
        val counter = tick * 4
        val state = state(counter, materials.size)

        var cards = emptyList<FlyingCard>()
        if (counter < 384) {
            var w = CARD_W
            var h = CARD_H
            if (counter < 32) {
                w = (50 * counter / 32).toFloat()
                h = (144 - 72 * counter / 32).toFloat()
            }
            cards = materials.mapIndexed { n, (id, _) ->
                val (px, py) = state.positions[n]
                FlyingCard(id, FrameRect(px - w / 2f, py - h / 2f, px + w / 2f, py + h / 2f), 1f)
            }
        }

        val circle = counter in 384 until 448
        val circleScale = if (circle) abs((cosFx(counter * 2 + 128) * 2 + 32768) / 65536f) else 0f
        val circleAlpha = if (circle) ((cosFx(counter * 2 - 256) shr 8) / 256f).coerceIn(0f, 1f) else 0f

        return Fx(
            zone, CENTER_X, CENTER_Y, cards,
            abs(state.swirlScale / 65536f), (state.swirlAlpha / 256f).coerceIn(0f, 1f),
            state.rotation * 360f / 512f,
            circleScale, circleAlpha, sparkles(counter, state.rotation),
        )
    }

    private class State(
        val rotation: Int,
        val positions: List<Pair<Float, Float>>,
        val swirlScale: Int,
        val swirlAlpha: Int,
    )

    private fun state(counter: Int, count: Int): State {
        var rotation = 0
        var angle = -128
        var tick = 0
        while (tick <= counter) {
            rotation -= if (tick < 128) (cosFx(tick - 128) shl 3) shr 16 else 8
            if (tick in 128 until 384) angle += -1 - (((65536 - cosFx((tick - 128) / 2)) * 64) shr 16)
            tick += 4
        }
        val radius = if (counter >= 128) cosFx((counter - 128) / 2) shr 8 else 256
        val positions = (0 until count).map { n ->
            val a = (if (count == 2) 128 else 0) + n * 512 / count + angle
            (CENTER_X + ((cosFx(a) * radius) shr 16)) to (CENTER_Y + ((cosFx(a - 128) * radius) shr 16))
        }
        val swirlScale = when {
            counter < 128 -> counter * 512
            counter < 384 -> 65536
            counter < 448 -> (448 - counter) * 1024
            else -> 0
        }
        val swirlAlpha = when {
            counter < 128 -> (cosFx(counter - 128) shl 8) shr 16
            counter < 384 -> 256
            counter < 448 -> (cosFx(counter * 2 - 256) shl 8) shr 16
            else -> 0
        }
        return State(rotation, positions, swirlScale, swirlAlpha)
    }

    private fun sparkles(counter: Int, rotation: Int): List<Sparkle> {
        val out = ArrayList<Sparkle>()
        var trail = minOf(counter and 31.inv(), 256)
        var radiusTick = counter - trail
        while (trail > 0) {
            if (radiusTick < 128) {
                val radius = cosFx(radiusTick) shr 7
                for (n in 0 until 4) {
                    val resource = PATTERNS[Math.floorMod(counter / 4 - trail + counter + n, 12)]
                    if (resource != 0) {
                        val angle = n * 128 + trail * 2 - counter + rotation
                        out.add(
                            Sparkle(
                                CENTER_X + ((cosFx(angle) * radius) shr 16),
                                CENTER_Y + ((cosFx(angle - 128) * radius) shr 16),
                                if (resource < 6) resource - 3 else resource - 6 + 3,
                            ),
                        )
                    }
                }
            }
            trail -= 32
            radiusTick += 32
        }
        return out
    }

    private fun cosFx(angle: Int): Int = TributeFxPresenter.cosFx(angle)

    companion object {
        const val TICK_MS = 33L

        /** 438da0 counts +4 and 439d20 ends past 0x27f: 160 ticks. */
        const val TICKS = 160

        const val CENTER_X = 400f
        const val CENTER_Y = 300f
        const val CARD_W = 50f
        const val CARD_H = 72f

        private val PATTERNS = intArrayOf(3, 4, 5, 4, 3, 0, 6, 7, 8, 7, 6, 0)
    }
}

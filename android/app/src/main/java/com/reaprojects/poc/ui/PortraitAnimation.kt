package com.reaprojects.poc.ui

/**
 * Per-tick animation of one portrait script group, ported from the reference's
 * `duel_portrait_effects.gd` (`animation_index` and the `render` match on the group code).
 * The full code is `count * 1000 + mode`; ticks are 30 Hz and `frame` counts from the cut-in start.
 */
object PortraitAnimation {
    data class Frame(val path: String, val x: Int, val y: Int)

    /** The frames of one group and its full animation code. */
    data class Group(val code: Int, val frames: List<Frame>)

    /**
     * One sprite to draw: [frame] indexes the group, (x, y) is its top-left unless [centered]
     * (then it is the centre and the picture is scaled by [scale]); [alpha] 0..1.
     */
    data class Pose(
        val frame: Int,
        val x: Int,
        val y: Int,
        val centered: Boolean = false,
        val scale: Float = 1f,
        val alpha: Float = 1f,
    )

    fun voiceTicks(voiceMs: Int): Int = (voiceMs / 33).let { if (it < 1) 32 else it }

    /** Reference `native_cos`: cos(angle * pi / 256) * 65536 truncated toward zero. */
    private fun nativeCos(angle: Int): Int = (Math.cos((angle and 511) * Math.PI / 256.0) * 65536.0).toInt()

    fun poses(group: Group, frame: Int, voiceMs: Int, tick: Int): List<Pose> {
        val frames = group.frames
        if (frames.isEmpty()) return emptyList()
        val mode = group.code % 1000
        val count = group.code / 1000
        val voice = voiceTicks(voiceMs)
        fun at(i: Int) = Pose(i, frames[i].x, frames[i].y)
        return when (mode) {
            1, 2 -> {
                if (mode == 2 && tick and 0x18 != 0) return emptyList()
                when ((tick shr 1) and 3) {
                    0 -> emptyList()
                    2 -> if (frames.size > 1) listOf(at(1)) else emptyList()
                    else -> listOf(at(0))
                }
            }
            3, 8 -> {
                val elapsed = frame - voice / 2
                if (elapsed < 0) emptyList()
                else listOf(at(minOf(maxOf(count, 2) - 1, elapsed / (if (mode == 3) 2 else 1)).coerceIn(0, frames.size - 1)))
            }
            4 -> if (frame >= voice / 2) listOf(at(0)) else emptyList()
            5 -> {
                if (frames.size < 2) return emptyList()
                val a = frames[0]
                val b = frames[1]
                listOf(0, 64).map { offset ->
                    val phase = frame * 4 + offset
                    val weight = nativeCos((phase and 127) - 128) shr 8
                    val alpha = nativeCos((phase * 2 and 255) - 128) shr 8
                    Pose(
                        frame = 0,
                        x = (a.x * weight + b.x * (256 - weight)) shr 8,
                        y = (a.y * weight + b.y * (256 - weight)) shr 8,
                        centered = true,
                        scale = ((phase and 127) + 128) / 256f,
                        alpha = (alpha / 256f).coerceIn(0f, 1f),
                    )
                }
            }
            // 42c6d0 -> 418370: the picture blends over the scene in 16 steps; drawn as plain alpha.
            6 -> listOf(Pose(0, 0, 0, alpha = minOf(15, (frame * 4) shr 4) / 15f))
            7 -> {
                val step = (frame - 8) / 3
                if (frame - 8 < 0) emptyList() else listOf(at(minOf(frames.size - 1, step)))
            }
            // Joey 416bc0: the hand slides between two positions, then the pieces step through.
            11 -> {
                if (frames.size < 2) return emptyList()
                val start = minOf(16, voice / 2)
                val weight = if (frame < start) (frame shl 8) / start else 256
                val from = frames[0]
                val to = frames[1]
                listOf(
                    Pose(
                        0,
                        (from.x * (256 - weight) + to.x * weight) shr 8,
                        (from.y * (256 - weight) + to.y * weight) shr 8,
                    ),
                )
            }
            10 -> {
                val start = minOf(16, voice / 2)
                if (frame < start || frames.size < 4) return emptyList()
                val step = minOf((frame - start) / 2, maxOf(count, 2) - 1)
                listOf(2 + step, step).filter { it < frames.size }.map { at(it) }
            }
            else -> emptyList()
        }
    }
}

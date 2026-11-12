package com.reaprojects.poc.ui

/**
 * Which `bust_up/win` art the end screen uses (scene scripts
 * `bust_up/win.txt`, `lose.txt`, `draw.txt`). The files are named from the
 * CPU's point of view: when the PLAYER wins the bubble is one of the CPU's
 * `lose_f00..02` lines, and when the player loses it is one of `win_f00..02`
 * (footage `2026-11-12_06-36-37.mp4`: a lost duel shows the purple `lose`
 * background and a `win_f0?` line, e.g. "He tenido suerte de poder utilizar
 * las cartas adecuadas en el momento perfecto."). A draw has a single line.
 */
object VictoryArt {
    private const val DIR = "bust_up/win/"

    /** `win`, `lose` or `draw` - the prefix of the background and overlay files. */
    private fun prefix(winner: Int): String = when (winner) {
        0 -> "win"
        1 -> "lose"
        else -> "draw"
    }

    fun background(winner: Int): String = DIR + prefix(winner) + "04#"

    /** The RGBA overlay that keeps its alpha. */
    fun letter(winner: Int): String = DIR + prefix(winner) + "03s"

    /** How many bubble lines this outcome has. */
    fun bubbleCount(winner: Int): Int = if (winner == 0 || winner == 1) 3 else 1

    /** The CPU's line for [winner], [pick] in `0 until bubbleCount`. */
    fun bubble(winner: Int, pick: Int): String {
        val line = pick.coerceIn(0, bubbleCount(winner) - 1)
        val owner = when (winner) {
            0 -> "lose"
            1 -> "win"
            else -> "draw"
        }
        return "${DIR}${owner}_f0$line#s"
    }
}

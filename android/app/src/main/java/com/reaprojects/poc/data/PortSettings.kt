package com.reaprojects.poc.data

/**
 * The reference's launcher settings. Chosen on the game select and read by every
 * screen when it opens, so they never change under a running duel.
 */
object PortSettings {
    /** Keep the original 4:3 frame with black bars instead of stretching. */
    @Volatile var originalAspect = false

    /** Requested display refresh rate; 0 leaves it to the system. */
    @Volatile var frameRate = 0

    /** Simulation speed: 1 or 2. */
    @Volatile var speed = 1

    /** Skip the opponent's speech, portrait reactions, voices and scene wipes. */
    @Volatile var quickPlay = false

    val FRAME_RATES = listOf(0, 30, 60)
}

/** The clock of every animation and pause, so 2x speeds them all alike. */
object GameClock {
    fun now(): Long = System.nanoTime() / 1_000_000L * PortSettings.speed

    /** Real milliseconds to wait for [gameMs] of game time. */
    fun delay(gameMs: Long): Long = gameMs / PortSettings.speed
}

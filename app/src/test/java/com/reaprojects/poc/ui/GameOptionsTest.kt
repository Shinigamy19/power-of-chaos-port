package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Per-game option plumbing (S5/S10): AI difficulty 1..9 (default 5)
 * persisted per game, and the original Joey "Full Deck" toggle. The
 * storage is a map-backed fake of SharedPreferences so the logic runs on
 * the JVM; GameSelectActivity only supplies the Android-backed lambdas.
 */
class GameOptionsTest {

    private val ints = mutableMapOf<String, Int>()
    private val bools = mutableMapOf<String, Boolean>()

    private val options = GameOptions(
        readInt = { ints[it] },
        writeInt = { key, value -> ints[key] = value },
        readBoolean = { bools[it] },
        writeBoolean = { key, value -> bools[key] = value },
    )

    @Test
    fun `defaults are difficulty 5 and full deck off`() {
        assertEquals(5, options.level("yugi"))
        assertFalse(options.fullDeck())
        assertEquals(GameLaunch("yugi", 5, false), options.launchFor("yugi"))
    }

    @Test
    fun `levels persist per game independently`() {
        options.setLevel("yugi", 8)
        options.setLevel("joey", 1)
        assertEquals(8, options.level("yugi"))
        assertEquals(1, options.level("joey"))
        assertEquals("other games keep the default", 5, options.level("kaiba"))
    }

    @Test
    fun `levels clamp to the 1 to 9 range`() {
        options.setLevel("yugi", 42)
        assertEquals(9, options.level("yugi"))
        ints["ai_level_yugi"] = 0  // hostile persisted value
        assertEquals(1, options.level("yugi"))
    }

    @Test
    fun `full deck launches for joey only`() {
        options.setFullDeck(true)
        assertTrue("joey keeps the toggle", options.launchFor("joey").fullDeck)
        assertFalse("yugi must not receive it", options.launchFor("yugi").fullDeck)
        assertFalse("kaiba must not receive it", options.launchFor("kaiba").fullDeck)
    }

    @Test
    fun `launch carries the chosen level for the game`() {
        options.setLevel("kaiba", 7)
        val launch = options.launchFor("kaiba")
        assertEquals("kaiba", launch.game)
        assertEquals(7, launch.aiLevel)
        assertFalse(launch.fullDeck)
    }
}

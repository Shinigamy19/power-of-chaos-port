package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Per-game option plumbing: the original Joey "Full Deck" toggle, and the
 * fixed engine level (the user never chooses a difficulty). The storage is
 * a map-backed fake of SharedPreferences so the logic runs on the JVM.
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
    fun `defaults are the fixed level and full deck off`() {
        assertFalse(options.fullDeck())
        assertEquals(GameLaunch("yugi", GameOptions.AI_LEVEL, false), options.launchFor("yugi"))
    }

    @Test
    fun `full deck launches for joey only`() {
        options.setFullDeck(true)
        assertTrue("joey keeps the toggle", options.launchFor("joey").fullDeck)
        assertFalse("yugi must not receive it", options.launchFor("yugi").fullDeck)
        assertFalse("kaiba must not receive it", options.launchFor("kaiba").fullDeck)
    }

    @Test
    fun `every game launches at the same level`() {
        for (game in listOf("yugi", "kaiba", "joey")) {
            assertEquals(GameOptions.AI_LEVEL, options.launchFor(game).aiLevel)
        }
    }
}

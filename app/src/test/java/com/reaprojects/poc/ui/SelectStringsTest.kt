package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class SelectStringsTest {

    @Test
    fun `cycling visits the five languages and comes back`() {
        val seen = generateSequence(SelectStrings.of(null)) { it.next() }.take(6).map { it.code }.toList()
        assertEquals(listOf("es", "en", "fr", "de", "it", "es"), seen)
    }

    @Test
    fun `every language explains the sharing of the three games`() {
        SelectStrings.ALL.forEach { assertEquals(Games.ALL.size, it.sharing.size) }
    }

    @Test
    fun `every language has a sync guide with the build command`() {
        SelectStrings.ALL.forEach { assert(SyncStrings.of(it.code).guide.contains("make_packs.py")) }
    }

    @Test
    fun `unknown codes fall back to Spanish`() {
        assertEquals("es", SelectStrings.of("xx").code)
        assertEquals("de", SelectStrings.of("de").code)
    }
}

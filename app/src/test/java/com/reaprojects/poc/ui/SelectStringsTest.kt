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
    fun `unknown codes fall back to Spanish`() {
        assertEquals("es", SelectStrings.of("xx").code)
        assertEquals("de", SelectStrings.of("de").code)
    }
}

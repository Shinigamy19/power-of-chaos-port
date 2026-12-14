package com.reaprojects.poc.deck

import org.junit.Assert.assertEquals
import org.junit.Test

/** Reglas completas del editor original (reference native_card_limits.gd). */
class CardLimitsRulesTest {

    @Test
    fun `forbidden ids have zero copies`() {
        for (id in CardLimits.FORBIDDEN) assertEquals(0, CardLimits.maxCopiesForGame("yugi", id))
        assertEquals(0, CardLimits.maxCopiesForGame("kaiba", 1902))
    }

    @Test
    fun `native flag lifts the table back to the general cap`() {
        assertEquals(1, CardLimits.maxCopiesForGame("yugi", 1010))
        assertEquals(3, CardLimits.maxCopiesForGame("yugi", 1010, limitFlags = 1))
        assertEquals(1, CardLimits.maxCopiesForGame("yugi", 1010, limitFlags = 2))
    }

    @Test
    fun `joey rules with the native block byte`() {
        assertEquals(1, CardLimits.maxCopiesForGame("joey", 1106))
        assertEquals(0, CardLimits.maxCopiesForGame("joey", 1106, joeyBlockByte = 3))
        assertEquals(1, CardLimits.maxCopiesForGame("joey", 968))
        assertEquals(2, CardLimits.maxCopiesForGame("joey", 1163))
        assertEquals(3, CardLimits.maxCopiesForGame("joey", 1147)) // 1147 solo es 2 fuera de joey
        assertEquals(3, CardLimits.maxCopiesForGame("joey", 999))
    }
}

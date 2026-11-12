package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class DialogTextTest {

    @Test
    fun `the one-tribute prompt is the original's wording`() {
        assertEquals(
            "Para Llamar a este monstruo se requiere 1 Tributo. \u00bfDeseas Llamar?",
            DialogText.tribute(1),
        )
    }

    @Test
    fun `two tributes agree in the plural`() {
        assertEquals(
            "Para Llamar a este monstruo se requieren 2 Tributos. \u00bfDeseas Llamar?",
            DialogText.tribute(2),
        )
    }
}

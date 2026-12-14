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
    fun `the selection prompts are the original's wording`() {
        assertEquals(
            "Selecciona la posici\u00f3n de visualizaci\u00f3n de la carta.",
            DialogText.POSITION,
        )
        assertEquals(
            "Selecciona los 2 monstruos que deseas usar como material de Fusi\u00f3n.",
            DialogText.FUSION_MATERIALS,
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

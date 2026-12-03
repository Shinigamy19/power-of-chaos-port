package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ActivationOptionPresenterTest {
    @Test
    fun `needsOption is true only for 1448 and 962`() {
        assertTrue(ActivationOptionPresenter.needsOption(1448))
        assertTrue(ActivationOptionPresenter.needsOption(962))
        assertFalse(ActivationOptionPresenter.needsOption(1008))
        assertFalse(ActivationOptionPresenter.needsOption(0))
    }

    @Test
    fun `1448 rows offer the six attributes with their engine values`() {
        val rows = ActivationOptionPresenter.rows(1448)
        assertEquals(
            listOf(
                "actopt:1448:1",
                "actopt:1448:2",
                "actopt:1448:3",
                "actopt:1448:4",
                "actopt:1448:5",
                "actopt:1448:6",
            ),
            rows.map { it.id },
        )
        assertEquals(
            listOf("Luz", "Oscuridad", "Agua", "Fuego", "Tierra", "Viento"),
            rows.map { it.label },
        )
        assertTrue(rows.all { it.enabled })
    }

    @Test
    fun `962 rows offer ATK or DEF with their engine values`() {
        val rows = ActivationOptionPresenter.rows(962)
        assertEquals(listOf("actopt:962:1", "actopt:962:2"), rows.map { it.id })
        assertEquals(listOf("ATK +700", "DEF +700"), rows.map { it.label })
        assertTrue(rows.all { it.enabled })
    }

    @Test
    fun `parse returns cardId and option and rejects other ids`() {
        assertEquals(1448 to 3, ActivationOptionPresenter.parse("actopt:1448:3"))
        assertEquals(962 to 1, ActivationOptionPresenter.parse("actopt:962:1"))
        assertNull(ActivationOptionPresenter.parse("actopt:1448"))
        assertNull(ActivationOptionPresenter.parse("coin:2:0"))
        assertNull(ActivationOptionPresenter.parse("actopt:1448:x"))
    }
}
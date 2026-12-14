package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RevealPresenterTest {
    @Test
    fun `the message lists monsters then spells and traps`() {
        assertEquals(
            "Cartas boca abajo del rival: A, B, Trampa X.",
            RevealPresenter.message(listOf("A", "B"), listOf("Trampa X")),
        )
    }

    @Test
    fun `nothing face-down means no message`() {
        assertNull(RevealPresenter.message(emptyList(), emptyList()))
    }
}

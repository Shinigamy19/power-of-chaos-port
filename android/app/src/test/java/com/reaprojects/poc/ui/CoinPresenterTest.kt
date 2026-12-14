package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CoinPresenterTest {
    @Test
    fun `rows offer Heads and Tails for the zone`() {
        val rows = CoinPresenter.rows(2)
        assertEquals(listOf("coin:2:0", "coin:2:1"), rows.map { it.id })
        assertEquals(listOf("Cara", "Cruz"), rows.map { it.label })
    }

    @Test
    fun `parse and choice match the engine call encoding`() {
        assertEquals(3 to 1, CoinPresenter.parse("coin:3:1"))
        assertNull(CoinPresenter.parse("coin:3:2"))
        assertNull(CoinPresenter.parse("resc:3:1"))
        assertEquals(1, CoinPresenter.choice(0))  // Heads
        assertEquals(2, CoinPresenter.choice(1))  // Tails
    }

    @Test
    fun `the message says the face and whether the call was right`() {
        // zone = result + 2 when right: Heads right = 2, Tails wrong = 1.
        assertEquals("Salió Cara. ¡Acertaste!", CoinPresenter.message(listOf(2), hasCall = true))
        assertEquals("Salió Cruz. Fallaste.", CoinPresenter.message(listOf(1), hasCall = true))
        assertEquals("Resultado: Cara, Cruz, Cara", CoinPresenter.message(listOf(0, 1, 0), hasCall = false))
    }
}

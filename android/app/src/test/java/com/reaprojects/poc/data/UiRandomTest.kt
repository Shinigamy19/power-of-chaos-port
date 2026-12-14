package com.reaprojects.poc.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class UiRandomTest {

    /** Secuencia de referencia del `ui_random.gd` original corrido en Godot (seed 12345). */
    @Test
    fun `matches the reference GDScript sequence for seed 12345`() {
        val r = UiRandom(12345)
        val out = List(8) { r.next().toLong() and 0xffffffffL }
        assertEquals(
            listOf(
                3490534064L, 556046109L, 1094189687L, 3331274444L,
                114426109L, 2553628056L, 2859739153L, 3374799294L,
            ),
            out,
        )
    }

    @Test
    fun `is deterministic per seed`() {
        val a = UiRandom(12345)
        val b = UiRandom(12345)
        val c = UiRandom(54321)
        val seqA = List(5) { a.next() }
        assertEquals(seqA, List(5) { b.next() })
        assertNotEquals(seqA, List(5) { c.next() })
    }

    @Test
    fun `auto seeds with 0x1105 when unseeded`() {
        assertEquals(UiRandom(0x1105).next(), UiRandom().next())
    }

    @Test
    fun `drawMod of zero does not consume the generator`() {
        UiRandom.seedShared(7)
        assertEquals(0, UiRandom.drawMod(0))
        val first = UiRandom.draw()
        UiRandom.seedShared(7)
        assertEquals((first % 10).toInt(), UiRandom.drawMod(10))
    }
}

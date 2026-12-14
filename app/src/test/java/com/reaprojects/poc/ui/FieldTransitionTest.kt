package com.reaprojects.poc.ui

import java.util.Random
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FieldTransitionTest {
    @Test
    fun `the yugi band opens, holds and closes`() {
        assertEquals(0, FieldTransition.wipeProgress(0))
        assertEquals(256, FieldTransition.wipeProgress(64))
        assertEquals(256, FieldTransition.wipeProgress(200))
        assertEquals(256, FieldTransition.wipeProgress(320))
        assertEquals(0, FieldTransition.wipeProgress(FieldTransition.END))
        assertEquals(300, FieldTransition.displacement(200))
    }

    @Test
    fun `rows inside the band are clear and the edge fades over 32 rows`() {
        assertEquals(0f, FieldTransition.rowAlpha(300, 100), 0f)
        assertEquals(0f, FieldTransition.rowAlpha(200, 100), 0f)
        assertEquals(31 / 32f, FieldTransition.rowAlpha(300 - 100 - 31, 100), 1e-6f)
        assertEquals(1f, FieldTransition.rowAlpha(0, 100), 0f)
    }

    @Test
    fun `kaiba cells sit on the 5 by 4 grid with the 20 px gap after row two`() {
        assertArrayEquals(intArrayOf(99, 89, 78, 100), FieldTransition.kaibaCell(0))
        assertArrayEquals(intArrayOf(99 + 4 * 78, 89 + 100, 78, 100), FieldTransition.kaibaCell(9))
        assertArrayEquals(intArrayOf(99, 89 + 200 + 20, 78, 100), FieldTransition.kaibaCell(10))
    }

    @Test
    fun `kaiba picks cells only on odd steps and stops at the end`() {
        val cells = FieldTransition.KaibaCells(Random(7))
        cells.advance(8)  // step 1 is odd but 8 * 20 / 384 = 0 draws
        assertTrue(cells.cells.isEmpty())
        cells.advance(100_000)
        assertEquals(FieldTransition.END, cells.counter)
        assertTrue(cells.cells.size in 1..20)
        assertTrue(cells.showsNew(8) && !cells.showsNew(16))
    }

    @Test
    fun `the joey brush grows monotonically and starts at its first segment`() {
        val brush = FieldTransition.JoeyBrush()
        val first = brush.upTo(0).count { it.toInt() != 0 }
        assertTrue(first > 0)
        val all = brush.upTo(35).count { it.toInt() != 0 }
        assertTrue(all > first)
        assertEquals(35, brush.maskIndex(FieldTransition.END))
        assertEquals(0, brush.maskIndex(8))
    }
}

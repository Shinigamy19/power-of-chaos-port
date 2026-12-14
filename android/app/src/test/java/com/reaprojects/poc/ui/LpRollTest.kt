package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class LpRollTest {

    @Test
    fun `falls 100 per tick, then 10, then 1`() {
        assertEquals(1750, LpRoll.remainingAfter(1850, 1))
        assertEquals(50, LpRoll.remainingAfter(1850, 18))
        assertEquals(0, LpRoll.remainingAfter(1850, LpRoll.ticksToFinish(1850)))
        assertEquals(1850, LpRoll.remainingAfter(1850, 0))
    }

    @Test
    fun `small amounts finish and never go below zero`() {
        assertEquals(0, LpRoll.ticksToFinish(0))
        assertEquals(1, LpRoll.ticksToFinish(1))
        assertEquals(0, LpRoll.remainingAfter(30, 999))
    }

    @Test
    fun `1850 takes 23 native ticks`() {
        val ms = LpRoll.durationMs(1850)
        assertEquals(23 * 33L, ms)
    }
}

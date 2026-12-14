package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class TributeFxPresenterTest {
    private var now = 0L
    private var sounds = 0
    private val fx = TributeFxPresenter(clock = { now }, random = Random(1), onSound = { sounds++ })

    private fun ticks(n: Int) {
        now += n * TributeFxPresenter.TICK_MS
        fx.frame()
    }

    @Test
    fun `an unreleased mark parks at 0x80 and shows no glow or stars`() {
        fx.sync(0, listOf(2)) { false }
        ticks(40)
        val mark = fx.frame()!!.single()
        assertTrue(mark.glow.isEmpty())
        assertTrue(mark.stars.isEmpty())
        assertEquals(0x10000, mark.ring.scale)
        assertEquals(0, sounds)
    }

    @Test
    fun `release runs it on, ikenie plays once at 0x88 and the mark dies after 0x180`() {
        fx.sync(0, listOf(2)) { true }
        ticks(20)
        fx.release()
        ticks(1)
        assertEquals(1, sounds)
        assertEquals(1, fx.frame()!!.single().glow.size)
        ticks(40)
        assertNull(fx.frame())
        assertFalse(fx.active)
        assertEquals(1, sounds)
    }

    @Test
    fun `unchosen unreleased marks vanish but released ones stay`() {
        fx.sync(0, listOf(1, 3)) { false }
        fx.sync(0, listOf(1)) { false }
        assertEquals(listOf(1), fx.frame()!!.map { it.zone })
        fx.release()
        fx.sync(0, emptyList()) { false }
        assertNotNull(fx.frame())
    }
}

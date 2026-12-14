package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class ExplosionFxTest {

    @Test
    fun `starts with the turning expl1 alone then adds expl2`() {
        assertEquals(listOf(ExplosionFx.Layer(0, 0.5f, 0f, 181)), ExplosionFx.layers(0))
        assertEquals(listOf(1, 0), ExplosionFx.layers(4).map { it.frame })
    }

    @Test
    fun `ends with expl3 to expl7 and lasts 26 ticks`() {
        assertEquals(listOf(1, 2), ExplosionFx.layers(16).map { it.frame })
        assertEquals(listOf(6), ExplosionFx.layers(23).map { it.frame })
        assertEquals(emptyList<ExplosionFx.Layer>(), ExplosionFx.layers(25))
        assertEquals(emptyList<ExplosionFx.Layer>(), ExplosionFx.layers(ExplosionFx.TICKS))
    }
}

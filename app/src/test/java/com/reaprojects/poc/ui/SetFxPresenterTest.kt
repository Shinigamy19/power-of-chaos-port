package com.reaprojects.poc.ui

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * S15.2/T75: the set flash, decoded from `Yugi_Pc.exe` (L107): 21 ticks of
 * counter += 0x0c, a cosine-scaled flash up to 176 px and eight stars on a
 * 16..47 px ring at 45 degrees apart.
 */
class SetFxPresenterTest {

    private var now = 0L
    private val fixed = Random(1234)
    private fun presenter() = SetFxPresenter({ now }, fixed)

    private fun tick(index: Int) {
        now = index * SetFxPresenter.TICK_MS
    }

    @Test
    fun `nothing is drawn before a set`() {
        assertNull(presenter().frame())
    }

    @Test
    fun `the flash peaks at the cosine maximum and stays under 176 px`() {
        val fx = presenter()
        fx.onSet(side = 0, zone = 2, monster = true)
        // Counter 128 = the cosine maximum (tick 10 gives 132, close).
        tick(10)
        val peak = fx.frame()!!
        assertTrue(peak.flashSize > 150f)
        assertTrue(peak.flashSize <= SetFxPresenter.FLASH_SIZE + 0.01f)
        assertEquals(1f, peak.flashAlpha, 0.05f)
    }

    @Test
    fun `the first and last ticks are almost invisible`() {
        val fx = presenter()
        fx.onSet(side = 0, zone = 0, monster = true)
        tick(0)
        assertTrue(fx.frame()!!.flashAlpha < 0.35f)
        tick(19)
        assertTrue(fx.frame()!!.flashAlpha < 0.35f)
    }

    @Test
    fun `the timeline lasts 21 ticks and then stops`() {
        val fx = presenter()
        fx.onSet(side = 1, zone = 3, monster = false)
        tick(20)
        assertTrue(fx.frame() != null)
        tick(21)
        assertNull(fx.frame())
        assertFalse(fx.active)
    }

    @Test
    fun `eight stars sit on the measured ring, 45 degrees apart`() {
        val fx = presenter()
        fx.onSet(side = 0, zone = 1, monster = true)
        tick(10)
        val stars = fx.frame()!!.stars
        assertEquals(8, stars.size)
        // Every star is on one common radius between 16 and 47 px.
        val radii = stars.map { kotlin.math.sqrt(it.x * it.x + it.y * it.y) }
        val first = radii.first()
        assertTrue("radius must be 16..47: $first", first in 15.9f..47.1f)
        for (r in radii) assertEquals(first, r, 0.01f)
        // 45 degrees apart: the y/x of consecutive stars rotate by pi/4.
        val angles = stars.map { Math.atan2(it.y.toDouble(), it.x.toDouble()) }
        for (i in 1 until angles.size) {
            var delta = angles[i] - angles[i - 1]
            if (delta < 0) delta += 2 * Math.PI
            assertEquals(Math.PI / 4, delta, 1e-4)
        }
    }

    @Test
    fun `the card type selects the monster or spell layer`() {
        val monster = presenter()
        monster.onSet(0, 0, monster = true)
        tick(10)
        assertTrue(monster.frame()!!.monster)
        val spell = presenter()
        spell.onSet(0, 0, monster = false)
        tick(10)
        assertFalse(spell.frame()!!.monster)
    }

    @Test
    fun `an invalid zone is ignored`() {
        val fx = presenter()
        fx.onSet(0, -1, monster = true)
        assertFalse(fx.active)
        assertNull(fx.frame())
    }

    @Test
    fun `dueInMs walks the ticks and ends idle`() {
        val fx = presenter()
        assertNull(fx.dueInMs())
        fx.onSet(0, 0, monster = true)
        now = 10
        assertEquals(SetFxPresenter.TICK_MS - 10, fx.dueInMs())
        now = 21 * SetFxPresenter.TICK_MS
        assertNull(fx.dueInMs())
    }
}

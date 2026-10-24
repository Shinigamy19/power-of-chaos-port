package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * T20: the life counter is the original's own geometry, taken from the
 * game's `duel/life/lifepoint.txt` and confirmed against the 800x600 live
 * capture (100% of the glyph interiors land on the capture's dark pixels).
 *
 * These tests pin the three things the old port got wrong:
 *
 * 1. The digits are ONE GLYPH PER CANISTER, right-aligned on X=222 - not a
 *    single number laid across the whole bird.
 * 2. They sit on the row `lifepoint.txt` declares (Y2P=26 / Y1P=563).
 * 3. The orb liquid is a bottom-anchored level of lp/8000.
 */
class LifeFrameTest {

    private val eps = 0.001f
    private val f = DuelFrame.LifeFrame

    @Test
    fun `digits right-align on the declared X for the opponent row`() {
        val digits = f.digits(7100, f.DIGITS_TOP_OPP)
        assertEquals(4, digits.size)
        // "7100" leaves the first canister EMPTY and fills the last four.
        assertEquals(listOf(1, 2, 3, 4), digits.map { it.index })
        assertEquals(listOf(7, 1, 0, 0), digits.map { it.value })
        // Every glyph tile is 22 wide and the last one ends at X=222.
        assertEquals(222f, f.DIGITS_RIGHT, eps)
        for (d in digits) {
            assertEquals(f.DIGIT_WIDTH, d.rect.width, eps)
            assertEquals(f.DIGIT_HEIGHT, d.rect.height, eps)
            assertEquals(f.DIGITS_TOP_OPP, d.rect.top, eps)
            assertEquals(f.DIGITS_TOP_OPP + f.DIGIT_HEIGHT, d.rect.bottom, eps)
        }
        assertEquals(222f - 22f, digits.last().rect.left, eps)
        assertEquals(222f, digits.last().rect.right, eps)
    }

    @Test
    fun `digits use the bottom row for the player`() {
        val digits = f.digits(1200, f.DIGITS_TOP_ME)
        assertEquals(listOf(1, 2, 0, 0), digits.map { it.value })
        assertEquals(563f, f.DIGITS_TOP_ME, eps)
        for (d in digits) assertEquals(f.DIGITS_TOP_ME, d.rect.top, eps)
    }

    @Test
    fun `four digits always leave canister zero empty`() {
        // The original's canisters and the strip are both 5 slots wide.
        assertEquals(112f, f.DIGITS_LEFT, eps)
        assertTrue(f.digits(8000, f.DIGITS_TOP_OPP).none { it.index == 0 })
        assertTrue(f.digits(999, f.DIGITS_TOP_OPP).none { it.index < 2 })
    }

    @Test
    fun `five digit totals fill every canister`() {
        val digits = f.digits(8000, f.DIGITS_TOP_OPP)
        assertEquals(4, digits.size) // 8000 is still 4 digits
        val full = f.digits(12345, f.DIGITS_TOP_OPP)
        assertEquals(5, full.size)
        assertEquals(listOf(0, 1, 2, 3, 4), full.map { it.index })
        assertEquals(112f, full.first().rect.left, eps)
    }

    @Test
    fun `canister rects are contiguous and end on X`() {
        var left = f.DIGITS_LEFT
        for (i in 0 until 5) {
            val r = f.canisterRect(i, f.DIGITS_TOP_OPP)
            assertEquals(left, r.left, eps)
            assertEquals(left + 22f, r.right, eps)
            left = r.right
        }
        assertEquals(f.DIGITS_RIGHT, left, eps)
    }

    @Test
    fun `digitsRect spans the whole strip`() {
        val r = f.digitsRect(f.DIGITS_TOP_ME)
        assertEquals(f.DIGITS_LEFT, r.left, eps)
        assertEquals(f.DIGITS_RIGHT, r.right, eps)
        assertEquals(f.DIGITS_TOP_ME, r.top, eps)
        assertEquals(f.DIGITS_TOP_ME + f.DIGIT_HEIGHT, r.bottom, eps)
    }

    @Test
    fun `liquid level is a bottom-anchored fraction of the base`() {
        assertEquals(1f, f.liquidFraction(f.MAX_LP), eps)
        assertEquals(0.8875f, f.liquidFraction(7100), eps)
        assertEquals(0.15f, f.liquidFraction(1200), eps)
        assertEquals(0f, f.liquidFraction(0), eps)
        // Negative life (rules allow attacking below zero) reads empty.
        assertEquals(0f, f.liquidFraction(-500), eps)
        // Above the base clamps full instead of overflowing the orb.
        assertEquals(1f, f.liquidFraction(12000), eps)
    }

    @Test
    fun `crystal slots match the lifepoint txt placement`() {
        // LP_CRYSTAL.yga 028 013 549 -> (X, Y2P, Y1P), art is 48x43.
        assertEquals(28f, f.CRYSTAL_OPP.left, eps)
        assertEquals(13f, f.CRYSTAL_OPP.top, eps)
        assertEquals(76f, f.CRYSTAL_OPP.right, eps)
        assertEquals(56f, f.CRYSTAL_OPP.bottom, eps)
        assertEquals(549f, f.CRYSTAL_ME.top, eps)
        assertEquals(592f, f.CRYSTAL_ME.bottom, eps)
        // Both life widgets share one X: the bird sits left of the canisters.
        assertTrue(f.CRYSTAL_OPP.right < f.DIGITS_LEFT)
    }
}

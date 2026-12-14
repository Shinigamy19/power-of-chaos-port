package com.reaprojects.poc.ui

import com.reaprojects.poc.engine.FusionMaterial
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * S21.6 (L101): the manual material step of the fusion flow. The recorded
 * original picks the RESULT first and then the 2 materials by tapping them
 * (one on the field, one in the hand); these tests pin the pick rules the
 * duel screen relies on.
 */
class FusionSelectionPresenterTest {

    private val handOne = FusionMaterial(fromField = false, index = 1)
    private val handTwo = FusionMaterial(fromField = false, index = 2)
    private val fieldZero = FusionMaterial(fromField = true, index = 0)

    @Test
    fun `starts pre-filled with the engine suggestion`() {
        val selection = FusionSelectionPresenter(408, 2, listOf(handOne, fieldZero))
        assertEquals(2, selection.count)
        assertTrue(selection.ready)
        assertEquals(listOf(handOne, fieldZero), selection.materials)
        // Flat [src, index, ...] payload the engine expects.
        assertEquals(listOf(0, 1, 1, 0), selection.refs().toList())
    }

    @Test
    fun `starts empty and not ready without a suggestion`() {
        val selection = FusionSelectionPresenter(408, 2)
        assertEquals(0, selection.count)
        assertFalse(selection.ready)
        assertTrue(selection.refs().isEmpty())
        assertTrue(selection.hint().contains("(0/2)"))
    }

    @Test
    fun `toggling a card adds it and toggling again removes it`() {
        val one = FusionSelectionPresenter(408, 2).toggle(handOne)
        assertEquals(listOf(handOne), one.materials)
        assertFalse(one.ready)
        val back = one.toggle(handOne)
        assertEquals(0, back.count)
    }

    @Test
    fun `never accepts more materials than the recipe needs`() {
        val two = FusionSelectionPresenter(408, 2).toggle(handOne).toggle(handTwo)
        assertTrue(two.ready)
        val three = two.toggle(fieldZero)
        assertEquals(2, three.count)
        assertEquals(listOf(handOne, handTwo), three.materials)
    }

    @Test
    fun `the same physical card is a toggle, not a duplicate`() {
        // Hand slot 1 and field zone 1 are DIFFERENT cards; the same source
        // and index twice is the same card and must never be counted twice.
        val same = FusionSelectionPresenter(408, 3).toggle(handOne).toggle(handOne)
        assertEquals(0, same.count)
        val mixed = FusionSelectionPresenter(408, 2).toggle(handOne).toggle(fieldZero)
        assertTrue(mixed.ready)
        assertEquals(listOf(handOne, fieldZero), mixed.materials)
    }

    @Test
    fun `a negative index or an empty recipe is ignored`() {
        val negative = FusionSelectionPresenter(408, 2).toggle(FusionMaterial(false, -1))
        assertEquals(0, negative.count)
        val noMaterials = FusionSelectionPresenter(408, 0).toggle(handOne)
        assertEquals(0, noMaterials.count)
        assertFalse(noMaterials.ready)
    }

    @Test
    fun `hint counts the picks against the recipe`() {
        val selection = FusionSelectionPresenter(408, 2).toggle(handOne)
        assertTrue(selection.hint().contains("(1/2)"))
        assertTrue("the hint must say where to tap", selection.hint().contains("mano"))
    }
}

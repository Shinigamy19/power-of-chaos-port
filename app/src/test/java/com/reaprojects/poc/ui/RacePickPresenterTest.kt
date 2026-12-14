package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RacePickPresenterTest {
    @Test
    fun `only the two tribe traps ask for a type`() {
        assertTrue(RacePickPresenter.needsRace(1145))
        assertTrue(RacePickPresenter.needsRace(1146))
        assertFalse(RacePickPresenter.needsRace(1244))
    }

    @Test
    fun `the pages cover the twenty types once and wrap around`() {
        val races = (0 until RacePickPresenter.pageCount()).flatMap { page ->
            RacePickPresenter.rows(3, page).mapNotNull { RacePickPresenter.parse(it.id)?.second }
        }
        assertEquals((1..20).toList(), races)
        val last = RacePickPresenter.rows(3, RacePickPresenter.pageCount() - 1).last()
        assertEquals(3 to 0, RacePickPresenter.parsePage(last.id))
    }

    @Test
    fun `a row id of another action is not a type`() {
        assertNull(RacePickPresenter.parse("actopt:1448:2"))
        assertNull(RacePickPresenter.parsePage("actrace:3:1"))
    }
}

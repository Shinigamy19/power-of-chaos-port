package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RitualPickPresenterTest {
    private val candidates = listOf(
        RitualPickPresenter.Candidate(true, 0, 4, "Field A"),
        RitualPickPresenter.Candidate(false, 2, 3, "Hand B"),
        RitualPickPresenter.Candidate(false, 4, 5, "Hand C"),
    )

    @Test
    fun rowsHideThePickedOnesAndShowLevelAndPlace() {
        val rows = RitualPickPresenter.rows(candidates, setOf(false to 2))
        assertEquals(listOf("rit:0:0", "rit:1:4"), rows.map { it.id })
        assertEquals(listOf("Field A (Nv 4, campo)", "Hand C (Nv 5, mano)"), rows.map { it.label })
    }

    @Test
    fun parseReadsTheRowIdAndRejectsOthers() {
        assertEquals(true to 3, RitualPickPresenter.parse("rit:0:3"))
        assertEquals(false to 1, RitualPickPresenter.parse("rit:1:1"))
        assertNull(RitualPickPresenter.parse("rit:2:1"))
        assertNull(RitualPickPresenter.parse("flip:0:1"))
    }

    @Test
    fun totalAddsTheLevelsAndChoiceEncodesTheEnginesMask() {
        val picked = setOf(true to 0, false to 2)
        assertEquals(7, RitualPickPresenter.total(candidates, picked))
        // bit 0 (field zone 0) + bit 5 + 2 (hand card 2) = 1 + 128 -> choice 1 + 129.
        assertEquals(1 + (1 shl 0) + (1 shl 7), RitualPickPresenter.choice(picked))
    }
}

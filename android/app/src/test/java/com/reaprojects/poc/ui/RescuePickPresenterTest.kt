package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RescuePickPresenterTest {
    @Test
    fun rowsListEveryDestroyedMonsterInOrder() {
        val rows = RescuePickPresenter.rows(2, listOf(10, 20)) { "card$it" }
        assertEquals(listOf("resc:2:0", "resc:2:1"), rows.map { it.id })
        assertEquals(listOf("card10", "card20"), rows.map { it.label })
    }

    @Test
    fun parseAndChoiceMatchTheEnginesEncoding() {
        assertEquals(3 to 1, RescuePickPresenter.parse("resc:3:1"))
        assertNull(RescuePickPresenter.parse("rit:0:1"))
        assertNull(RescuePickPresenter.parse("resc:x:1"))
        assertEquals(1, RescuePickPresenter.choice(0))
        assertEquals(3, RescuePickPresenter.choice(2))
    }
}

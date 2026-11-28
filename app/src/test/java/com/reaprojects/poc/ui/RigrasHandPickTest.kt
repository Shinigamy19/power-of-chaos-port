package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** D12: the Rigras Leever face-down hand chooser uses the Jammer discard shape. */
class RigrasHandPickTest {

    @Test
    fun `the chosen hand index uses the one-based Jammer discard encoding`() {
        assertEquals(1, DuelActivity.rigrasHandChoice(0))
        assertEquals(3, DuelActivity.rigrasHandChoice(2))
        assertEquals(6, DuelActivity.rigrasHandChoice(5))
    }

    @Test
    fun `a popup row id round-trips the victim hand index`() {
        for (index in 0..5) {
            val id = "${DuelActivity.RIGRAS_HAND_PICK_PREFIX}$index"
            assertEquals(index, id.substringAfter(DuelActivity.RIGRAS_HAND_PICK_PREFIX).toInt())
        }
    }
}

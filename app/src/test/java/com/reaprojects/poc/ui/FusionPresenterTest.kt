package com.reaprojects.poc.ui

import com.reaprojects.poc.engine.FusionOption
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * S21.2: the Polymerization entry point and the fusion chooser. Pure data, so
 * the JVM tests pin every label and the payload round-trip that the duel
 * screen relies on.
 */
class FusionPresenterTest {

    private val metalDragon = FusionOption(408, listOf(1, 2))

    private val names = mapOf(
        408 to "Metal Dragon",
        556 to "Steel Ogre Grotto #1",
        560 to "Lesser Dragon",
    )

    @Test
    fun `polymerization offers Fusionar instead of Activar`() {
        val items = FusionPresenter.forPolymerization(listOf(metalDragon), canSet = true)
        val labels = items.map { it.label }
        assertEquals(listOf("Fusionar", "Set"), labels)
        // Card 1003 has no effect entry, so "Activar" can only answer
        // NoEffect - it must not be offered at all.
        assertFalse(items.any { it.id == PopupPresenter.ACTION_ACTIVATE })
        assertEquals(items[0].id, FusionPresenter.ACTION_FUSION)
    }

    @Test
    fun `Fusionar is disabled when the engine reports no legal fusion`() {
        val items = FusionPresenter.forPolymerization(emptyList(), canSet = true)
        assertFalse(items.first { it.id == FusionPresenter.ACTION_FUSION }.enabled)
    }

    @Test
    fun `Set keeps the hand popup's own rule`() {
        val items = FusionPresenter.forPolymerization(listOf(metalDragon), canSet = false)
        assertFalse(items.first { it.id == PopupPresenter.ACTION_SET_ST }.enabled)
        assertTrue(items.first { it.id == FusionPresenter.ACTION_FUSION }.enabled)
    }

    @Test
    fun `one chooser row per option labelled with the result name`() {
        val rows = FusionPresenter.items(
            listOf(metalDragon, FusionOption(379, listOf(4, 6, 7))),
        ) { names[it] ?: "#$it" }
        assertEquals(
            listOf("Fusionar: Metal Dragon", "Fusionar: #379"),
            rows.map { it.label },
        )
        assertTrue(rows.all { it.enabled })
    }

    @Test
    fun `a chooser row round-trips into the engine payload`() {
        val row = FusionPresenter.items(listOf(metalDragon)) { names[it] ?: "#$it" }.single()
        val parsed = FusionPresenter.parseRow(row.id)
        assertTrue(parsed != null)
        assertEquals(408, parsed!!.first)
        assertEquals(listOf(1, 2), parsed.second.toList())
    }

    @Test
    fun `a three-material row round-trips too`() {
        val id = FusionPresenter.rowId(FusionOption(379, listOf(4, 6, 7)))
        val parsed = FusionPresenter.parseRow(id)
        assertEquals(379, parsed!!.first)
        assertEquals(listOf(4, 6, 7), parsed.second.toList())
    }

    @Test
    fun `foreign and malformed ids are rejected instead of guessed`() {
        // Every other popup id reaches onPopupAction too, so a permissive
        // parser would turn "summon" into a fusion with garbage indices.
        assertNull(FusionPresenter.parseRow(PopupPresenter.ACTION_SUMMON))
        assertNull(FusionPresenter.parseRow("${FusionPresenter.ROW_PREFIX}408"))
        assertNull(FusionPresenter.parseRow("${FusionPresenter.ROW_PREFIX}408:"))
        assertNull(FusionPresenter.parseRow("${FusionPresenter.ROW_PREFIX}408:1"))
        assertNull(FusionPresenter.parseRow("${FusionPresenter.ROW_PREFIX}408:1,2,3,4"))
        assertNull(FusionPresenter.parseRow("${FusionPresenter.ROW_PREFIX}x:1,2"))
        assertNull(FusionPresenter.parseRow("${FusionPresenter.ROW_PREFIX}408:1,y"))
        assertNull(FusionPresenter.parseRow("${FusionPresenter.ROW_PREFIX}408:-1,2"))
    }
}

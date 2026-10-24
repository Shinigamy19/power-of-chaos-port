package com.reaprojects.poc.ui

import com.reaprojects.poc.data.CatalogCard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * T11c/S11.3 + S11.7: the left detail panel shows the inspected card
 * with its SPANISH name and description (catalog `name`/`description`,
 * decoded from card_descspa.bin in T11a/L27) and the ATK/DEF strip for
 * monsters - everything at the original panel coordinates.
 */
class DetailPresenterTest {

    private val monster = CatalogCard(
        id = 1234, name = "Espadas de la luz reveladora", attribute = "Light", level = 4,
        typeCode = "Monster", subType = "Effect", atk = 4000, def = 1100,
        description = "Contando desde el turno de tu adversario, ninguno de los monstruos puede atacar.",
    )
    private val spell = CatalogCard(
        id = 1010, name = "Greedy", attribute = "Spell", level = 0,
        typeCode = "Spell", subType = "Spell", atk = 0, def = 0,
        description = "Roba 2 cartas.",
    )
    private val trap = CatalogCard(
        id = 1002, name = "Hoyo de trampa", attribute = "Trap", level = 0,
        typeCode = "Trap", subType = "Trap", atk = 0, def = 0,
        description = "Destruye al monstruo invocado.",
    )

    @Test
    fun `monster shows Spanish name, description and the ATK-DEF strip`() {
        val content = DetailPresenter.present(monster)
        assertTrue(content.show)
        assertEquals("Espadas de la luz reveladora", content.name)
        assertTrue(content.description.startsWith("Contando desde el turno"))
        assertEquals("ATAQUE 4000 DEFENSA 1100", content.statsLine)
    }

    @Test
    fun `spell shows description without an ATK-DEF strip`() {
        val content = DetailPresenter.present(spell)
        assertEquals("Greedy", content.name)
        assertEquals("Roba 2 cartas.", content.description)
        assertNull(content.statsLine)
    }

    @Test
    fun `trap shows description without an ATK-DEF strip`() {
        assertNull(DetailPresenter.present(trap).statsLine)
    }

    @Test
    fun `no selection keeps the panel empty like the original`() {
        val content = DetailPresenter.present(null)
        assertFalse(content.show)
        assertEquals("", content.name)
        assertEquals("", content.description)
        assertNull(content.statsLine)
    }
}

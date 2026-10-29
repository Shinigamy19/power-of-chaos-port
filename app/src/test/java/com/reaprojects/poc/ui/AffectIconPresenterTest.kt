package com.reaprojects.poc.ui

import com.reaprojects.poc.engine.CanAct
import com.reaprojects.poc.engine.DuelState
import com.reaprojects.poc.engine.SetCard
import com.reaprojects.poc.engine.WindowInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * S15.6/T77: the affect icons. The subtype comes from the catalog (T76) and
 * the pulse is the same 512-entry cosine the original's affect renderer
 * uses (L107); the icons are drawn every frame, not as a one-shot animation.
 */
class AffectIconPresenterTest {

    private fun state(st: List<List<SetCard?>>) = DuelState(
        phase = "main1",
        current = 0,
        over = false,
        winner = -1,
        lp = listOf(8000, 8000),
        deck = listOf(30, 30),
        hand = listOf(emptyList(), emptyList()),
        mon = listOf(List(5) { null }, List(5) { null }),
        st = st,
        gy = listOf(emptyList(), emptyList()),
        window = WindowInfo.CLOSED,
        canAct = CanAct.NONE,
    )

    private fun row(vararg cards: SetCard?): List<SetCard?> = List(5) { cards.getOrNull(it) }

    @Test
    fun `equip continuous and field map to their icons`() {
        val marks = AffectIconPresenter().marks(
            state(
                listOf(
                    row(SetCard(1, down = false), SetCard(2, down = false), SetCard(3, down = false)),
                    List(5) { null },
                ),
            ),
        ) { id ->
            when (id) {
                1 -> "Equip"
                2 -> "Continuous"
                3 -> "Field"
                else -> ""
            }
        }
        assertEquals(
            listOf(
                AffectIconPresenter.Mark(0, 0, AffectIconPresenter.Icon.EQUIP),
                AffectIconPresenter.Mark(0, 1, AffectIconPresenter.Icon.CONTINUOUS),
                AffectIconPresenter.Mark(0, 2, AffectIconPresenter.Icon.FIELD),
            ),
            marks,
        )
    }

    @Test
    fun `face-down cards and plain spells carry no icon`() {
        val marks = AffectIconPresenter().marks(
            state(
                listOf(
                    row(SetCard(1, down = true), SetCard(2, down = false)),
                    List(5) { null },
                ),
            ),
        ) { id -> if (id == 1) "Equip" else "Normal" }
        assertTrue(marks.isEmpty())
    }

    @Test
    fun `the rival row is reported with its own side`() {
        val marks = AffectIconPresenter().marks(
            state(listOf(List(5) { null }, row(null, SetCard(9, down = false)))),
        ) { "Continuous" }
        assertEquals(listOf(AffectIconPresenter.Mark(1, 1, AffectIconPresenter.Icon.CONTINUOUS)), marks)
    }

    @Test
    fun `an unknown subtype is ignored instead of guessed`() {
        val marks = AffectIconPresenter().marks(
            state(listOf(row(SetCard(5, down = false)), List(5) { null })),
        ) { "" }
        assertTrue(marks.isEmpty())
    }

    @Test
    fun `the pulse stays inside the measured 0 to 7 over 8 range`() {
        var now = 0L
        val presenter = AffectIconPresenter { now }
        var max = 0f
        var min = 1f
        // One full 64-frame cycle at 30 fps.
        for (frame in 0 until 64) {
            now = frame * AffectIconPresenter.FRAME_MS
            val alpha = presenter.alpha()
            assertTrue("alpha in range: $alpha", alpha in 0f..0.875f + 0.0001f)
            max = maxOf(max, alpha)
            min = minOf(min, alpha)
        }
        assertEquals(0.875f, max, 0.001f)
        assertEquals(0f, min, 0.001f)
    }
}

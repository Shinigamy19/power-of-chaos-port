package com.reaprojects.poc.ui

import com.reaprojects.poc.audio.PocEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * T11f/S11.3: summon/attack cut-in overlays.
 *
 * The presenter maps the EXISTING [PocEvent]s (StateDiffDetector output,
 * reused via its public API - no second detector) onto one overlay slot:
 *
 * - summon -> bust from `chrome/<c>/bust_up/shoukan|summon/` (per-game
 *   inventory evidence, see [CutInArt]) + the summoned card in the
 *   detail panel (`detailCardId`),
 * - damage/direct -> `bust_up/reaction/` bust + the amount as a red
 *   floating number,
 * - duel won -> `bust_up/win/` art,
 * - ONE cut-in at a time, rate-limited to at most one bust per 1.2 s
 *   with overflow coalesced to the LATEST event (tested below),
 * - a Damage arriving while a summon bust is active shows the number
 *   but KEEPS the summon bust (summon > reaction, documented rule).
 */
class CutInPresenterTest {

    private var now = 0L

    private fun presenter(game: String) = CutInPresenter(game, clock = { now })

    // ------------------------------------------------------ summon mapping

    @Test
    fun `player summon maps to the yugi shoukan bust and the detail slot`() {
        val p = presenter("yugi")
        val model = p.onEvent(PocEvent.MonsterSummoned(0, 42))
        assertNotNull(model)
        assertEquals("bust_up/shoukan/shoukan_1s", model!!.artPath)
        assertNull(model.text)
        assertEquals(1400L, model.durationMs)
        assertEquals(42, model.detailCardId)
        assertEquals(42, p.detailCardId)
    }

    @Test
    fun `opponent summon uses the same generic bust - no per-side shoukan art exists`() {
        // Inventory evidence: yugi's shoukan/ ships ONE bust per language
        // (shoukan_1e/f/g/i/s.png, 694x247); there is no _1/_2 side split,
        // so both seats show the generic bust (documented inference).
        val model = presenter("yugi").onEvent(PocEvent.MonsterSummoned(1, 7))
        assertEquals("bust_up/shoukan/shoukan_1s", model!!.artPath)
        assertEquals(7, model.detailCardId)
    }

    @Test
    fun `joey summon maps to the shared JOEY bust layer`() {
        // summon.txt AND summon2.txt both reference summon/reaction11.bmp
        // ("JOEY") as the character layer of every special-summon scene -
        // the only generic (non card-specific) summon bust joey ships.
        val model = presenter("joey").onEvent(PocEvent.MonsterSummoned(0, 9))
        assertEquals("bust_up/summon/reaction11", model!!.artPath)
        assertEquals(9, model.detailCardId)
    }

    @Test
    fun `kaiba summon skips the bust but still presents the card - no crash`() {
        // kaiba's summon.txt maps EVERY layer to null.bmp (the original
        // shows no generic summon cut-in; only per-card blueeyes/ art
        // exists) -> documented fallback: artPath null, card in the panel.
        val p = presenter("kaiba")
        val model = p.onEvent(PocEvent.MonsterSummoned(1, 74677446))
        assertNotNull(model)
        assertNull(model!!.artPath)
        assertNull(model.text)
        assertEquals(74677446, model.detailCardId)
        assertEquals(74677446, p.detailCardId)
    }

    // ------------------------------------------------------ damage mapping

    @Test
    fun `player damage shows the d-series reaction bust with the amount`() {
        val model = presenter("yugi").onEvent(PocEvent.Damage(0, 1450, direct = false))
        assertEquals("bust_up/reaction/yugi_d1_1", model!!.artPath)
        assertEquals("1450", model.text)
        assertEquals(900L, model.durationMs)
        assertNull(model.detailCardId)
    }

    @Test
    fun `direct attack shows the same reaction bust and number`() {
        val model = presenter("yugi").onEvent(PocEvent.Damage(0, 800, direct = true))
        assertEquals("bust_up/reaction/yugi_d1_1", model!!.artPath)
        assertEquals("800", model.text)
    }

    @Test
    fun `opponent damage uses the opponent reaction variant per game`() {
        assertEquals(
            "bust_up/reaction/yugi_o1_1",
            presenter("yugi").onEvent(PocEvent.Damage(1, 500, direct = false))!!.artPath,
        )
        assertEquals(
            "bust_up/reaction/reaction01_1",
            presenter("kaiba").onEvent(PocEvent.Damage(0, 500, direct = false))!!.artPath,
        )
        assertEquals(
            "bust_up/reaction/reaction02_1",
            presenter("kaiba").onEvent(PocEvent.Damage(1, 500, direct = false))!!.artPath,
        )
        assertEquals(
            "bust_up/reaction/reaction01",
            presenter("joey").onEvent(PocEvent.Damage(0, 500, direct = false))!!.artPath,
        )
        assertEquals(
            "bust_up/reaction/reaction02",
            presenter("joey").onEvent(PocEvent.Damage(1, 500, direct = false))!!.artPath,
        )
    }

    // ---------------------------------------------------------- win mapping

    @Test
    fun `duel won maps to the win and lose scene art of each game`() {
        assertEquals(
            "bust_up/win/win03s",
            presenter("yugi").onEvent(PocEvent.DuelWon(0))!!.artPath,
        )
        assertEquals(
            "bust_up/win/lose03s",
            presenter("yugi").onEvent(PocEvent.DuelWon(1))!!.artPath,
        )
        assertEquals(
            "bust_up/win/win03s",
            presenter("kaiba").onEvent(PocEvent.DuelWon(0))!!.artPath,
        )
        assertEquals(
            "bust_up/win/lose03s",
            presenter("kaiba").onEvent(PocEvent.DuelWon(1))!!.artPath,
        )
        // joey's win.txt/lose.txt scenes: reaction09 (kachi/win) and
        // reaction14 (make/lose) are the JOEY bust layers.
        assertEquals(
            "bust_up/win/reaction09",
            presenter("joey").onEvent(PocEvent.DuelWon(0))!!.artPath,
        )
        assertEquals(
            "bust_up/win/reaction14",
            presenter("joey").onEvent(PocEvent.DuelWon(1))!!.artPath,
        )
        val win = presenter("yugi").onEvent(PocEvent.DuelWon(0))
        assertEquals(1600L, win!!.durationMs)
    }

    // --------------------------------------------------------- rate limiting

    @Test
    fun `a burst of five damages in one batch shows exactly one - the latest`() {
        val p = presenter("yugi")
        val models = mutableListOf<CutInPresenter.CutInModel>()
        val burst = listOf(
            PocEvent.Damage(0, 100, direct = false),
            PocEvent.Damage(1, 200, direct = false),
            PocEvent.Damage(0, 300, direct = false),
            PocEvent.Damage(1, 400, direct = false),
            PocEvent.Damage(0, 500, direct = false),
        )
        p.onEvents(burst)?.let { models += it }
        assertEquals(1, models.size)
        assertEquals("500", models[0].text)
    }

    @Test
    fun `five sequential damages show at most one now and keep only the latest`() {
        val p = presenter("yugi")
        val shown = mutableListOf<CutInPresenter.CutInModel>()
        for ((i, amount) in listOf(100, 200, 300, 400, 500).withIndex()) {
            now = i * 100L
            p.onEvent(PocEvent.Damage(0, amount, direct = false))?.let { shown += it }
        }
        // At most one cut-in shown during the burst itself...
        assertEquals(1, shown.size)
        assertEquals("100", shown[0].text)
        // ...intermediates dropped, LATEST kept for the next free slot.
        assertEquals(800L, p.pendingDueInMs())
        now = 1200L
        val flushed = p.tick()
        assertNotNull(flushed)
        assertEquals("500", flushed!!.text)
        assertNull(p.tick())  // nothing else pending
    }

    @Test
    fun `a new bust inside the rate window is dropped and flushed on tick`() {
        val p = presenter("yugi")
        now = 0L
        assertNotNull(p.onEvent(PocEvent.Damage(0, 100, direct = false)))
        now = 500L
        assertNull(p.onEvent(PocEvent.MonsterSummoned(0, 42)))  // too soon
        now = 1200L
        val flushed = p.tick()
        assertEquals("bust_up/shoukan/shoukan_1s", flushed!!.artPath)
        assertEquals(42, flushed.detailCardId)
    }

    @Test
    fun `a new bust after the window replaces the current cut-in immediately`() {
        val p = presenter("yugi")
        now = 0L
        assertNotNull(p.onEvent(PocEvent.Damage(0, 100, direct = false)))
        now = 1300L
        val summon = p.onEvent(PocEvent.MonsterSummoned(0, 42))
        assertNotNull(summon)
        assertEquals("bust_up/shoukan/shoukan_1s", summon!!.artPath)
    }

    // -------------------------------------------- priority: summon > reaction

    @Test
    fun `damage during an active summon shows only the number and keeps the bust`() {
        val p = presenter("yugi")
        now = 0L
        val summon = p.onEvent(PocEvent.MonsterSummoned(0, 42))!!
        now = 400L
        val damage = p.onEvent(PocEvent.Damage(1, 800, direct = true))
        assertNotNull(damage)
        // Same bust path (no reaction swap) + remaining duration + the
        // summoned card still presented - and NOT rate-limited (the bust
        // does not change, so the 1.2 s art-churn window does not apply).
        assertEquals(summon.artPath, damage!!.artPath)
        assertEquals("800", damage.text)
        assertEquals(1000L, damage.durationMs)
        assertEquals(42, damage.detailCardId)
        assertEquals(42, p.detailCardId)
    }

    @Test
    fun `a later reaction bust clears the summon card from the detail slot`() {
        val p = presenter("yugi")
        now = 0L
        assertEquals(42, p.onEvent(PocEvent.MonsterSummoned(0, 42))!!.detailCardId)
        now = 2000L
        val reaction = p.onEvent(PocEvent.Damage(0, 300, direct = false))
        assertNull(reaction!!.detailCardId)
        assertNull(p.detailCardId)  // the current cut-in presents no card
    }

    @Test
    fun `summon and damage in one batch combine bust and number`() {
        val p = presenter("yugi")
        val model = p.onEvents(
            listOf(
                PocEvent.MonsterSummoned(0, 42),
                PocEvent.Damage(1, 700, direct = true),
            ),
        )
        assertEquals("bust_up/shoukan/shoukan_1s", model!!.artPath)
        assertEquals("700", model.text)
        assertEquals(42, model.detailCardId)
    }

    // -------------------------------------------------- unmapped / no crash

    @Test
    fun `non-cut-in events produce no action`() {
        val p = presenter("yugi")
        assertNull(p.onEvent(PocEvent.TurnChanged(1)))
        assertNull(p.onEvent(PocEvent.PhaseChanged("battle")))
        assertNull(p.onEvent(PocEvent.MonsterDestroyed(0, 42)))
        assertNull(p.onEvent(PocEvent.WindowOpen(0, "trap")))
        assertNull(p.onEvent(PocEvent.SpellActivated(0, 42)))
    }

    @Test
    fun `unknown game still shows the number and never crashes`() {
        val p = presenter("other")
        val damage = p.onEvent(PocEvent.Damage(0, 999, direct = false))
        assertNotNull(damage)
        assertNull(damage!!.artPath)  // view handles the missing art
        assertEquals("999", damage.text)
        assertEquals(900L, damage.durationMs)
        // Nothing presentable at all (win without art) -> no action.
        assertNull(p.onEvent(PocEvent.DuelWon(0)))
    }
}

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

    @Test
    fun `cut-in lifetime comes from the shipped voice WAV (EXE voiceMs 33)`() {
        // yugi_48.wav = 1353.9ms -> 41 ticks -> 1353ms (not 1500).
        assertEquals(1353L, CutInDurations.forVoice("yugi_48"))
        assertEquals(1056L, CutInDurations.forVoice("yugi_33")) // 32-tick floor
        assertNull(CutInDurations.forVoice("unknown_voice"))
    }

    private var now = 0L

    /**
     * Mapping tests below predate T44 and pin WHICH art each event
     * maps to; the rival-only gate (new in T44) gets its own tests at
     * the bottom with the production default.
     */
    private fun presenter(game: String) =
        CutInPresenter(game, clock = { now }).apply { suppressHumanInitiated = false }

    // ------------------------------------------------------ summon mapping

    @Test
    fun `player summon maps to the yugi shoukan scene at the summon txt coords`() {
        // T33 (S13.2): summon.txt composition evidence - shoukan_0# band
        // @(0,206), shoukan_o1# body @(56,42), shoukan_1s "¡¡Convocar!!"
        // text @(53,246), o2/o3 eyes @(120,198), o4/o5 mouth @(160,248),
        // 6a1/6a2 sparkle @(354,30). shoukan_1s is the TEXT layer, not a
        // bust (the pre-T33 port slid it in as one - parity bug fixed).
        val p = presenter("yugi")
        val model = p.onEvent(PocEvent.MonsterSummoned(0, 42))
        assertNotNull(model)
        assertEquals("bust_up/shoukan/shoukan_o1#", model!!.artPath)
        assertNull(model.text)
        assertEquals(1400L, model.durationMs)
        assertEquals(42, model.detailCardId)
        assertEquals(42, p.detailCardId)

        val scene = model.scene
        assertNotNull("yugi summon ships a layered scene", scene)
        assertEquals(6, scene!!.layers.size)
        val byPath = scene.layers.associateBy { it.artPath }
        val band = byPath.getValue("bust_up/shoukan/shoukan_0#")
        assertEquals(0, band.x); assertEquals(206, band.y)
        assertEquals(CutInLayer.Key.PLAIN, band.keyed)
        val body = byPath.getValue("bust_up/shoukan/shoukan_o1#")
        assertEquals(56, body.x); assertEquals(42, body.y)
        assertEquals(CutInLayer.Key.GREEN, body.keyed)
        val text = byPath.getValue("bust_up/shoukan/shoukan_1s")
        assertEquals(53, text.x); assertEquals(246, text.y)
        val eyes = byPath.getValue("bust_up/shoukan/shoukan_o2")
        assertEquals(120, eyes.x); assertEquals(198, eyes.y)
        assertEquals("bust_up/shoukan/shoukan_o3", eyes.altPath)
        val mouth = byPath.getValue("bust_up/shoukan/shoukan_o4")
        assertEquals(160, mouth.x); assertEquals(248, mouth.y)
        val speech = byPath.getValue("bust_up/shoukan/shoukan_6a1#s")
        assertEquals(354, speech.x); assertEquals(30, speech.y)
        // T118: 6a1..6b2 are five separate speech lines (summon.txt tags
        // each one セリフ), not a blink pair, so the bubble is static.
        assertNull(speech.altPath)
    }

    // ------------------------------------------- summon speech line (T118)

    private fun speechOf(model: CutInPresenter.CutInModel?): CutInLayer =
        model!!.scene!!.layers.single { it.artPath.startsWith("bust_up/shoukan/shoukan_6") }

    @Test
    fun `normal summons cycle the three generic speech lines one per summon`() {
        val p = presenter("yugi")
        val lines = (0 until 4).map {
            now += 10_000L
            speechOf(p.onEvent(PocEvent.MonsterSummoned(1, 42))).artPath
        }
        assertEquals(
            listOf(
                "bust_up/shoukan/shoukan_6a1#s",
                "bust_up/shoukan/shoukan_6a2#s",
                "bust_up/shoukan/shoukan_6a3#s",
                "bust_up/shoukan/shoukan_6a1#s",
            ),
            lines,
        )
    }

    @Test
    fun `tribute summons say the one or two tribute line by card level`() {
        val levels = mapOf(5 to 5, 6 to 6, 7 to 7, 8 to 8, 4 to 4)
        val p = CutInPresenter("yugi", clock = { now }, levelOf = { levels[it] })
            .apply { suppressHumanInitiated = false }
        fun lineFor(cardId: Int, special: Boolean = false): String {
            now += 10_000L
            return speechOf(p.onEvent(PocEvent.MonsterSummoned(1, cardId, special))).artPath
        }
        assertEquals("bust_up/shoukan/shoukan_6b2#s", lineFor(5))
        assertEquals("bust_up/shoukan/shoukan_6b2#s", lineFor(6))
        assertEquals("bust_up/shoukan/shoukan_6b1#s", lineFor(7))
        assertEquals("bust_up/shoukan/shoukan_6b1#s", lineFor(8))
        // No tribute: generic line; tribute lines do not advance the cycle.
        assertEquals("bust_up/shoukan/shoukan_6a1#s", lineFor(4))
        // Effect (special) summons pay no tribute even at high level.
        assertEquals("bust_up/shoukan/shoukan_6a2#s", lineFor(7, special = true))
        // Unknown card (no catalog level): generic line.
        assertEquals("bust_up/shoukan/shoukan_6a3#s", lineFor(999))
    }

    @Test
    fun `opponent summon uses the same scene - one summon txt per game`() {
        val model = presenter("yugi").onEvent(PocEvent.MonsterSummoned(1, 7))
        assertEquals("bust_up/shoukan/shoukan_o1#", model!!.artPath)
        assertNotNull(model.scene)
        assertEquals(7, model.detailCardId)
    }

    @Test
    fun `joey summon maps to the shared JOEY bust layer - no scene`() {
        // summon.txt AND summon2.txt both reference summon/reaction11.bmp
        // ("JOEY") as the character layer of every special-summon scene -
        // the only generic (non card-specific) summon bust joey ships.
        // T33: joey's scene needs kurohyo/redeyes per-card art; until a
        // per-card scene exists the port keeps the legacy single bust.
        val model = presenter("joey").onEvent(PocEvent.MonsterSummoned(0, 9))
        assertEquals("bust_up/summon/reaction11", model!!.artPath)
        assertNull(model.scene)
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
        assertNull(model.scene)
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
        assertEquals(CutInPresenter.REACTION_MS, model.durationMs)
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

    // ------------------------------------------- T33 reaction scene pools

    @Test
    fun `yugi player damage cycles the d-series reaction scenes`() {
        // reaction_*.txt coordinate evidence: d1 band @(0,100) with the
        // l/r sparkle pairs, d2 face @(250,0) + mouth/eye overlays, d3
        // sliver @(600,0) + mouth. Deterministic cycle (the original
        // picks among its pool; the exact rule is unobservable).
        val p = presenter("yugi")
        val s1 = p.onEvent(PocEvent.Damage(0, 1450, direct = false))!!.scene!!
        assertEquals("bust_up/reaction/yugi_d1_1", s1.primaryPath)
        val d1 = s1.layers.associateBy { it.artPath }
        val band = d1.getValue("bust_up/reaction/yugi_d1_1")
        assertEquals(0, band.x); assertEquals(100, band.y)
        assertEquals(CutInLayer.Key.FLOOD, band.keyed)
        assertEquals("bust_up/reaction/yugi_d1_l2", d1.getValue("bust_up/reaction/yugi_d1_l2").artPath)
        assertEquals(372, d1.getValue("bust_up/reaction/yugi_d1_l2").x)
        assertEquals(534, d1.getValue("bust_up/reaction/yugi_d1_r2").x)

        now = 5000L
        val s2 = p.onEvent(PocEvent.Damage(0, 300, direct = false))!!.scene!!
        assertEquals("bust_up/reaction/yugi_d2_1", s2.primaryPath)
        val d2 = s2.layers.associateBy { it.artPath }
        assertEquals(250, d2.getValue("bust_up/reaction/yugi_d2_1").x)
        assertEquals(0, d2.getValue("bust_up/reaction/yugi_d2_1").y)
        assertEquals(174, d2.getValue("bust_up/reaction/yugi_d2_m2").x)
        assertEquals(211, d2.getValue("bust_up/reaction/yugi_d2_m2").y)
        assertEquals("bust_up/reaction/yugi_d2_m3", d2.getValue("bust_up/reaction/yugi_d2_m2").altPath)

        now = 10_000L
        val s3 = p.onEvent(PocEvent.Damage(0, 300, direct = false))!!.scene!!
        assertEquals("bust_up/reaction/yugi_d3_1", s3.primaryPath)
        assertEquals(600, s3.layers[0].x)

        now = 15_000L
        val s4 = p.onEvent(PocEvent.Damage(0, 300, direct = false))!!.scene!!
        assertEquals("bust_up/reaction/yugi_d1_1", s4.primaryPath)  // wraps
    }

    @Test
    fun `yugi opponent damage cycles the o-series including the center burst`() {
        // o1 eyes band @(0,100), o2 face @(400,0), o3 face @(230,0),
        // o4 the giant center portrait with the radial burst @(0,16)
        // (capture k141).
        val p = presenter("yugi")
        val seen = mutableListOf<String>()
        for (i in 0..3) {
            now = i * 5000L
            seen += p.onEvent(PocEvent.Damage(1, 500, direct = false))!!.scene!!.primaryPath
        }
        assertEquals(
            listOf(
                "bust_up/reaction/yugi_o1_1",
                "bust_up/reaction/yugi_o2_1",
                "bust_up/reaction/yugi_o3_1",
                "bust_up/reaction/yugi_o4_1",
            ),
            seen,
        )
        now = 25_000L
        val wrapped = p.onEvent(PocEvent.Damage(1, 200, direct = true))!!.scene!!
        assertEquals("bust_up/reaction/yugi_o1_1", wrapped.primaryPath)  // wraps
        // The o4 center-burst scene: the giant portrait at (0,16)
        // flood-keyed, plus its mouth/eye overlay frames.
        val burst = presenter("yugi")
        repeat(3) {
            now = it * 5000L
            burst.onEvent(PocEvent.Damage(1, 500, direct = false))
        }
        now = 15_000L
        val s4 = burst.onEvent(PocEvent.Damage(1, 999, direct = false))!!.scene!!
        val layer = s4.layers.first()
        assertEquals(0, layer.x); assertEquals(16, layer.y)
        assertEquals(CutInLayer.Key.FLOOD, layer.keyed)
    }

    @Test
    fun `kaiba and joey reactions keep the legacy bust - their pools need card-specific art`() {
        // kaiba ships 11 reaction scenes and joey 10, but their overlays
        // (kuchi/eyes/ase frames) are card-specific crops; until those
        // scenes are fully composed the port keeps the T11f single bust.
        val k = presenter("kaiba").onEvent(PocEvent.Damage(0, 500, direct = false))!!
        assertNull(k.scene)
        assertEquals("bust_up/reaction/reaction01_1", k.artPath)
        val j = presenter("joey").onEvent(PocEvent.Damage(1, 500, direct = false))!!
        assertNull(j.scene)
        assertEquals("bust_up/reaction/reaction02", j.artPath)
    }

    @Test
    fun `reaction scene carries the amount and stays rate-limited`() {
        val p = presenter("yugi")
        now = 0L
        val m1 = p.onEvent(PocEvent.Damage(0, 700, direct = false))!!
        assertEquals("700", m1.text)
        assertNotNull(m1.scene)
        now = 300L
        val m2 = p.onEvent(PocEvent.Damage(0, 250, direct = false))
        assertNull("rate window still guards scene churn", m2)
        now = 1300L
        val flushed = p.tick()!!
        assertEquals("250", flushed.text)
        assertNotNull(flushed.scene)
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
        assertEquals("bust_up/shoukan/shoukan_o1#", flushed!!.artPath)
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
        assertEquals("bust_up/shoukan/shoukan_o1#", summon!!.artPath)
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
        assertEquals(summon.scene, damage.scene)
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
        assertEquals("bust_up/shoukan/shoukan_o1#", model!!.artPath)
        assertEquals("700", model.text)
        assertEquals(42, model.detailCardId)
        assertNotNull(model.scene)
    }

    // --------------------------------------------------- T44 rival-only gate

    @Test
    fun `only the rival's actions animate cut-ins by default`() {
        // Production default (L78/S14.7): the human's summon and the
        // rival's own damage (from the human's attack) show nothing;
        // the rival's summon and the rival hurting US keep animating.
        val p = CutInPresenter("yugi", clock = { now })
        assertNull("human summon suppressed", p.onEvent(PocEvent.MonsterSummoned(0, 42)))
        assertNull(
            "rival damaged by us suppressed",
            p.onEvent(PocEvent.Damage(1, 800, direct = false)),
        )
        assertNotNull("rival summon animates", p.onEvent(PocEvent.MonsterSummoned(1, 7)))
        now = 5000L
        assertNotNull("rival hurting us animates", p.onEvent(PocEvent.Damage(0, 500, direct = false)))
    }

    @Test
    fun `demo mode animates every seat like the original demo`() {
        val p = CutInPresenter("yugi", clock = { now }).apply { suppressHumanInitiated = false }
        assertNotNull(p.onEvent(PocEvent.MonsterSummoned(0, 42)))
        assertNotNull(p.onEvent(PocEvent.Damage(1, 800, direct = false)))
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
        assertEquals(CutInPresenter.REACTION_MS, damage.durationMs)
        // Nothing presentable at all (win without art) -> no action.
        assertNull(p.onEvent(PocEvent.DuelWon(0)))
    }

    // ------------------------------------------- original trigger rules (exe handlers)

    @Test
    fun `only the signature monsters raise the summon scene when the gate is on`() {
        val p = CutInPresenter("yugi", clock = { now }, signatureSummons = CutInPresenter.SIGNATURE_SUMMONS)
            .apply { suppressHumanInitiated = false }
        assertNull("Lesser Dragon-like card: no scene", p.onEvent(PocEvent.MonsterSummoned(1, 42)))
        now += 5_000
        val skull = p.onEvent(PocEvent.MonsterSummoned(1, 21))
        assertNotNull("Summoned Skull raises it", skull)
        assertEquals("yugi/shoukan", skull!!.scene!!.key)
        for (id in listOf(34, 36, 38, 721, 759, 808, 1210, 2034)) {
            now += 5_000
            assertNotNull("id $id raises it", p.onEvent(PocEvent.MonsterSummoned(1, id)))
        }
    }

    @Test
    fun `damage reaction scene follows the exe rules by damage and remaining life`() {
        // light hit, plenty of life -> d1; 1500-1999 -> d3.
        assertEquals(0, CutInPresenter.damageSceneIndex(500, 6000, 0))
        assertEquals(0, CutInPresenter.damageSceneIndex(1499, 6000, 7))
        assertEquals(0, CutInPresenter.damageSceneIndex(1500, 6000, 0)) // reference: <= 1500 is still d1
        assertEquals(2, CutInPresenter.damageSceneIndex(1501, 6000, 0))
        assertEquals(2, CutInPresenter.damageSceneIndex(1999, 4001, 3))
        // 2000 or more, or life at 4000 or less: d3 / d2, never d1.
        for (cycle in 0..5) {
            assertEquals(if (cycle % 3 == 0) 2 else 1, CutInPresenter.damageSceneIndex(2001, 8000, cycle))
            assertEquals(if (cycle % 3 == 0) 2 else 1, CutInPresenter.damageSceneIndex(300, 4000, cycle))
        }
        // a lethal hit alternates d3 / d2.
        assertEquals(2, CutInPresenter.damageSceneIndex(5000, 0, 0))
        assertEquals(1, CutInPresenter.damageSceneIndex(5000, 0, 1))
        // unknown life: the legacy cycle stays in charge.
        assertNull(CutInPresenter.damageSceneIndex(800, null, 0))
    }

    @Test
    fun `the player damage scene is picked by the rule when the life is known`() {
        val p = CutInPresenter("yugi", clock = { now }, lifeOf = { 7000 })
            .apply { suppressHumanInitiated = false }
        assertEquals("yugi/reaction_d1", p.onEvent(PocEvent.Damage(0, 600, false))!!.scene!!.key)
        now += 5_000
        assertEquals("yugi/reaction_d3", p.onEvent(PocEvent.Damage(0, 1700, false))!!.scene!!.key)
    }

    @Test
    fun `original damage rules show the d-series for the rival and nothing for the human`() {
        val p = CutInPresenter("yugi", clock = { now }, lifeOf = { 500 }, originalDamageRules = true)
        // The rival lost 2500 in an attack of ours: the d-series plays (damage >= 2000 -> d3 first of the cycle).
        val rival = p.onEvent(PocEvent.Damage(1, 2500, direct = true))
        assertNotNull("rival damage animates even from the human's attack", rival)
        assertEquals("yugi/reaction_d3", rival!!.scene!!.key)
        now += 5_000
        assertNull("the handler has no branch for the human being hurt", p.onEvent(PocEvent.Damage(0, 800, direct = false)))
    }

    // ------------------------------------------- o-series reactions (exe handlers)

    private fun reactions() = CutInPresenter(
        "yugi",
        clock = { now },
        signatureSummons = CutInPresenter.SIGNATURE_SUMMONS,
        originalReactions = true,
        atkOf = { id -> if (id == 100) 2500 else if (id == 21) 2500 else 800 },
    )

    @Test
    fun `a spell the human activates shows o1 and a trap shows o2`() {
        val p = reactions()
        assertEquals(
            "yugi/reaction_o1",
            p.onEvent(PocEvent.CardActivated(0, 5, "spell", -1))!!.scene!!.key,
        )
        now += 5_000
        assertEquals(
            "yugi/reaction_o2",
            p.onEvent(PocEvent.CardActivated(0, 6, "trap", 2))!!.scene!!.key,
        )
        now += 5_000
        assertNull("the rival's own activation has no reaction", p.onEvent(PocEvent.CardActivated(1, 5, "spell", -1)))
    }

    @Test
    fun `strong monsters raise o4 for the human and o3 for the rival unless it is a signature summon`() {
        val p = reactions()
        assertEquals("yugi/reaction_o4", p.onEvent(PocEvent.MonsterSummoned(0, 100))!!.scene!!.key)
        now += 5_000
        assertEquals("yugi/reaction_o3", p.onEvent(PocEvent.MonsterSummoned(1, 100))!!.scene!!.key)
        now += 5_000
        assertEquals("a signature monster keeps the summon scene", "yugi/shoukan", p.onEvent(PocEvent.MonsterSummoned(1, 21))!!.scene!!.key)
        now += 5_000
        assertNull("a weak monster reacts to nothing", p.onEvent(PocEvent.MonsterSummoned(0, 7)))
        now += 5_000
        assertNull("special summons are another path", p.onEvent(PocEvent.MonsterSummoned(0, 100, special = true)))
    }

    @Test
    fun `without the original reactions flag nothing new plays`() {
        val p = CutInPresenter("yugi", clock = { now })
        assertNull(p.onEvent(PocEvent.CardActivated(0, 5, "spell", -1)))
    }

    // ------------------------------------------- voices from the exe's sound table

    @Test
    fun `voice ids map to Yugi files through the sound table offset`() {
        // table index 0x50 (80) is `Yugi_51.wav` (entries 30.. = Yugi_01..).
        assertEquals("internal/yugi_51.wav", CutInPresenter.yugiVoice(0x50))
        assertEquals("internal/yugi_01.wav", CutInPresenter.yugiVoice(30))
        assertEquals("internal/yugi_72.wav", CutInPresenter.yugiVoice(101))
    }

    @Test
    fun `each reaction carries the voice of its handler`() {
        val p = reactions()
        assertEquals("internal/yugi_51.wav", p.onEvent(PocEvent.CardActivated(0, 5, "spell", -1))!!.voice)
        now += 5_000
        val trap = p.onEvent(PocEvent.CardActivated(0, 6, "trap", 2))!!.voice
        assertEquals(true, trap == "internal/yugi_46.wav" || trap == "internal/yugi_47.wav")
        now += 5_000
        assertEquals("internal/yugi_52.wav", p.onEvent(PocEvent.MonsterSummoned(1, 100))!!.voice)
        now += 5_000
        assertEquals("internal/yugi_48.wav", p.onEvent(PocEvent.MonsterSummoned(0, 100))!!.voice)
    }

    @Test
    fun `damage reactions use the d-series voices`() {
        // d1 (light hit): 0x3e / 0x40 = yugi_33 / yugi_35; 1500-1999 -> 0x3f = yugi_34.
        assertEquals("internal/yugi_33.wav", CutInPresenter.damageVoice(0, 600, 0))
        assertEquals("internal/yugi_35.wav", CutInPresenter.damageVoice(0, 600, 1))
        assertEquals("internal/yugi_34.wav", CutInPresenter.damageVoice(2, 1700, 0))
        // heavy: d3 -> 0x41 = yugi_36, d2 -> 0x42 / 0x43 = yugi_37 / yugi_38.
        assertEquals("internal/yugi_36.wav", CutInPresenter.damageVoice(2, 2500, 0))
        assertEquals("internal/yugi_37.wav", CutInPresenter.damageVoice(1, 2500, 0))
        assertEquals("internal/yugi_38.wav", CutInPresenter.damageVoice(1, 2500, 1))
    }

    @Test
    fun `the rival activation voices come from the per-card table`() {
        assertEquals("internal/yugi_23.wav", CutInPresenter.rivalActivationVoice(336, false))   // Raigeki 0x34
        assertEquals("internal/yugi_26.wav", CutInPresenter.rivalActivationVoice(1002, true))   // Trap Hole 0x37
        assertEquals("internal/yugi_21.wav", CutInPresenter.rivalActivationVoice(9999, true))   // any trap 0x32
        assertNull(CutInPresenter.rivalActivationVoice(9999, false))                            // other spells
    }

    @Test
    fun `a rival activation plays only a voice and Swords of Revealing Light plays the activate scene`() {
        val p = reactions()
        val voice = p.onEvent(PocEvent.CardActivated(1, 336, "spell", -1))
        assertNotNull(voice)
        assertNull("voice only, no picture", voice!!.artPath)
        assertEquals("internal/yugi_23.wav", voice.voice)
        now += 5_000
        val swords = p.onEvent(PocEvent.CardActivated(1, 347, "spell", -1))!!
        assertEquals("yugi/gofu", swords.scene!!.key)
        now += 5_000
        assertNull("another spell has no voice", p.onEvent(PocEvent.CardActivated(1, 9999, "spell", -1)))
    }

    @Test
    fun `the human activating Swords of Revealing Light plays the activate scene too`() {
        // Handler 0x401ca0 raises the activate scene for card 347 (user report:
        // the scene never appeared when the human cast Swords); a plain human
        // spell keeps the rival's reaction_o1 bust.
        val p = reactions()
        val swords = p.onEvent(PocEvent.CardActivated(0, 347, "spell", -1))
        assertNotNull(swords)
        assertEquals("yugi/gofu", swords!!.scene!!.key)
        assertEquals(CutInPresenter.REACTION_MS, swords.durationMs)
        now += 5_000
        assertEquals(
            "yugi/reaction_o1",
            p.onEvent(PocEvent.CardActivated(0, 5, "spell", -1))!!.scene!!.key,
        )
    }
}

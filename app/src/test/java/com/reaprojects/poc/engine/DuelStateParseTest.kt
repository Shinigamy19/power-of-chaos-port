package com.reaprojects.poc.engine

import com.reaprojects.poc.data.CatalogCard
import com.reaprojects.poc.ui.PopupPresenter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pins the JSON schema documented in poc_jni.cpp (stateJson) against the
 * Kotlin parser, using a literal sample written by hand in the exact shape
 * the native side emits.
 */
class DuelStateParseTest {

    private val sample = """
        {
         "phase":"battle",
         "current":0,
         "over":false,
         "winner":-1,
         "lp":[7100,5300],
         "deck":[28,31],
         "fusion":[9,0],
         "hand":[[1010,335],[336]],
         "mon":[
          [{"id":7,"pos":"atk","down":false,"attacked":true,"changed":false},null,null,
           {"id":9,"pos":"def","down":true,"attacked":false,"changed":false},null],
          [{"id":5,"pos":"def","down":false,"attacked":false,"changed":true},null,null,null,null]
         ],
         "st":[
          [{"id":1002,"down":true},null,null,null,null],
          [null,null,null,null,null]
         ],
         "gy":[[4,6],[8]],
         "window":{"open":true,"owner":0,"kind":"attack","zones":[1,4]},
         "can_act":{"summon":false,"set_monster":false,"set_st":false,
                   "activate_spell":false,"enter_battle":false,"attack":true,
                   "change_pos":false,"end_turn":true}
        }
    """.trimIndent()

    @Test
    fun `the field zones default to empty and parse as own then rival`() {
        assertEquals(emptyList<Int>(), DuelState.parse(sample).field)
        val withField = sample.replace("\"gy\":[[4,6],[8]],", "\"gy\":[[4,6],[8]], \"field\":[334,0],")
        assertEquals(listOf(334, 0), DuelState.parse(withField).field)
    }

    @Test
    fun `equip targets default to empty and parse per hand card`() {
        assertEquals(emptyList<List<Int>>(), DuelState.parse(sample).canAct.handTargets)
        val withTargets = sample.replace("\"end_turn\":true}", "\"end_turn\":true,\"hand_targets\":[[1,6],[]]}")
        assertEquals(listOf(listOf(1, 6), emptyList<Int>()), DuelState.parse(withTargets).canAct.handTargets)
    }

    @Test
    fun `set continuous traps default to none and parse as zones`() {
        assertEquals(emptyList<Int>(), DuelState.parse(sample).canAct.setActivatable)
        val withSet = sample.replace("\"end_turn\":true}", "\"end_turn\":true,\"set_activatable\":[0,3]}")
        assertEquals(listOf(0, 3), DuelState.parse(withSet).canAct.setActivatable)
    }

    @Test
    fun `monster field effects default to none and parse as zone to offered count`() {
        assertEquals(emptyMap<Int, Int>(), DuelState.parse(sample).canAct.monsterActivatable)
        val withMonsters = sample.replace("\"end_turn\":true}", "\"end_turn\":true,\"monster_activatable\":[[0,1],[3,2]]}")
        assertEquals(mapOf(0 to 1, 3 to 2), DuelState.parse(withMonsters).canAct.monsterActivatable)
    }

    @Test
    fun `ritual info defaults to empty and parses level and monster per hand card`() {
        assertEquals(emptyList<Pair<Int, Int>?>(), DuelState.parse(sample).canAct.handRitual)
        val withRitual = sample.replace("\"end_turn\":true}", "\"end_turn\":true,\"hand_ritual\":[[6,700],[]]}")
        assertEquals(listOf(6 to 700, null), DuelState.parse(withRitual).canAct.handRitual)
    }

    @Test
    fun `rescue pool defaults to empty and parses the ids of the monsters destroyed in battle`() {
        assertEquals(emptyList<Int>(), DuelState.parse(sample).canAct.rescuePool)
        val withPool = sample.replace("\"end_turn\":true}", "\"end_turn\":true,\"rescue_pool\":[10,20]}")
        assertEquals(listOf(10, 20), DuelState.parse(withPool).canAct.rescuePool)
    }

    @Test
    fun `parses every documented field`() {
        val s = DuelState.parse(sample)
        assertEquals("battle", s.phase)
        assertEquals(0, s.current)
        assertFalse(s.over)
        assertEquals(-1, s.winner)
        assertEquals(listOf(7100, 5300), s.lp)
        assertEquals(listOf(28, 31), s.deck)
        assertEquals(listOf(9, 0), s.fusion)
        assertEquals(listOf(listOf(1010, 335), listOf(336)), s.hand)

        val myMon = s.mon[0]
        assertEquals(5, myMon.size)
        assertEquals(7, myMon[0]!!.id)
        assertTrue(myMon[0]!!.attacked)
        assertNull(myMon[1])
        assertTrue(myMon[3]!!.down)

        assertEquals(1002, s.st[0][0]!!.id)
        assertNull(s.st[1][0])

        assertEquals(listOf(listOf(4, 6), listOf(8)), s.gy)

        assertTrue(s.window.open)
        assertEquals(0, s.window.owner)
        assertEquals("attack", s.window.kind)
        assertEquals(listOf(1, 4), s.window.zones)

        assertTrue(s.canAct.attack)
        assertTrue(s.canAct.endTurn)
        assertFalse(s.canAct.summon)
    }

    @Test
    fun `a snapshot without a fusion block parses with an empty one`() {
        // S19.7 added "fusion"; pre-S19 snapshots and Hand-built fakes
        // must keep parsing unchanged.
        val legacy = sample.replace("\"fusion\":[9,0],", "")
        assertEquals(emptyList<Int>(), DuelState.parse(legacy).fusion)
    }

    @Test
    fun `T123 control changes parse in order and default to empty`() {
        assertEquals(emptyList<ControlChange>(), DuelState.parse(sample).controlChanges)
        val withLog = sample.replace(
            "\"can_act\":",
            "\"control_changes\":[{\"seq\":3,\"from\":1,\"to\":0,\"id\":9250}," +
                "{\"seq\":4,\"from\":0,\"to\":1,\"id\":9250}],\"can_act\":",
        )
        assertEquals(
            listOf(
                ControlChange(seq = 3, from = 1, to = 0, id = 9250),
                ControlChange(seq = 4, from = 0, to = 1, id = 9250),
            ),
            DuelState.parse(withLog).controlChanges,
        )
    }

    @Test
    fun `T120 window card id is parsed and defaults to zero`() {
        assertEquals(0, DuelState.parse(sample).window.card)
        val selfWindow = sample.replace(
            Regex("\"window\":\\{[^}]*\\}"),
            "\"window\":{\"open\":true,\"owner\":0,\"kind\":\"self\",\"card\":47,\"zones\":[]}",
        )
        val w = DuelState.parse(selfWindow).window
        assertEquals("self", w.kind)
        assertEquals(47, w.card)
        assertEquals(emptyList<Int>(), w.zones)
    }

    @Test
    fun `S23 response window parses kind zones and hand candidate cards`() {
        // A response window (Magic Jammer / Seven Tools) carries the
        // responder's HAND candidates: `zones` = hand indices, `cards` =
        // their ids (poc_jni.cpp serializes both for kind "response").
        val response = sample.replace(
            Regex("\"window\":\\{[^}]*\\}"),
            "\"window\":{\"open\":true,\"owner\":0,\"kind\":\"response\"," +
                "\"zones\":[1,3],\"cards\":[1029,1029]}",
        )
        val w = DuelState.parse(response).window
        assertTrue(w.open)
        assertEquals("response", w.kind)
        assertEquals(listOf(1, 3), w.zones)
        assertEquals(listOf(1029, 1029), w.cards)
        // A producer without the key (every older window kind) parses as no candidates.
        assertEquals(emptyList<Int>(), DuelState.parse(sample).window.cards)
    }

    @Test
    fun `hand_activatable false under a monster id parses and never gates the monster popup`() {
        // A1 contract: hand_activatable is the per-hand-card ACTIVATION
        // gate (spells); a false under a MONSTER id must parse without
        // greying the monster popup, which is gated by canAct alone.
        val withMonsterFlag = sample
            .replace("\"hand\":[[1010,335],[336]]", "\"hand\":[[7,1010],[336]]")
            .replace("\"end_turn\":true}", "\"end_turn\":true,\"hand_activatable\":[false,true]}")
        val s = DuelState.parse(withMonsterFlag)
        assertEquals(listOf(false, true), s.canAct.handActivatable)
        val monster = CatalogCard(
            id = 7, name = "Gemini Elf", attribute = "Dark", level = 4,
            typeCode = "Monster", subType = "Normal", atk = 2050, def = 1500,
        )
        val items = PopupPresenter.forHandCard(
            monster,
            CanAct(summon = true, setMonster = true, handActivatable = listOf(false)),
        )
        assertEquals(
            listOf(PopupPresenter.ACTION_SUMMON, PopupPresenter.ACTION_SET_MONSTER),
            items.map { it.id },
        )
        assertTrue(items.all { it.enabled })
    }

    @Test
    fun `T74 activations parse in order and default to empty`() {
        assertEquals(emptyList<Activation>(), DuelState.parse(sample).activations)
        val withLog = sample.replace(
            "\"can_act\":",
            "\"activations\":[{\"seq\":4,\"side\":1,\"id\":1002,\"kind\":\"trap\",\"zone\":2}," +
                "{\"seq\":5,\"side\":0,\"id\":500,\"kind\":\"flip\",\"zone\":0}],\"can_act\":",
        )
        assertEquals(
            listOf(
                Activation(seq = 4, side = 1, id = 1002, kind = "trap", zone = 2),
                Activation(seq = 5, side = 0, id = 500, kind = "flip", zone = 0),
            ),
            DuelState.parse(withLog).activations,
        )
    }

    @Test
    fun `closed window with no zones parses as closed`() {
        val s = DuelState.parse(
            """{"phase":"main1","current":1,"over":true,"winner":0,
               "lp":[0,100],"deck":[0,5],"hand":[[],[]],
               "mon":[[null,null,null,null,null],[null,null,null,null,null]],
               "st":[[null,null,null,null,null],[null,null,null,null,null]],
               "gy":[[],[]],
               "window":{"open":false,"owner":-1,"kind":"none","zones":[]},
               "can_act":{"summon":false,"set_monster":false,"set_st":false,
                         "activate_spell":false,"enter_battle":false,"attack":false,
                         "change_pos":false,"end_turn":false}}""".trimIndent(),
        )
        assertTrue(s.over)
        assertEquals(0, s.winner)
        assertFalse(s.window.open)
        assertEquals(emptyList<Int>(), s.window.zones)
    }

    @Test
    fun `special summon flag is parsed and defaults to false`() {
        fun oneMonster(monster: String) = DuelState.parse(
            """
            {"phase":"main1","current":0,"over":false,"winner":-1,
             "lp":[8000,8000],"deck":[30,30],"hand":[[],[]],
             "mon":[[$monster,null,null,null,null],[null,null,null,null,null]],
             "st":[[null,null,null,null,null],[null,null,null,null,null]],
             "gy":[[],[]],
             "window":{"open":false,"owner":-1,"kind":"none","zones":[]},
             "can_act":{"summon":false,"set_monster":false,"set_st":false,
                        "activate_spell":false,"enter_battle":false,"attack":false,
                        "change_pos":false,"end_turn":true}}
            """.trimIndent(),
        )

        assertTrue(
            oneMonster("""{"id":7,"pos":"atk","down":false,"attacked":false,"changed":false,"special":true}""")
                .mon[0][0]!!.special,
        )
        assertFalse(
            oneMonster("""{"id":7,"pos":"atk","down":false,"attacked":false,"changed":false,"special":false}""")
                .mon[0][0]!!.special,
        )
        // Pre-T52 snapshots (and the fakes) omit the field: never assume true.
        assertFalse(
            oneMonster("""{"id":7,"pos":"atk","down":false,"attacked":false,"changed":false}""")
                .mon[0][0]!!.special,
        )
    }

    @Test
    fun `ActionErrors ordinals match their names`() {
        val pinned = mapOf(
            ActionErrors.NONE to "None",
            ActionErrors.DUEL_OVER to "DuelOver",
            ActionErrors.WRONG_PHASE to "WrongPhase",
            ActionErrors.NO_CARD_IN_HAND to "NoCardInHand",
            ActionErrors.HAND_INDEX_OUT_OF_RANGE to "HandIndexOutOfRange",
            ActionErrors.INVALID_CARD_TYPE to "InvalidCardType",
            ActionErrors.ZONE_FULL to "ZoneFull",
            ActionErrors.ALREADY_SUMMONED to "AlreadySummoned",
            ActionErrors.INVALID_TRIBUTES to "InvalidTributes",
            ActionErrors.NO_MONSTERS_TO_TRIBUTE to "NoMonstersToTribute",
            ActionErrors.CANNOT_CHANGE_YET to "CannotChangeYet",
            ActionErrors.ALREADY_CHANGED to "AlreadyChanged",
            ActionErrors.CANNOT_ATTACK_FACE_DOWN to "CannotAttackFaceDown",
            ActionErrors.CANNOT_ATTACK_DEFENSE to "CannotAttackDefense",
            ActionErrors.ALREADY_ATTACKED to "AlreadyAttacked",
            ActionErrors.INVALID_TARGET to "InvalidTarget",
            ActionErrors.NO_EFFECT to "NoEffect",
            ActionErrors.TRAP_JUST_SET to "TrapJustSet",
            ActionErrors.WINDOW_OPEN to "WindowOpen",
            ActionErrors.ATTACK_LOCKED to "AttackLocked",
            // S21.2 additions.
            ActionErrors.NO_POLYMERIZATION to "NoPolymerization",
            ActionErrors.INVALID_FUSION_MATERIALS to "InvalidFusionMaterials",
            ActionErrors.NO_FUSION_TARGET to "NoFusionTarget",
        )
        assertEquals(23, ActionErrors.NAMES.size)
        for ((ordinal, name) in pinned) {
            assertEquals("ordinal $ordinal", name, ActionErrors.name(ordinal))
        }
    }

    @Test
    fun `ActionErrors names mirror the native ActionError enum`() {
        // Native order in core/include/poc/duel/duel.hpp ends:
        // ... TrapJustSet, WindowOpen, AttackLocked, NoPolymerization,
        // InvalidFusionMaterials, NoFusionTarget.
        assertEquals("TrapJustSet", ActionErrors.name(17))
        assertEquals("WindowOpen", ActionErrors.name(18))
        assertEquals("AttackLocked", ActionErrors.name(19))
        assertEquals("NoPolymerization", ActionErrors.name(20))
        assertEquals("InvalidFusionMaterials", ActionErrors.name(21))
        assertEquals("NoFusionTarget", ActionErrors.name(22))
        // Out-of-range falls back instead of crashing.
        assertEquals("Error#99", ActionErrors.name(99))
    }
}

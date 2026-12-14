package com.reaprojects.poc.audio

import com.reaprojects.poc.engine.Activation
import com.reaprojects.poc.engine.CanAct
import com.reaprojects.poc.engine.ControlChange
import com.reaprojects.poc.engine.DuelState
import com.reaprojects.poc.engine.SetCard
import com.reaprojects.poc.engine.WindowInfo
import com.reaprojects.poc.engine.ZoneMonster
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pins StateDiffDetector: the pure state-diff event source (S7/T7). Every
 * test feeds two consecutive [DuelState] snapshots — exactly what the
 * controller publishes — and asserts the derived [PocEvent] list.
 */
class StateDiffDetectorTest {

    // ---------------------------------------------------------- fixtures

    private fun mon(id: Int, down: Boolean = false) =
        ZoneMonster(id = id, pos = "atk", down = down, attacked = false, changed = false)

    private fun state(
        phase: String = "main1",
        current: Int = 0,
        over: Boolean = false,
        winner: Int = -1,
        lp: List<Int> = listOf(8000, 8000),
        hand: List<List<Int>> = listOf(listOf(1, 2, 3), listOf(4, 5)),
        mon: List<List<ZoneMonster?>> = listOf(List(5) { null }, List(5) { null }),
        st: List<List<SetCard?>> = listOf(List(5) { null }, List(5) { null }),
        window: WindowInfo = WindowInfo.CLOSED,
        activations: List<Activation> = emptyList(),
        controlChanges: List<ControlChange> = emptyList(),
    ) = DuelState(
        phase = phase,
        current = current,
        over = over,
        winner = winner,
        lp = lp,
        deck = listOf(30, 30),
        hand = hand,
        mon = mon,
        st = st,
        gy = listOf(emptyList(), emptyList()),
        window = window,
        canAct = CanAct.NONE,
        activations = activations,
        controlChanges = controlChanges,
    )

    /** A monster row with `slot` filled (player row 0). */
    private fun myMon(slot: Int, monster: ZoneMonster?) =
        listOf(List(5) { if (it == slot) monster else null }, List(5) { null })

    private fun oppMon(slot: Int, monster: ZoneMonster?) =
        listOf(List(5) { null }, List(5) { if (it == slot) monster else null })

    // --------------------------------------------- T123: control changes

    @Test
    fun `taking control emits one ControlChanged and no false summon or destroy`() {
        val prev = state(mon = oppMon(0, mon(9250)))
        val next = state(
            mon = listOf(
                List(5) { if (it == 0) mon(9250) else null },
                List(5) { null },
            ),
            controlChanges = listOf(ControlChange(seq = 1, from = 1, to = 0, id = 9250)),
        )
        val events = StateDiffDetector.detect(prev, next)
        assertEquals(
            listOf(PocEvent.ControlChanged(from = 1, to = 0, cardId = 9250)),
            events.filterIsInstance<PocEvent.ControlChanged>(),
        )
        assertTrue(events.none { it is PocEvent.MonsterSummoned })
        assertTrue(events.none { it is PocEvent.MonsterDestroyed })
    }

    @Test
    fun `the same move without a control log still reads as summon plus destroy`() {
        // Regression guard: older snapshots and fakes carry no control log.
        val prev = state(mon = oppMon(0, mon(9250)))
        val next = state(mon = myMon(0, mon(9250)))
        val events = StateDiffDetector.detect(prev, next)
        assertTrue(events.any { it is PocEvent.MonsterSummoned })
        assertTrue(events.any { it is PocEvent.MonsterDestroyed })
        assertTrue(events.none { it is PocEvent.ControlChanged })
    }

    @Test
    fun `a real destruction next to a control change still fires`() {
        // The borrowed 9250 moves; a different monster (9251) really dies.
        val prev = state(
            mon = listOf(
                List(5) { null },
                List(5) { if (it == 0) mon(9250) else if (it == 1) mon(9251) else null },
            ),
        )
        val next = state(
            mon = listOf(List(5) { if (it == 0) mon(9250) else null }, List(5) { null }),
            controlChanges = listOf(ControlChange(seq = 1, from = 1, to = 0, id = 9250)),
        )
        val events = StateDiffDetector.detect(prev, next)
        assertEquals(
            listOf(9251),
            events.filterIsInstance<PocEvent.MonsterDestroyed>().map { it.cardId },
        )
    }

    @Test
    fun `control changes already seen emit nothing`() {
        val seen = listOf(ControlChange(seq = 5, from = 1, to = 0, id = 9250))
        val prev = state(controlChanges = seen)
        val next = state(controlChanges = seen)
        assertTrue(StateDiffDetector.detect(prev, next).none { it is PocEvent.ControlChanged })
    }

    // ---------------------------------------------- T74: native activations

    private fun act(seq: Int, side: Int, id: Int, kind: String, zone: Int = -1) =
        Activation(seq = seq, side = side, id = id, kind = kind, zone = zone)

    @Test
    fun `every new native activation emits one CardActivated in order`() {
        // A whole AI turn can land in one snapshot: flip, then a trap.
        val prev = state(activations = listOf(act(1, 0, 1010, "spell")))
        val next = state(
            activations = listOf(
                act(1, 0, 1010, "spell"),
                act(2, 1, 500, "flip", zone = 0),
                act(3, 1, 1002, "trap", zone = 2),
            ),
        )
        val events = StateDiffDetector.detect(prev, next).filterIsInstance<PocEvent.CardActivated>()
        assertEquals(
            listOf(
                PocEvent.CardActivated(side = 1, cardId = 500, kind = "flip", zone = 0),
                PocEvent.CardActivated(side = 1, cardId = 1002, kind = "trap", zone = 2),
            ),
            events,
        )
    }

    @Test
    fun `activations already seen emit nothing even when the log is trimmed`() {
        val prev = state(activations = listOf(act(7, 0, 1010, "spell"), act(8, 1, 47, "self")))
        val next = state(activations = listOf(act(8, 1, 47, "self")))
        assertTrue(StateDiffDetector.detect(prev, next).none { it is PocEvent.CardActivated })
    }

    // ------------------------------------------------------ no-event paths

    @Test
    fun `identical states emit no events`() {
        assertEquals(emptyList<PocEvent>(), StateDiffDetector.detect(state(), state()))
    }

    @Test
    fun `frozen won state keeps emitting nothing`() {
        val won = state(over = true, winner = 0, lp = listOf(8000, 0))
        assertEquals(emptyList<PocEvent>(), StateDiffDetector.detect(won, won))
    }

    // -------------------------------------------------------- turn change

    @Test
    fun `turn change fires when the current player flips`() {
        val events = StateDiffDetector.detect(state(current = 0), state(current = 1))
        assertEquals(listOf<PocEvent>(PocEvent.TurnChanged(1)), events)
    }

    // ----------------------------------------------------------- summon

    @Test
    fun `monster summon fires with side and card id on the player side`() {
        val events = StateDiffDetector.detect(
            state(mon = myMon(2, null)),
            state(mon = myMon(2, mon(7))),
        )
        assertEquals(listOf<PocEvent>(PocEvent.MonsterSummoned(0, 7)), events)
    }

    @Test
    fun `monster summon fires on the opponent side too`() {
        val events = StateDiffDetector.detect(
            state(mon = oppMon(0, null)),
            state(mon = oppMon(0, mon(9, down = true))),
        )
        // S15.2/T75: a FACE-DOWN arrival also reports its zone for the set
        // flash, so the batch carries the extra MonsterSet event.
        assertEquals(
            listOf<PocEvent>(
                PocEvent.MonsterSummoned(1, 9),
                PocEvent.MonsterSet(1, 9, 0),
            ),
            events,
        )
    }

    /**
     * T52: the engine now marks effect summons (`special_summoned` ->
     * `"special"` in the state JSON), so the detector forwards the real
     * value instead of pinning it false.
     */
    @Test
    fun `special monster summon carries the flag`() {
        // T52: a monster the engine marks as effect-summoned (Monster Reborn
        // and friends) must reach the detector as special = true.
        val events = StateDiffDetector.detect(
            state(),
            state(mon = oppMon(2, mon(11).copy(special = true))),
        )
        val summon = events.filterIsInstance<PocEvent.MonsterSummoned>().single()
        assertEquals(1, summon.side)
        assertEquals(11, summon.cardId)
        assertTrue(summon.special)
    }

    /**
     * T52: an ordinary summon is NOT special — the summon shine is gated on
     * the flag and must not fire on every rival summon (reported bug).
     */
    @Test
    fun `ordinary monster summon is not flagged special`() {
        val events = StateDiffDetector.detect(
            state(mon = oppMon(0, null)),
            state(mon = oppMon(0, mon(9))),
        )
        val summon = events.filterIsInstance<PocEvent.MonsterSummoned>().single()
        assertFalse("an ordinary summon must not be special", summon.special)
    }

    // -------------------------------------------------------- destruction
    @Test
    fun `monster destruction fires with side and card id`() {
        val events = StateDiffDetector.detect(
            state(mon = oppMon(1, mon(9))),
            state(mon = oppMon(1, null)),
        )
        assertEquals(listOf<PocEvent>(PocEvent.MonsterDestroyed(1, 9)), events)
    }

    @Test
    fun `monster destruction is suppressed once the duel is over`() {
        // Frozen over-state where a slot differs: the duel already ended.
        val events = StateDiffDetector.detect(
            state(over = true, winner = 0, mon = myMon(0, mon(5))),
            state(over = true, winner = 0, mon = myMon(0, null)),
        )
        assertEquals(emptyList<PocEvent>(), events)
    }

    @Test
    fun `tribute emits both the vacated zone destruction and the summon`() {
        val before = state(mon = listOf(
            List(5) { if (it == 0) mon(3) else null },
            List(5) { null },
        ))
        val after = state(mon = listOf(
            List(5) { if (it == 1) mon(8) else null },
            List(5) { null },
        ))
        val events = StateDiffDetector.detect(before, after)
        assertTrue("summon expected in $events", PocEvent.MonsterSummoned(0, 8) in events)
        assertTrue("tribute destruction expected in $events", PocEvent.MonsterDestroyed(0, 3) in events)
    }

    // ------------------------------------------------------------ damage

    @Test
    fun `damage amount is the lp delta and direct flags an lp drop with untouched zones`() {
        val events = StateDiffDetector.detect(
            state(lp = listOf(8000, 8000)),
            state(lp = listOf(8000, 6500)),
        )
        // No zone changed between the snapshots: the engine only drops lp
        // with untouched zones on a direct attack, so direct=true.
        assertEquals(listOf<PocEvent>(PocEvent.Damage(1, 1500, direct = true)), events)
    }

    @Test
    fun `damage fires for both sides when both lp drop`() {
        val events = StateDiffDetector.detect(
            state(lp = listOf(8000, 8000)),
            state(lp = listOf(7000, 7500)),
        )
        assertEquals(
            listOf<PocEvent>(
                PocEvent.Damage(0, 1000, direct = true),
                PocEvent.Damage(1, 500, direct = true),
            ),
            events,
        )
    }

    @Test
    fun `life point gain emits no damage event`() {
        val events = StateDiffDetector.detect(
            state(lp = listOf(4000, 8000)),
            state(lp = listOf(5000, 8000)),
        )
        assertEquals(emptyList<PocEvent>(), events)
    }

    // ------------------------------------------------------ direct attack

    @Test
    fun `lp drop with no zone changes is merged into damage as a direct attack`() {
        val events = StateDiffDetector.detect(
            state(lp = listOf(8000, 8000)),
            state(lp = listOf(8000, 7200)),
        )
        assertEquals(listOf<PocEvent>(PocEvent.Damage(1, 800, direct = true)), events)
    }

    @Test
    fun `lp drop with a zone change is plain battle damage, not a direct attack`() {
        val events = StateDiffDetector.detect(
            state(lp = listOf(8000, 8000), mon = myMon(0, mon(5))),
            state(lp = listOf(7100, 8000), mon = myMon(0, null)),
        )
        assertTrue("battle destruction expected in $events", PocEvent.MonsterDestroyed(0, 5) in events)
        val damage = events.filterIsInstance<PocEvent.Damage>().single()
        assertEquals(900, damage.amount)
        assertFalse("zone changed so this is not a direct attack", damage.direct)
    }

    // ------------------------------------------------------------ window

    @Test
    fun `window cue fires only on false to true`() {
        val opening = WindowInfo(open = true, owner = 0, kind = "summon", zones = listOf(1))
        val events = StateDiffDetector.detect(state(), state(window = opening))
        assertEquals(listOf<PocEvent>(PocEvent.WindowOpen(0, "summon")), events)

        // Still open: nothing.
        assertEquals(emptyList<PocEvent>(), StateDiffDetector.detect(state(window = opening), state(window = opening)))
        // Closing: nothing.
        assertEquals(emptyList<PocEvent>(), StateDiffDetector.detect(state(window = opening), state()))
    }

    // ---------------------------------------------------------- duel over

    @Test
    fun `duel won fires exactly once when the duel ends`() {
        val events = StateDiffDetector.detect(
            state(current = 1),
            state(current = 1, over = true, winner = 0, lp = listOf(8000, 0)),
        )
        assertEquals(listOf<PocEvent>(PocEvent.Damage(1, 8000, direct = true), PocEvent.DuelWon(0)), events)

        // The controller can keep publishing the same over-state: no repeat.
        val frozen = state(current = 1, over = true, winner = 0, lp = listOf(8000, 0))
        assertEquals(emptyList<PocEvent>(), StateDiffDetector.detect(frozen, frozen))
    }

    @Test
    fun `duel won carries winner one on a loss`() {
        val events = StateDiffDetector.detect(
            state(),
            state(over = true, winner = 1, lp = listOf(0, 8000)),
        )
        assertTrue(PocEvent.DuelWon(1) in events)
    }

    // --------------------------------------------------- spell activation

    @Test
    fun `spell activation fires when one hand card leaves with no summon or window`() {
        val events = StateDiffDetector.detect(
            state(hand = listOf(listOf(1, 2, 3), listOf(4, 5))),
            state(hand = listOf(listOf(1, 3), listOf(4, 5))),
        )
        assertEquals(listOf<PocEvent>(PocEvent.SpellActivated(0, 2)), events)
    }

    @Test
    fun `spell activation is suppressed when a monster appeared`() {
        val events = StateDiffDetector.detect(
            state(hand = listOf(listOf(1, 2), listOf(4)), mon = myMon(0, null)),
            state(hand = listOf(listOf(1), listOf(4)), mon = myMon(0, mon(7))),
        )
        assertEquals(listOf<PocEvent>(PocEvent.MonsterSummoned(0, 7)), events)
    }

    @Test
    fun `spell activation is suppressed when a set card entered the st zone`() {
        val events = StateDiffDetector.detect(
            state(hand = listOf(listOf(1, 2), listOf(4))),
            state(
                hand = listOf(listOf(1), listOf(4)),
                st = listOf(
                    List(5) { if (it == 0) SetCard(id = 1002, down = true) else null },
                    List(5) { null },
                ),
            ),
        )
        // S15.2/T75: the set card itself is reported (the spell activation
        // stays suppressed).
        assertEquals(
            listOf<PocEvent>(PocEvent.SpellTrapSet(0, 1002, 0)),
            events,
        )
    }

    @Test
    fun `spell activation is suppressed while a window is open`() {
        val opening = WindowInfo(open = true, owner = 1, kind = "attack", zones = listOf(0))
        val events = StateDiffDetector.detect(
            state(hand = listOf(listOf(1, 2), listOf(4)), window = opening),
            state(hand = listOf(listOf(1), listOf(4)), window = opening),
        )
        assertEquals(emptyList<PocEvent>(), events)
    }

    // ------------------------------------------------------- phase change

    @Test
    fun `phase change to battle fires from a main phase`() {
        val events = StateDiffDetector.detect(state(phase = "main1"), state(phase = "battle"))
        assertEquals(listOf<PocEvent>(PocEvent.PhaseChanged("battle")), events)
    }

    @Test
    fun `other phase transitions emit nothing`() {
        assertEquals(
            emptyList<PocEvent>(),
            StateDiffDetector.detect(state(phase = "battle"), state(phase = "end")),
        )
        assertEquals(
            emptyList<PocEvent>(),
            StateDiffDetector.detect(state(phase = "main1"), state(phase = "main2")),
        )
    }

    // ------------------------------------------------------------- dedupe

    @Test
    fun `identical events inside one pair are deduped`() {
        val before = state(
            mon = listOf(
                List(5) { if (it == 0 || it == 2) mon(4) else null },
                List(5) { null },
            ),
        )
        val after = state()
        assertEquals(
            listOf<PocEvent>(PocEvent.MonsterDestroyed(0, 4)),
            StateDiffDetector.detect(before, after),
        )
    }

    // ------------------------------------------------------ event carrier

    @Test
    fun `events carry the card id of the destroyed monster`() {
        val events = StateDiffDetector.detect(
            state(mon = myMon(3, mon(1056))),
            state(mon = myMon(3, null)),
        )
        val destroyed = events.filterIsInstance<PocEvent.MonsterDestroyed>().single()
        assertEquals(1056, destroyed.cardId)
        assertEquals(0, destroyed.side)
    }

    @Test
    fun `spell activation resolves the exact card that left the hand`() {
        val events = StateDiffDetector.detect(
            state(hand = listOf(listOf(1010, 335, 336), listOf(4))),
            state(hand = listOf(listOf(1010, 336), listOf(4))),
        )
        val activation = events.filterIsInstance<PocEvent.SpellActivated>().single()
        assertEquals(335, activation.cardId)
        assertEquals(0, activation.side)
    }

    // -------------------------------------------------- listener wrapper

    @Test
    fun `listener emits nothing for the first observed state`() {
        val received = mutableListOf<List<PocEvent>>()
        val listener = DuelEventListener { received.add(it) }
        listener.onState(state())
        assertEquals(emptyList<List<PocEvent>>(), received)
    }

    @Test
    fun `listener derives events from consecutive states in order`() {
        val received = mutableListOf<List<PocEvent>>()
        val listener = DuelEventListener { received.add(it) }
        listener.onState(state(current = 0))
        listener.onState(state(current = 1))
        listener.onState(state(current = 1, lp = listOf(8000, 7000)))
        assertEquals(2, received.size)
        assertEquals(listOf<PocEvent>(PocEvent.TurnChanged(1)), received[0])
        assertEquals(listOf<PocEvent>(PocEvent.Damage(1, 1000, direct = true)), received[1])
    }

    @Test
    fun `listener reset forgets the previous state`() {
        val received = mutableListOf<List<PocEvent>>()
        val listener = DuelEventListener { received.add(it) }
        listener.onState(state(current = 0))
        listener.reset()
        listener.onState(state(current = 1))
        assertEquals(emptyList<List<PocEvent>>(), received)
    }
}

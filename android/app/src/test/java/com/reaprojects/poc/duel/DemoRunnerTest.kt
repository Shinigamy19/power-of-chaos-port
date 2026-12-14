package com.reaprojects.poc.duel

import com.reaprojects.poc.engine.CanAct
import com.reaprojects.poc.engine.DuelState
import com.reaprojects.poc.engine.WindowInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM tests of the demo auto-play loop (T9a/S9): the loop steps the
 * engine through [EngineBridge.aiStep] semantics (1 = step performed,
 * 0 = duel over, <0 = negated AI error count) driven by scripted lambdas.
 */
class DemoRunnerTest {

    // ---------------------------------------------------------- fixtures

    private fun state(
        over: Boolean = false,
        winner: Int = -1,
        lp0: Int = 8000,
        lp1: Int = 8000,
        phase: String = "main1",
    ) = DuelState(
        phase = phase,
        current = 0,
        over = over,
        winner = winner,
        lp = listOf(lp0, lp1),
        deck = listOf(30, 30),
        hand = listOf(listOf(1), listOf(2)),
        mon = listOf(List(5) { null }, List(5) { null }),
        st = listOf(List(5) { null }, List(5) { null }),
        gy = listOf(emptyList(), emptyList()),
        window = WindowInfo.CLOSED,
        canAct = CanAct.NONE,
    )

    // ------------------------------------------------------------- tests

    @Test
    fun `finishes on the over sentinel carrying winner lp and steps`() {
        val stepResults = ArrayDeque(listOf(1, 1, 0))
        var stepCalls = 0
        val states = ArrayDeque(listOf(state(over = true, winner = 1, lp0 = 3000, lp1 = 5000)))
        val events = mutableListOf<DemoEvent>()

        val last = DemoRunner.run(
            game = "yugi",
            level = 5,
            step = { stepCalls++; stepResults.removeFirst() },
            readState = { states.removeFirst() },
            onEvent = { events.add(it) },
        )

        // The over sentinel terminates the loop: no step call after it.
        assertEquals(3, stepCalls)
        assertTrue(states.isEmpty())
        val finished = last as DemoEvent.Finished
        assertEquals(DemoEvent.Finished(winner = 1, lp0 = 3000, lp1 = 5000, steps = 2, hitCap = false), finished)
        assertEquals("exactly one terminal event (no double END)", 1, events.filterIsInstance<DemoEvent.Finished>().size)
        assertTrue(events.none { it is DemoEvent.Failed })
    }

    @Test
    fun `Started carries the game and level as the first event`() {
        val events = mutableListOf<DemoEvent>()
        DemoRunner.run(
            game = "kaiba",
            level = 9,
            step = { 0 },
            readState = { state(over = true, winner = 0) },
            onEvent = { events.add(it) },
        )
        assertEquals(DemoEvent.Started("kaiba", 9), events.first())
        assertEquals(listOf(DemoEvent.Started("kaiba", 9)), events.filterIsInstance<DemoEvent.Started>())
    }

    @Test
    fun `emits Progress every 50 steps with live lp and phase`() {
        var remainingSteps = 100  // 100 successful steps, then the over sentinel
        val states = ArrayDeque(
            listOf(
                state(lp0 = 7500, lp1 = 7000, phase = "battle"),          // read at step 50
                state(lp0 = 6000, lp1 = 5500, phase = "main1"),           // read at step 100
                state(over = true, winner = 0, lp0 = 6000, lp1 = -100),   // final read
            ),
        )
        val events = mutableListOf<DemoEvent>()

        val last = DemoRunner.run(
            game = "yugi",
            level = 5,
            step = { if (remainingSteps-- > 0) 1 else 0 },
            readState = { states.removeFirst() },
            onEvent = { events.add(it) },
        )

        assertEquals(
            listOf(
                DemoEvent.Progress(step = 50, lp0 = 7500, lp1 = 7000, phase = "battle"),
                DemoEvent.Progress(step = 100, lp0 = 6000, lp1 = 5500, phase = "main1"),
            ),
            events.filterIsInstance<DemoEvent.Progress>(),
        )
        assertEquals(DemoEvent.Finished(winner = 0, lp0 = 6000, lp1 = -100, steps = 100, hitCap = false), last)
        assertTrue(states.isEmpty())
    }

    @Test
    fun `stops at the step cap with hitCap true and winner none`() {
        var stepCalls = 0
        val states = ArrayDeque(listOf(state(lp0 = 7000), state(lp0 = 6500, phase = "end")))
        val events = mutableListOf<DemoEvent>()

        val last = DemoRunner.run(
            game = "yugi",
            level = 5,
            step = { stepCalls++; 1 },
            readState = { states.removeFirst() },
            onEvent = { events.add(it) },
            stepCap = 60,
        )

        assertEquals("no step beyond the cap", 60, stepCalls)
        val finished = last as DemoEvent.Finished
        assertTrue(finished.hitCap)
        assertEquals(-1, finished.winner)
        assertEquals(60, finished.steps)
        assertEquals(6500, finished.lp0)
        // The progress read at step 50 consumed the first scripted state;
        // the cap-exit read consumed the second one.
        assertTrue(states.isEmpty())
        assertEquals(1, events.filterIsInstance<DemoEvent.Finished>().size)
    }

    @Test
    fun `a duel ending exactly at the cap reports hitCap false`() {
        // First state feeds the progress read at step 50, the second the
        // cap-exit read (the duel ended on the very last step).
        val states = ArrayDeque(
            listOf(
                state(lp0 = 7000),
                state(over = true, winner = 0, lp0 = 100, lp1 = -1),
            ),
        )
        var stepCalls = 0

        val last = DemoRunner.run(
            game = "yugi",
            level = 5,
            step = { stepCalls++; 1 },
            readState = { states.removeFirst() },
            onEvent = { },
            stepCap = 60,
        )

        assertEquals(60, stepCalls)
        val finished = last as DemoEvent.Finished
        assertFalse("the duel IS over at the cap: not a cap stop", finished.hitCap)
        assertEquals(0, finished.winner)
        assertEquals(60, finished.steps)
    }

    @Test
    fun `stops on the AI error sentinel and emits Failed without Finished`() {
        val stepResults = ArrayDeque(listOf(1, -3))
        var stepCalls = 0
        val events = mutableListOf<DemoEvent>()

        val last = DemoRunner.run(
            game = "yugi",
            level = 5,
            step = { stepCalls++; stepResults.removeFirst() },
            readState = { throw AssertionError("no state read after an AI error") },
            onEvent = { events.add(it) },
        )

        assertEquals("no step after the error", 2, stepCalls)
        val failed = last as DemoEvent.Failed
        assertEquals(DemoEvent.Failed(step = 2, errors = 3), failed)
        assertEquals(listOf(failed), events.filterIsInstance<DemoEvent.Failed>())
        assertTrue("a failure is terminal (no END)", events.none { it is DemoEvent.Finished })
    }

    @Test
    fun `emits no events after the terminal event`() {
        val events = mutableListOf<DemoEvent>()
        DemoRunner.run(
            game = "yugi",
            level = 5,
            step = { 0 },
            readState = { state(over = true, winner = 0) },
            onEvent = { events.add(it) },
        )
        assertEquals(
            listOf(DemoEvent.Started("yugi", 5), DemoEvent.Finished(0, 8000, 8000, 0, hitCap = false)),
            events,
        )
    }
}

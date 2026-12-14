package com.reaprojects.poc.duel

import com.reaprojects.poc.deck.DeckModel
import com.reaprojects.poc.deck.DeckValidator
import com.reaprojects.poc.deck.LoadResult
import com.reaprojects.poc.deck.PlayerDeckPlan
import com.reaprojects.poc.engine.ActionErrors
import com.reaprojects.poc.engine.CanAct
import com.reaprojects.poc.engine.DuelState
import com.reaprojects.poc.engine.FusionMaterial
import com.reaprojects.poc.engine.FusionOption
import com.reaprojects.poc.engine.SetCard
import com.reaprojects.poc.engine.WindowInfo
import com.reaprojects.poc.engine.ZoneMonster
import com.reaprojects.poc.fake.FakeEngine
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.Executor

class DuelControllerTest {

    private lateinit var fake: FakeEngine
    private val published = mutableListOf<DuelState>()
    private val illegal = mutableListOf<Pair<String, Int>>()
    private val rewards = mutableListOf<IntArray>()
    private val persisted = mutableListOf<ByteArray>()
    private val fatals = mutableListOf<String>()
    private val demoEvents = mutableListOf<DemoEvent>()

    /** Direct executor + direct delivery => fully synchronous tests. */
    private val directExecutor = Executor { it.run() }

    @Before
    fun setUp() {
        fake = FakeEngine()
        published.clear()
        illegal.clear()
        rewards.clear()
        persisted.clear()
        fatals.clear()
        demoEvents.clear()
    }

    private val pauses = mutableListOf<Long>()

    private fun newController(
        playerDeckIds: IntArray? = null,
        playerFusionIds: IntArray = IntArray(0),
        fullDeck: Boolean = false,
        aiLevel: Int = 5,
        startingPlayer: Int = 0,
        shuffleDeck: Boolean = true,
        demo: Boolean = false,
        demoStepCap: Int = DemoRunner.DEFAULT_STEP_CAP,
    ): DuelController = DuelController(
        engine = fake,
        playerDeckYdc = ByteArray(16) { 1 },
        playerDeckIds = playerDeckIds,
        playerFusionIds = playerFusionIds,
        aiDeckYdc = ByteArray(16) { 2 },
        aiLevel = aiLevel,
        seed = 1234L,
        poolsHandle = 7L,
        gameOrdinal = 0,
        fullDeck = fullDeck,
        startingPlayer = startingPlayer,
        shuffleDeck = shuffleDeck,
        pause = { pauses += it },
        collectionHandle = 99L,
        onPersistCollection = { persisted.add(it) },
        executor = directExecutor,
        deliver = { it.run() },
        demo = demo,
        demoGame = "yugi",
        demoStepCap = demoStepCap,
        listener = object : DuelController.Listener {
            override fun onState(state: DuelState) { published.add(state) }
            override fun onIllegal(kind: String, error: Int) { illegal.add(kind to error) }
            override fun onReward(cards: IntArray) { rewards.add(cards) }
            override fun onFatal(message: String) { fatals.add(message) }
            override fun onDemoEvent(event: DemoEvent) { demoEvents.add(event) }
        }
    )

    // ---------------------------------------------------------- fixtures

    private fun state(
        current: Int = 0,
        over: Boolean = false,
        winner: Int = -1,
        deck: List<Int> = listOf(30, 30),
        window: WindowInfo = WindowInfo.CLOSED,
    ) = DuelState(
        phase = "main1",
        current = current,
        over = over,
        winner = winner,
        lp = listOf(8000, 8000),
        deck = deck,
        hand = listOf(listOf(1, 2), listOf(3)),
        mon = listOf(
            List(5) { null },
            List(5) { if (it == 0) ZoneMonster(id = 9, pos = "atk", down = false, attacked = false, changed = false) else null },
        ),
        st = listOf(List(5) { null }, List(5) { null }),
        gy = listOf(emptyList(), emptyList()),
        window = window,
        canAct = CanAct.NONE,
    )

    // ------------------------------------------------------------- tests

    @Test
    fun `start creates the duel and publishes the first state`() {
        fake.states.add(state())
        val controller = newController()
        controller.start()
        assertEquals(1, fake.createDuelCalls)
        assertEquals(5, fake.lastAiLevel)
        assertEquals(1234L, fake.lastSeed)
        assertEquals(listOf(state()), published)
        assertTrue(fatals.isEmpty())
    }

    @Test
    fun `end turn runs the AI exactly once and publishes a fresh state`() {
        val before = state(current = 0, deck = listOf(30, 30))
        val duringAi = state(current = 1, deck = listOf(29, 30))
        val afterAi = state(current = 0, deck = listOf(25, 30))
        fake.states.addAll(listOf(before, duringAi, afterAi))

        val controller = newController()
        controller.start()
        controller.endTurn()

        assertEquals(listOf(Triple(DuelController.KIND_END_TURN, 0, 0)), fake.actions)
        assertEquals(1, fake.aiRunTurnCalls)
        assertEquals(listOf(before, duringAi, afterAi), published)
        // The published AI-turn state lets the UI show the opponent overlay.
        assertEquals(1, published[1].current)
        assertEquals(0, published[2].current)
    }

    @Test
    fun `the rival turn is replayed from the engine snapshots with pauses`() {
        val before = state(current = 0)
        val start = state(current = 1)
        val placed = start.copy(hand = listOf(listOf(1, 2), emptyList()))
        val afterAi = state(current = 0, deck = listOf(25, 30))
        fake.states.addAll(listOf(before, start, afterAi))
        fake.beatsResult = listOf(placed, afterAi)

        val controller = newController()
        controller.start()
        controller.endTurn()

        assertEquals(0, fake.aiRunTurnCalls)  // the paced path replaced the plain call
        assertEquals(1, fake.aiRunTurnBeatsCalls)
        // before, then draw / standby / main1 / the placed state / End Phase copy, then the final state.
        assertEquals(
            listOf("main1", "draw", "standby", "main1", "main1", "end", "main1"),
            published.map { it.phase },
        )
        assertEquals(afterAi, published.last())
        assertEquals(published.size - 2, pauses.size)  // one pause per replayed step, none for the final state
        assertTrue(pauses.sum() > 5000L)
    }

    @Test
    fun `window opened by AI summon waits for the player answer`() {
        val before = state(current = 0)
        val duringAi = state(current = 1)
        val window = state(
            current = 1,
            window = WindowInfo(open = true, owner = 0, kind = "summon", zones = listOf(1)),
        )
        val closed = state(current = 1)
        val afterAi = state(current = 0)
        fake.states.addAll(listOf(before, duringAi, window, closed, afterAi))

        val controller = newController()
        controller.start()
        controller.endTurn()

        // The controller stopped on the player-owned window and published it.
        assertEquals(window, published.last())
        assertEquals(1, fake.aiRunTurnCalls)
        assertEquals(0, fake.aiRespondWindowCalls)
        assertTrue(fake.actions.none { it.first == DuelController.KIND_RESOLVE_WINDOW })

        controller.resolveWindow()

        assertEquals(2, fake.aiRunTurnCalls)
        assertEquals(afterAi, published.last())
        assertTrue(
            "player resolution must reach the engine",
            fake.actions.any { it.first == DuelController.KIND_RESOLVE_WINDOW },
        )
    }

    @Test
    fun `T120 player self window with no zones waits for the answer instead of auto-closing`() {
        val before = state(current = 0)
        val duringAi = state(current = 1)
        val selfWindow = state(
            current = 1,
            window = WindowInfo(open = true, owner = 0, kind = "self", zones = emptyList(), card = 47),
        )
        val closed = state(current = 1)
        val afterAi = state(current = 0)
        fake.states.addAll(listOf(before, duringAi, selfWindow, closed, afterAi))

        val controller = newController()
        controller.start()
        controller.endTurn()

        assertEquals(selfWindow, published.last())
        assertTrue(fake.actions.none { it.first == DuelController.KIND_RESOLVE_WINDOW })

        controller.activateSelf()

        assertTrue(
            "the activation must reach the engine",
            fake.actions.any { it.first == DuelController.KIND_ACTIVATE_SELF },
        )
    }

    @Test
    fun `T120 a non-self window with no zones still auto-closes`() {
        val before = state(current = 0)
        val dead = state(
            current = 0,
            window = WindowInfo(open = true, owner = 0, kind = "summon", zones = emptyList()),
        )
        val closed = state(current = 0)
        fake.states.addAll(listOf(before, dead, closed))

        val controller = newController()
        controller.start()
        controller.summonHand(0, intArrayOf())

        assertTrue(fake.actions.any { it.first == DuelController.KIND_RESOLVE_WINDOW })
        assertEquals(closed, published.last())
    }

    @Test
    fun `AI-owned window during the player turn is answered by the AI`() {
        val before = state(current = 0)
        val window = state(
            current = 0,
            window = WindowInfo(open = true, owner = 1, kind = "summon", zones = listOf(3)),
        )
        val closed = state(current = 0)
        fake.states.addAll(listOf(before, window, closed))

        val controller = newController()
        controller.start()
        controller.summonHand(0, intArrayOf())

        assertEquals(Triple(DuelController.KIND_SUMMON, 0, 0), fake.actions.first())
        assertEquals(1, fake.aiRespondWindowCalls)
        assertEquals(0, fake.aiRunTurnCalls)
        assertEquals(closed, published.last())
    }

    @Test
    fun `win emits exactly one reward of one card and persists the collection`() {
        fake.rewardsToDraw = intArrayOf(335)
        val before = state(current = 0)
        val duringAi = state(current = 1)
        val won = state(current = 1, over = true, winner = 0)
        fake.states.addAll(listOf(before, duringAi, won, won))

        val controller = newController()
        controller.start()
        controller.endTurn()

        assertEquals(1, rewards.size)
        assertArrayEquals(intArrayOf(335), rewards[0])
        assertEquals(1, fake.drawRewardsCalls)
        assertEquals("reward must come from the active game pool", 0, fake.lastDrawRewardsArgs!!.first)
        assertEquals("a single duel awards 1 card", 1, fake.lastDrawRewardsArgs!!.second)
        // PRESERVE: without the "Full Deck" option the draw stays on the
        // per-game pool (draw_rewards default, core/include/poc/duel/collection.hpp).
        assertFalse("default must be the per-game pool", fake.lastFullDeck)
        assertEquals(listOf(335), fake.collectionAdds)
        assertEquals(1, persisted.size)
        assertArrayEquals(fake.lastCollectionBytes, persisted[0])

        // A late extra action must not grant a second reward.
        controller.endTurn()
        assertEquals(1, rewards.size)
        assertEquals(1, fake.drawRewardsCalls)
    }

    @Test
    fun `loss emits no reward`() {
        fake.rewardsToDraw = intArrayOf(335)
        val before = state(current = 0)
        val duringAi = state(current = 1)
        val lost = state(current = 0, over = true, winner = 1)
        fake.states.addAll(listOf(before, duringAi, lost))

        val controller = newController()
        controller.start()
        controller.endTurn()

        assertTrue(rewards.isEmpty())
        assertEquals(0, fake.drawRewardsCalls)
        assertTrue(persisted.isEmpty())
        assertTrue(published.last().over)
        assertEquals(1, published.last().winner)
    }

    @Test
    fun `illegal action surfaces an error callback instead of an exception`() {
        fake.states.add(state())
        fake.nextActionResult = 2  // WrongPhase ordinal

        val controller = newController()
        controller.start()
        controller.summonHand(3, intArrayOf(0))

        assertEquals(listOf("summon" to 2), illegal)
        // No state published after the rejection: engine state did not change.
        assertEquals(1, published.size)
        assertEquals(0, fake.aiRunTurnCalls)
    }

    @Test
    fun `createDuel failure surfaces onFatal`() {
        fake.createDuelResult = 0L
        newController().start()
        assertEquals(1, fatals.size)
        assertTrue(published.isEmpty())
    }

    // --------------------------------------------------- Main Phase 2 (T4b-3)

    @Test
    fun `enterMain2 submits the enter_main2 action and publishes the main2 state`() {
        val before = state(current = 0)
        val afterMain2 = state(current = 0).copy(phase = "main2")
        fake.states.addAll(listOf(before, afterMain2))

        val controller = newController()
        controller.start()
        controller.enterMain2()

        // FakeEngine records every action(): the intent routes through the
        // same submit() path as the other intents.
        assertEquals(listOf(Triple(DuelController.KIND_ENTER_MAIN2, 0, 0)), fake.actions)
        assertEquals(afterMain2, published.last())
        assertEquals("main2", published.last().phase)
        assertEquals(0, fake.aiRunTurnCalls)
    }

    @Test
    fun `enterMain2 rejection surfaces onIllegal like the other intents`() {
        fake.states.add(state())
        fake.nextActionResult = 2  // WrongPhase ordinal

        val controller = newController()
        controller.start()
        controller.enterMain2()

        assertEquals(listOf("enter_main2" to 2), illegal)
        // No state published after the rejection: engine state did not change.
        assertEquals(1, published.size)
        assertEquals(0, fake.aiRunTurnCalls)
    }

    // ------------------------------------------------------ deck / options wiring

    @Test
    fun `saved valid deck ids route through createDuelFromIds`() {
        fake.states.add(state())
        newController(playerDeckIds = intArrayOf(7, 9, 11)).start()

        assertEquals(1, fake.createDuelFromIdsCalls)
        assertArrayEquals(intArrayOf(7, 9, 11), fake.lastPlayerIds)
        assertEquals("the ydc path must not run", 0, fake.createDuelCalls)
        assertEquals("the AI keeps the random bundle deck", 16, fake.lastAiDeck!!.size)
        assertEquals(5, fake.lastAiLevel)
        assertEquals(1234L, fake.lastSeed)
    }

    @Test
    fun `the fusion deck travels with the saved deck ids`() {
        // S19.7: the Fusion Deck is a separate block; it must reach the
        // engine instead of the empty block the JNI used to pack.
        fake.states.add(state())
        newController(
            playerDeckIds = intArrayOf(7, 9, 11),
            playerFusionIds = intArrayOf(408),
        ).start()

        assertEquals(1, fake.createDuelFromIdsCalls)
        assertArrayEquals(intArrayOf(408), fake.lastPlayerFusionIds)
    }

    @Test
    fun `ai difficulty reaches createDuel through the controller`() {
        fake.states.add(state())
        newController(aiLevel = 9).start()
        assertEquals(9, fake.lastAiLevel)
    }

    @Test
    fun `full deck option reaches the reward draw`() {
        fake.rewardsToDraw = intArrayOf(1)
        val before = state(current = 0, deck = listOf(30, 30))
        val duringAi = state(current = 1, deck = listOf(29, 30))
        val won = state(current = 1, over = true, winner = 0)
        fake.states.addAll(listOf(before, duringAi, won, won))

        val controller = newController(fullDeck = true)
        controller.start()
        controller.endTurn()

        assertEquals(1, fake.drawRewardsCalls)
        assertTrue("Full Deck must widen the reward pool", fake.lastFullDeck)
    }

    @Test
    fun `an invalid saved deck falls back to random creation with the status surfaced`() {
        val poolMasks: Map<Int, Int> = buildMap {
            for (id in 1..40) put(id, 0b111)
            put(101, 0b110)
        }
        val plan = DeckValidator.plan(
            LoadResult.Loaded(DeckModel(DeckModel.FORMAT, "kaiba", listOf(101))),
            "yugi", poolMasks, 0b001,
        )
        assertTrue(plan is PlayerDeckPlan.UseRandom)
        assertNull(plan.ids)
        val notice = (plan as PlayerDeckPlan.UseRandom).notice
        assertNotNull("the rejection must be surfaced to the user", notice)
        assertTrue("notice: $notice", notice!!.contains("#101"))

        fake.states.add(state())
        newController(playerDeckIds = plan.ids).start()

        assertEquals("random fallback must use the ydc path", 1, fake.createDuelCalls)
        assertEquals(0, fake.createDuelFromIdsCalls)
        assertEquals(16, fake.lastPlayerDeck!!.size)
        assertTrue(fatals.isEmpty())
    }

    // ------------------------------------------------------- demo mode (T9a/S9)

    @Test
    fun `demo mode runs the AI step loop and never the touch pump`() {
        fake.rewardsToDraw = intArrayOf(335)
        fake.aiStepResults.add(0)               // first step: the duel is already over
        fake.states.add(state())                // initial publish
        val won = state(current = 1, over = true, winner = 0)
        fake.states.add(won)                    // readState for the Finished event
        fake.states.add(won)                    // controller's final publish

        newController(demo = true).start()

        assertEquals("the demo drives aiStep only", 1, fake.aiStepCalls)
        assertEquals(0, fake.aiRunTurnCalls)
        assertEquals(0, fake.aiRespondWindowCalls)
        assertTrue("no touch actions in demo", fake.actions.isEmpty())
        assertEquals(DemoEvent.Started("yugi", 5), demoEvents.first())
        val finished = demoEvents.filterIsInstance<DemoEvent.Finished>().single()
        assertEquals(DemoEvent.Finished(winner = 0, lp0 = 8000, lp1 = 8000, steps = 0, hitCap = false), finished)
        // The normal reward flow still runs on a demo win (S10 on-device proof).
        assertTrue(published.last().over)
        assertEquals(1, rewards.size)
        assertEquals(listOf(335), fake.collectionAdds)
        assertEquals(1, persisted.size)
    }

    @Test
    fun `demo AI error emits Failed and stops without a reward`() {
        fake.rewardsToDraw = intArrayOf(335)
        fake.aiStepResults.add(1)
        fake.aiStepResults.add(-2)
        fake.states.add(state())  // initial publish only; Failed reads no state

        newController(demo = true).start()

        assertEquals(2, fake.aiStepCalls)
        val failed = demoEvents.filterIsInstance<DemoEvent.Failed>().single()
        assertEquals(DemoEvent.Failed(step = 2, errors = 2), failed)
        assertTrue(rewards.isEmpty())
        assertTrue(fake.collectionAdds.isEmpty())
        assertTrue(published.none { it.over })
    }

    @Test
    fun `demo hitting the cap without a winner grants no reward`() {
        fake.rewardsToDraw = intArrayOf(335)
        repeat(3) { fake.states.add(state()) }  // initial + cap-exit read + final publish

        newController(demo = true, demoStepCap = 3).start()

        val finished = demoEvents.filterIsInstance<DemoEvent.Finished>().single()
        assertTrue(finished.hitCap)
        assertEquals(-1, finished.winner)
        assertEquals(3, finished.steps)
        assertEquals(3, fake.aiStepCalls)
        assertTrue(rewards.isEmpty())
        assertTrue(fake.collectionAdds.isEmpty())
    }

    @Test
    fun `demo=false never calls aiStep`() {
        val before = state(current = 0)
        val duringAi = state(current = 1)
        val afterAi = state(current = 0)
        fake.states.addAll(listOf(before, duringAi, afterAi))

        val controller = newController(demo = false)
        controller.start()
        controller.endTurn()

        assertEquals("the interactive path must not touch aiStep", 0, fake.aiStepCalls)
        assertEquals(1, fake.aiRunTurnCalls)
        assertTrue(demoEvents.isEmpty())
    }

    // ------------------------------------------- starting player (T11b/S11.6)

    @Test
    fun `startingPlayer reaches createDuel through the controller`() {
        fake.states.add(state())
        newController(startingPlayer = 1).start()

        assertEquals(1, fake.createDuelCalls)
        assertEquals("the RPS loser's seat must open the duel", 1, fake.lastStartingPlayer)
    }

    @Test
    fun `startingPlayer reaches createDuelFromIds through the controller`() {
        fake.states.add(state())
        newController(playerDeckIds = intArrayOf(7, 9, 11), startingPlayer = 1).start()

        assertEquals(1, fake.createDuelFromIdsCalls)
        assertEquals(1, fake.lastStartingPlayer)
    }

    @Test
    fun `no_shuffle reaches createDuelFromIds so a verification run is deterministic`() {
        // S21.3: the deck order decides the opening hand only while the
        // engine is told not to shuffle, so the flag must survive the trip
        // from the Activity's extra to the native call.
        fake.states.add(state())
        newController(playerDeckIds = intArrayOf(1003, 556, 560), shuffleDeck = false).start()

        assertEquals(1, fake.createDuelFromIdsCalls)
        assertFalse("no_shuffle must reach the engine", fake.lastShuffle)
    }

    @Test
    fun `every real duel still shuffles`() {
        fake.states.add(state())
        newController(playerDeckIds = intArrayOf(1003, 556, 560)).start()

        assertEquals(1, fake.createDuelFromIdsCalls)
        assertTrue("the default must keep shuffling", fake.lastShuffle)
    }

    @Test
    fun `default startingPlayer is 0 - the previous player-first behavior`() {
        fake.states.add(state())
        newController().start()

        assertEquals("seat 0 must start unless the RPS says otherwise", 0, fake.lastStartingPlayer)
    }

    @Test
    fun `demo path is untouched - the default startingPlayer flows through`() {
        fake.aiStepResults.add(0)  // first step: the duel is already over
        fake.states.add(state())   // initial publish
        val ended = state(current = 0, over = true, winner = -1)
        fake.states.add(ended)     // readState for the Finished event
        fake.states.add(ended)     // controller's final publish

        newController(demo = true).start()

        assertEquals("demo uses the same creation path", 1, fake.createDuelCalls)
        assertEquals(0, fake.lastStartingPlayer)
        assertEquals(1, fake.aiStepCalls)
        assertTrue(fake.actions.isEmpty())
    }

    // ------------------------------------------------- S21.2: fusion

    @Test
    fun `published states carry the engine's fusion options`() {
        // The recipe table lives in the engine, so every published snapshot
        // must already carry the legal fusions - the UI never computes them.
        // S21.5 record: result 408, two HAND materials (slots 1 and 2).
        fake.fusionOptionsResult = intArrayOf(408, 2, 0, 1, 0, 2, 0, 0)
        fake.states.add(state(current = 0))

        val controller = newController()
        controller.start()

        assertEquals(
            listOf(
                FusionOption(
                    408,
                    listOf(FusionMaterial(fromField = false, index = 1),
                           FusionMaterial(fromField = false, index = 2)),
                ),
            ),
            published.single().fusionOptions,
        )
    }

    @Test
    fun `fusion summon goes through the bridge and pumps on success`() {
        val before = state(current = 0)
        val after = state(current = 0)
        fake.states.addAll(listOf(before, after))

        val controller = newController()
        controller.start()
        controller.fusionSummon(408, intArrayOf(0, 1, 0, 2))

        assertEquals(listOf(408 to listOf(0, 1, 0, 2)), fake.fusionSummons)
        // A fusion is a summon: the pump republishes, exactly like every
        // other accepted action (the opponent may get an OnSummon window).
        assertEquals(listOf(before, after), published)
        assertTrue(illegal.isEmpty())
    }

    @Test
    fun `a rejected fusion reports the engine error without pumping`() {
        fake.nextFusionResult = ActionErrors.INVALID_FUSION_MATERIALS
        fake.states.add(state(current = 0))

        val controller = newController()
        controller.start()
        controller.fusionSummon(408, intArrayOf(0, 1, 0, 2))

        assertEquals(
            listOf(DuelController.KIND_FUSION to ActionErrors.INVALID_FUSION_MATERIALS),
            illegal,
        )
        assertEquals("a rejection must not republish", 1, published.size)
    }
}

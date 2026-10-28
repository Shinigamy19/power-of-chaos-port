package com.reaprojects.poc.net

import com.reaprojects.poc.engine.ActionErrors
import com.reaprojects.poc.fake.FakePvpEngine
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Host + guest sessions wired to each other over real loopback TCP
 * (S18/T55). These tests cover the rules that keep a LAN duel honest:
 * one authority, one funnel, seat-correct snapshots, masked hidden cards,
 * silence outside your own turn, and an honest disconnect.
 */
class PvpHostSessionTest {

    private class Harness(
        val engine: FakePvpEngine,
        val host: PvpHostSession,
        val guest: LanGuestSession,
        val hostEvents: LanTest.RecordingListener,
        val guestEvents: LanTest.RecordingListener,
        val guestChannel: JsonLineChannel,
    ) {
        fun close() {
            runCatching { host.shutdown() }
            runCatching { guest.shutdown() }
            guestChannel.close()
        }
    }

    private fun newDuel(startingPlayer: Int = 0, engine: FakePvpEngine = FakePvpEngine()): Harness {
        val (hostChannel, guestChannel) = LanTest.socketPair()
        val hostEvents = LanTest.RecordingListener()
        val guestEvents = LanTest.RecordingListener()
        val host = PvpHostSession(
            engine = engine,
            localDeckIds = LanTest.deck(1, 40),
            peerDeckIds = LanTest.deck(500, 40),
            seed = 1234L,
            startingPlayer = startingPlayer,
            channel = hostChannel,
            deliver = { it.run() },
            listener = hostEvents,
        )
        val guest = LanGuestSession(guestChannel, { it.run() }, guestEvents)
        host.start()
        guest.start()
        return Harness(engine, host, guest, hostEvents, guestEvents, guestChannel)
    }

    @Test
    fun `each side gets the duel from its own seat`() {
        val harness = newDuel()
        try {
            val hostState = harness.hostEvents.awaitState()
            val guestState = harness.guestEvents.awaitState()
            assertNotNull(hostState)
            assertNotNull(guestState)
            assertEquals(0, hostState!!.current)
            assertEquals(1, guestState!!.current)
            assertEquals(5, hostState.hand[0].size)
            assertEquals(5, guestState.hand[0].size)
            // The guest's OWN hand is real; the host's hand ids are masked.
            assertEquals(500, guestState.hand[0][0])
            assertTrue(guestState.hand[1].all { it == 0 })
            assertTrue(hostState.canAct.endTurn)
            assertFalse(guestState.canAct.endTurn)
            assertArrayEquals(LanTest.deck(1, 40), harness.engine.lastSeat0)
            assertArrayEquals(LanTest.deck(500, 40), harness.engine.lastSeat1)
            assertEquals(1234L, harness.engine.lastSeed)
            assertEquals(0, harness.engine.lastStartingPlayer)
        } finally {
            harness.close()
        }
    }

    @Test
    fun `the RPS starting player reaches createPvpDuel`() {
        val harness = newDuel(startingPlayer = 1)
        try {
            val hostState = harness.hostEvents.awaitState()
            val guestState = harness.guestEvents.awaitState()
            assertEquals(1, harness.engine.lastStartingPlayer)
            assertEquals(1, hostState!!.current)
            assertEquals(0, guestState!!.current)
            assertEquals(8000, hostState.lp[0])
        } finally {
            harness.close()
        }
    }

    @Test
    fun `rival face-down identities are masked and own ones are not`() {
        val engine = FakePvpEngine()
        engine.monsters[0][0] = 7
        engine.faceDown[0][0] = true
        engine.monsters[1][0] = 8
        engine.faceDown[1][0] = true
        val harness = newDuel(engine = engine)
        try {
            val hostState = harness.hostEvents.awaitState()!!
            val guestState = harness.guestEvents.awaitState()!!
            // Host view: row 1 is the guest (rival) -> masked; row 0 real.
            assertEquals(7, hostState.mon[0][0]!!.id)
            assertEquals(0, hostState.mon[1][0]!!.id)
            // Guest view: row 0 is itself -> real; row 1 (host) masked.
            assertEquals(8, guestState.mon[0][0]!!.id)
            assertEquals(0, guestState.mon[1][0]!!.id)
            assertTrue(hostState.mon[1][0]!!.down)
        } finally {
            harness.close()
        }
    }

    @Test
    fun `a turn change reaches both screens`() {
        val harness = newDuel()
        try {
            harness.hostEvents.awaitState()
            harness.guestEvents.awaitState()
            harness.host.endTurn()
            val hostAfter = harness.hostEvents.awaitState { it.current == 1 }
            val guestAfter = harness.guestEvents.awaitState { it.current == 0 }
            assertNotNull(hostAfter)
            assertNotNull(guestAfter)
            assertTrue(guestAfter!!.canAct.endTurn)
        } finally {
            harness.close()
        }
    }

    @Test
    fun `a guest intent is applied by the host and broadcast`() {
        val harness = newDuel()
        try {
            harness.hostEvents.awaitState()
            harness.guestEvents.awaitState()
            harness.host.endTurn()
            assertNotNull(harness.guestEvents.awaitState { it.current == 0 })

            harness.guest.summonHand(0, intArrayOf())
            val guestAfter = harness.guestEvents.awaitState { it.mon[0].any { m -> m != null } }
            val hostAfter = harness.hostEvents.awaitState { it.mon[1].any { m -> m != null } }
            assertNotNull(guestAfter)
            assertNotNull(hostAfter)
            assertEquals(500, guestAfter!!.mon[0].firstNotNullOf { it }.id)
            assertEquals("summon", harness.engine.actions.last().first)
            assertNotNull(harness.engine.monsters[1][0])
        } finally {
            harness.close()
        }
    }

    @Test
    fun `an out-of-turn guest action is refused and the engine never moves`() {
        val harness = newDuel(startingPlayer = 0)
        try {
            harness.hostEvents.awaitState()
            harness.guestEvents.awaitState()
            // Bypass the guest's local guard to prove the HOST is the wall.
            harness.guestChannel.send(LanMessage.Act("end_turn", 0, 0))
            val refusal = harness.guestEvents.awaitIllegal()
            assertNotNull(refusal)
            assertEquals("end_turn", refusal!!.first)
            assertEquals(ActionErrors.WRONG_PHASE, refusal.second)
            assertTrue(harness.engine.actions.isEmpty())
        } finally {
            harness.close()
        }
    }

    @Test
    fun `an out-of-turn host action is refused locally`() {
        val harness = newDuel()
        try {
            harness.hostEvents.awaitState()
            harness.guestEvents.awaitState()
            harness.host.endTurn()
            assertNotNull(harness.hostEvents.awaitState { it.current == 1 })

            harness.host.endTurn()
            val refusal = harness.hostEvents.awaitIllegal()
            assertNotNull(refusal)
            assertEquals(ActionErrors.WRONG_PHASE, refusal!!.second)
        } finally {
            harness.close()
        }
    }

    @Test
    fun `engine rejections reach the guest and it can keep playing`() {
        val harness = newDuel()
        try {
            harness.hostEvents.awaitState()
            harness.guestEvents.awaitState()
            harness.host.endTurn()
            assertNotNull(harness.guestEvents.awaitState { it.current == 0 })

            harness.engine.nextFailure = ActionErrors.WRONG_PHASE
            harness.guest.summonHand(0, intArrayOf())
            val rejection = harness.guestEvents.awaitIllegal()
            assertNotNull(rejection)
            assertEquals("summon", rejection!!.first)
            assertEquals(ActionErrors.WRONG_PHASE, rejection.second)

            // The pending flag must be cleared by the refusal: the guest acts again.
            harness.guest.endTurn()
            assertNotNull(harness.hostEvents.awaitState { it.current == 0 })
        } finally {
            harness.close()
        }
    }

    @Test
    fun `a window nobody can answer is auto-closed`() {
        val engine = FakePvpEngine()
        engine.windowOpen = true
        engine.windowOwner = 1
        engine.windowZones = emptyList()
        val harness = newDuel(engine = engine)
        try {
            val hostState = harness.hostEvents.awaitState()!!
            assertFalse(hostState.window.open)
            assertTrue(engine.actions.any { it.first == "resolve_window" })
        } finally {
            harness.close()
        }
    }

    @Test
    fun `LAN duels end without a collection reward`() {
        val harness = newDuel()
        try {
            harness.hostEvents.awaitState()
            harness.guestEvents.awaitState()
            harness.engine.lp[1] = 500
            harness.host.attack(0, -1)
            val hostEnd = harness.hostEvents.awaitState { it.over }
            val guestEnd = harness.guestEvents.awaitState { it.over }
            assertNotNull(hostEnd)
            assertNotNull(guestEnd)
            assertEquals(0, hostEnd!!.winner)
            assertEquals(1, guestEnd!!.winner)
            assertNull(harness.hostEvents.rewards.poll())
            assertNull(harness.guestEvents.rewards.poll())
        } finally {
            harness.close()
        }
    }

    @Test
    fun `leaving the duel tells the peer`() {
        val harness = newDuel()
        try {
            harness.hostEvents.awaitState()
            harness.guestEvents.awaitState()
            harness.host.shutdown()
            val notice = harness.guestEvents.awaitFatal()
            assertNotNull(notice)
            assertTrue(notice!!.contains("anfitrión"))
        } finally {
            harness.close()
        }
    }

    @Test
    fun `a dropped peer is reported to the host`() {
        val harness = newDuel()
        try {
            harness.hostEvents.awaitState()
            harness.guestEvents.awaitState()
            harness.guestChannel.close()
            val notice = harness.hostEvents.awaitFatal(5_000)
            assertNotNull(notice)
            assertTrue(notice!!.contains("desconect") || notice.contains("conexión"))
        } finally {
            harness.close()
        }
    }
}

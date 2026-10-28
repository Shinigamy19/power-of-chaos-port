package com.reaprojects.poc.net

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.net.ServerSocket
import java.util.concurrent.LinkedBlockingQueue
import kotlin.concurrent.thread

/**
 * Lobby negotiation over REAL loopback sockets (S18/T55): the two phones
 * run exactly this code, so the handshake (game match, deck validation,
 * starting player, peer name) is exercised end to end.
 */
class LanLobbyTest {

    @Test
    fun `host and guest negotiate a deal`() {
        val server = ServerSocket(0).apply { soTimeout = 5_000 }
        val hostResult = LinkedBlockingQueue<Any>()
        val worker = thread(name = "lobby-host") {
            hostResult.add(
                runCatching {
                    LanLobby.host(
                        server = server,
                        game = "yugi",
                        localName = "Anfitrión",
                        localDeck = LanTest.deck(1, 40),
                        seed = 987_654_321_012_345_678L,
                        startingPlayer = 1,
                        validatePeerDeck = { null },
                    )
                }.getOrElse { it },
            )
        }
        try {
            val guestDeal = LanLobby.join(
                host = "127.0.0.1",
                port = server.localPort,
                game = "yugi",
                localName = "Invitado",
                localDeck = LanTest.deck(500, 40),
            )
            val hostOutcome = hostResult.poll(5, java.util.concurrent.TimeUnit.SECONDS)
            worker.join(2_000)
            assertTrue("host failed: $hostOutcome", hostOutcome is LanHandoff.Deal)
            val hostDeal = hostOutcome as LanHandoff.Deal

            assertEquals(LanRole.HOST, hostDeal.role)
            assertEquals("Invitado", hostDeal.peerName)
            assertEquals(987_654_321_012_345_678L, hostDeal.seed)
            assertEquals(1, hostDeal.startingPlayer)
            assertArrayEquals(LanTest.deck(1, 40), hostDeal.localDeck)
            assertArrayEquals(LanTest.deck(500, 40), hostDeal.peerDeck)

            assertEquals(LanRole.GUEST, guestDeal.role)
            assertEquals("Anfitrión", guestDeal.peerName)
            assertEquals(987_654_321_012_345_678L, guestDeal.seed)
            assertEquals(1, guestDeal.startingPlayer)
            assertArrayEquals(LanTest.deck(500, 40), guestDeal.localDeck)

            hostDeal.close()
            guestDeal.close()
        } finally {
            runCatching { server.close() }
            worker.join(2_000)
        }
    }

    @Test
    fun `host rejects an invalid peer deck and the guest sees why`() {
        val server = ServerSocket(0).apply { soTimeout = 5_000 }
        val hostResult = LinkedBlockingQueue<Any>()
        val rejection = "El mazo tiene 2 cartas; se requieren entre 40 y 60."
        val worker = thread(name = "lobby-host") {
            hostResult.add(
                runCatching {
                    LanLobby.host(
                        server = server,
                        game = "yugi",
                        localName = "Anfitrión",
                        localDeck = LanTest.deck(1, 40),
                        seed = 1L,
                        startingPlayer = 0,
                        validatePeerDeck = { rejection },
                    )
                }.getOrElse { it },
            )
        }
        try {
            LanLobby.join(
                host = "127.0.0.1",
                port = server.localPort,
                game = "yugi",
                localName = "Invitado",
                localDeck = LanTest.deck(500, 2),
            )
            fail("expected the host to reject the deck")
        } catch (e: LanLobbyException) {
            assertTrue("message was: ${e.message}", e.message!!.contains(rejection))
        } finally {
            runCatching { server.close() }
            worker.join(2_000)
        }
        val hostOutcome = hostResult.poll(1, java.util.concurrent.TimeUnit.SECONDS)
        assertTrue("host should fail too, got $hostOutcome", hostOutcome is LanLobbyException)
    }

    @Test
    fun `game mismatch is rejected with both names`() {
        val server = ServerSocket(0).apply { soTimeout = 5_000 }
        val worker = thread(name = "lobby-host") {
            runCatching {
                LanLobby.host(
                    server = server,
                    game = "yugi",
                    localName = "Anfitrión",
                    localDeck = LanTest.deck(1, 40),
                    seed = 1L,
                    startingPlayer = 0,
                    validatePeerDeck = { null },
                )
            }
        }
        try {
            LanLobby.join(
                host = "127.0.0.1",
                port = server.localPort,
                game = "kaiba",
                localName = "Invitado",
                localDeck = LanTest.deck(500, 40),
            )
            fail("expected a game mismatch rejection")
        } catch (e: LanLobbyException) {
            assertNotNull(e.message)
            assertTrue(e.message!!.contains("yugi"))
            assertTrue(e.message!!.contains("kaiba"))
        } finally {
            runCatching { server.close() }
            worker.join(2_000)
        }
    }

    @Test
    fun `joining a dead port fails with the address in the message`() {
        val port = ServerSocket(0).use { it.localPort }
        try {
            LanLobby.join("127.0.0.1", port, "yugi", "Invitado", LanTest.deck(500, 40))
            fail("expected a connection failure")
        } catch (e: LanLobbyException) {
            assertTrue(e.message!!.contains("127.0.0.1:$port"))
        }
    }
}

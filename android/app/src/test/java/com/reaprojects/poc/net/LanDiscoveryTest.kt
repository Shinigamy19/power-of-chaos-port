package com.reaprojects.poc.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.DatagramSocket
import java.net.InetAddress

/**
 * UDP discovery (S18/T55): the responder answers a probe with its name,
 * game and duel port so the guest can pick a host from a list instead of
 * typing an IP. Exercised over loopback datagrams.
 */
class LanDiscoveryTest {

    @Test
    fun `reply round trips through the wire format`() {
        val info = LanHostInfo("192.168.0.7", "Teléfono de Eros", "kaiba", 47821)
        val decoded = LanDiscoveryProtocol.decodeReply(
            LanDiscoveryProtocol.encodeReply(info),
            "192.168.0.7",
        )
        assertEquals(info, decoded)
    }

    @Test
    fun `only well formed host replies are accepted`() {
        assertNull(LanDiscoveryProtocol.decodeReply(LanDefaults.PROBE, "127.0.0.1"))
        assertNull(LanDiscoveryProtocol.decodeReply("""{"t":"poc-host","v":2}""", "127.0.0.1"))
        assertNull(LanDiscoveryProtocol.decodeReply("""{"t":"other","v":1}""", "127.0.0.1"))
        assertNull(LanDiscoveryProtocol.decodeReply("garbage", "127.0.0.1"))
        assertTrue(LanDiscoveryProtocol.isProbe(LanDefaults.PROBE))
    }

    @Test
    fun `a probe is answered on loopback`() {
        val port = freeUdpPort()
        val responder = DiscoveryResponder(
            discoveryPort = port,
            game = "yugi",
            name = "Anfitrión Eros",
            duelPort = LanDefaults.DUEL_PORT,
        )
        responder.start()
        try {
            val found = DiscoveryScanner.scan(
                timeoutMs = 1_200,
                discoveryPort = port,
                targets = listOf(InetAddress.getLoopbackAddress()),
            )
            assertTrue("expected one host, got $found", found.size == 1)
            val info = found.first()
            assertEquals("Anfitrión Eros", info.name)
            assertEquals("yugi", info.game)
            assertEquals(LanDefaults.DUEL_PORT, info.port)
            assertNotNull(info.address)
        } finally {
            responder.close()
        }
    }

    @Test
    fun `a closed responder leaves the scan empty`() {
        val port = freeUdpPort()
        val responder = DiscoveryResponder(port, "yugi", "Nadie", LanDefaults.DUEL_PORT)
        responder.start()
        responder.close()
        val found = DiscoveryScanner.scan(
            timeoutMs = 400,
            discoveryPort = port,
            targets = listOf(InetAddress.getLoopbackAddress()),
        )
        assertTrue("expected no hosts, got $found", found.isEmpty())
    }

    private fun freeUdpPort(): Int = DatagramSocket(0).use { it.localPort }
}

package com.reaprojects.poc.net

import com.reaprojects.poc.engine.MiniJson
import java.io.Closeable
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.nio.charset.StandardCharsets

/** Ports used by LAN play. The duel socket and discovery are separate. */
object LanDefaults {
    const val DUEL_PORT = 47821
    const val DISCOVERY_PORT = 47822

    /** Set by tests/lobby to keep two devices apart when needed. */
    const val PROBE = "POC_LAN_PROBE 1"
}

/**
 * UDP discovery (S18/T55) so the guest does not have to read an IP off the
 * other phone: the host answers probes on [LanDefaults.DISCOVERY_PORT] and
 * the guest broadcasts one and lists the replies.
 *
 * Wire format (UDP datagrams, UTF-8, tiny JSON so names with spaces work):
 * - probe:  `POC_LAN_PROBE 1`
 * - reply:  `{"t":"poc-host","v":1,"name":"...","game":"yugi","port":47821}`
 *
 * Discovery is a CONVENIENCE only. Manual IP entry in the lobby is the
 * guaranteed path (hotspots, VPNs and firewalled networks often drop
 * broadcasts), so a failed scan never blocks a connection.
 */
data class LanHostInfo(
    val address: String,
    val name: String,
    val game: String,
    val port: Int,
    /** Set when the entry is a room on a relay server: join with `?role=guest&code=`. */
    val code: String? = null,
) {
    val label: String get() = "$name · $game · $address:$port"
}

object LanDiscoveryProtocol {

    fun encodeReply(info: LanHostInfo): String = MiniJson.write(
        linkedMapOf(
            "t" to "poc-host",
            "v" to 1,
            "name" to info.name,
            "game" to info.game,
            "port" to info.port,
        ),
    )

    /** Returns the parsed reply with [address] filled in, or null if not ours. */
    fun decodeReply(payload: String, address: String): LanHostInfo? {
        val text = payload.trim()
        if (!text.startsWith("{")) return null
        val root = runCatching { MiniJson.parse(text) as? Map<*, *> }.getOrNull() ?: return null
        if (root["t"] != "poc-host") return null
        if ((root["v"] as? Number)?.toInt() != 1) return null
        val name = root["name"] as? String ?: return null
        val game = root["game"] as? String ?: return null
        val port = (root["port"] as? Number)?.toInt() ?: return null
        if (port !in 1..65535) return null
        return LanHostInfo(address = address, name = name, game = game, port = port)
    }

    fun isProbe(payload: String): Boolean = payload.trim() == LanDefaults.PROBE
}

/**
 * Answers discovery probes while the host lobby waits. One daemon thread,
 * owned by the lobby; [close] unblocks the receive and exits.
 */
class DiscoveryResponder(
    private val discoveryPort: Int,
    private val game: String,
    private val name: String,
    private val duelPort: Int,
) : Closeable {

    private val socket = DatagramSocket(null).apply {
        reuseAddress = true
        bind(InetSocketAddress(discoveryPort))
    }
    private var thread: Thread? = null

    @Volatile
    private var closed = false

    fun start() {
        if (thread != null) return
        thread = Thread({ loop() }, "lan-discovery").apply {
            isDaemon = true
            start()
        }
    }

    private fun loop() {
        val buffer = ByteArray(512)
        while (!closed) {
            val packet = DatagramPacket(buffer, buffer.size)
            val received = runCatching { socket.receive(packet) }.isSuccess
            if (!received) {
                if (closed) return
                continue
            }
            val payload = String(packet.data, packet.offset, packet.length, StandardCharsets.UTF_8)
            if (!LanDiscoveryProtocol.isProbe(payload)) continue
            val reply = LanDiscoveryProtocol.encodeReply(
                LanHostInfo(address = packet.address.hostAddress ?: "", name = name, game = game, port = duelPort),
            )
            val bytes = reply.toByteArray(StandardCharsets.UTF_8)
            runCatching { socket.send(DatagramPacket(bytes, bytes.size, packet.address, packet.port)) }
        }
    }

    override fun close() {
        if (closed) return
        closed = true
        runCatching { socket.close() }
        thread?.join(400)
    }
}

/**
 * One-shot scan for hosts. Returns what answered within [timeoutMs];
 * deduplicated by address+port and sorted by address.
 */
object DiscoveryScanner {

    fun scan(
        timeoutMs: Long = 1200,
        discoveryPort: Int = LanDefaults.DISCOVERY_PORT,
        targets: List<InetAddress>? = null,
    ): List<LanHostInfo> {
        val found = LinkedHashMap<String, LanHostInfo>()
        val socket = runCatching { DatagramSocket() }.getOrNull() ?: return emptyList()
        try {
            socket.broadcast = true
            socket.soTimeout = 200
            val probe = LanDefaults.PROBE.toByteArray(StandardCharsets.UTF_8)
            for (target in targets ?: defaultTargets()) {
                runCatching { socket.send(DatagramPacket(probe, probe.size, target, discoveryPort)) }
            }
            val deadline = System.currentTimeMillis() + timeoutMs
            val buffer = ByteArray(512)
            while (System.currentTimeMillis() < deadline) {
                val packet = DatagramPacket(buffer, buffer.size)
                val ok = runCatching { socket.receive(packet) }.isSuccess
                if (!ok) continue
                val payload = String(packet.data, packet.offset, packet.length, StandardCharsets.UTF_8)
                val info = LanDiscoveryProtocol.decodeReply(payload, packet.address.hostAddress ?: "") ?: continue
                found["${info.address}:${info.port}"] = info
            }
        } finally {
            runCatching { socket.close() }
        }
        return found.values.sortedBy { it.address }
    }

    internal fun defaultTargets(): List<InetAddress> {
        val targets = mutableListOf<InetAddress>()
        runCatching { targets += InetAddress.getByName("255.255.255.255") }
        // Loopback keeps the scan useful on an emulator/hotspot-less device.
        runCatching { targets += InetAddress.getLoopbackAddress() }
        // Some systems do not send 255.255.255.255 out of every interface (the reference aims at each
        // private network's own broadcast address too).
        runCatching {
            for (nic in java.net.NetworkInterface.getNetworkInterfaces()) {
                if (!nic.isUp || nic.isLoopback) continue
                for (address in nic.interfaceAddresses) {
                    address.broadcast?.let { if (it !in targets) targets += it }
                }
            }
        }
        return targets
    }
}

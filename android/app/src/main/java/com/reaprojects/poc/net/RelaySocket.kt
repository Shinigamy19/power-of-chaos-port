package com.reaprojects.poc.net

import com.reaprojects.poc.engine.MiniJson
import java.io.BufferedInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/**
 * A WebSocket to the room relay (`power-of-chaos-server`) dressed as a [Socket], so the lobby
 * and the sessions keep talking line-delimited JSON through [JsonLineChannel] unchanged: every
 * text frame in is one line, every line out is one text frame.
 *
 * The relay's own control frames (`room`, `peer`) never reach the reader; [awaitPeer] and
 * [code] expose them. Only `ws://` is spoken here: `wss://` for online play still needs TLS.
 */
class RelaySocket private constructor(private val raw: Socket, private val input: BufferedInputStream) : Socket() {

    @Volatile
    var code: String? = null
        private set

    @Volatile
    private var peerName: String? = null
    private var pending = ByteArray(0)
    private var pendingAt = 0
    private val random = SecureRandom()

    @Volatile
    private var closedFlag = false

    // ---- frames ------------------------------------------------------------------------------

    private fun readFully(buffer: ByteArray, count: Int) {
        var done = 0
        while (done < count) {
            val n = input.read(buffer, done, count - done)
            if (n < 0) throw IOException("relay closed")
            done += n
        }
    }

    /** One frame: its opcode and payload. */
    private fun readFrame(): Pair<Int, ByteArray> {
        val head = ByteArray(2)
        readFully(head, 2)
        val opcode = head[0].toInt() and 0x0f
        var length = (head[1].toInt() and 0x7f).toLong()
        if (length == 126L) {
            val ext = ByteArray(2)
            readFully(ext, 2)
            length = (((ext[0].toInt() and 255) shl 8) or (ext[1].toInt() and 255)).toLong()
        } else if (length == 127L) {
            val ext = ByteArray(8)
            readFully(ext, 8)
            length = ext.fold(0L) { acc, b -> (acc shl 8) or (b.toLong() and 255) }
        }
        if (length > LanMessage.MAX_LINE) throw LanProtocolException("relay frame too large")
        val payload = ByteArray(length.toInt())
        readFully(payload, payload.size)
        return opcode to payload
    }

    /** Next data line as bytes plus newline, or null when the relay closed. Control frames are absorbed. */
    private fun nextLine(): ByteArray? {
        while (true) {
            val (opcode, payload) = try {
                readFrame()
            } catch (e: IOException) {
                if (e is SocketTimeoutException) throw e
                return null
            }
            when (opcode) {
                OP_TEXT -> {
                    val text = String(payload, Charsets.UTF_8)
                    if (absorbControl(text)) continue
                    return (text + "\n").toByteArray(Charsets.UTF_8)
                }
                OP_PING -> sendFrame(OP_PONG, payload)
                OP_CLOSE -> return null
            }
        }
    }

    private fun absorbControl(text: String): Boolean {
        if (!text.startsWith("{\"t\":\"room\"") && !text.startsWith("{\"t\":\"peer\"")) return false
        val root = runCatching { MiniJson.parse(text) as? Map<*, *> }.getOrNull() ?: return false
        when (root["t"]) {
            "room" -> code = root["code"] as? String
            "peer" -> peerName = (root["name"] as? String) ?: ""
        }
        return true
    }

    /** Client frames are masked (RFC 6455). */
    private fun sendFrame(opcode: Int, payload: ByteArray) {
        val head = java.io.ByteArrayOutputStream()
        head.write(0x80 or opcode)
        when {
            payload.size < 126 -> head.write(0x80 or payload.size)
            payload.size < 65536 -> {
                head.write(0x80 or 126)
                head.write(payload.size shr 8)
                head.write(payload.size and 255)
            }
            else -> throw IOException("relay frame too large")
        }
        val mask = ByteArray(4).also { random.nextBytes(it) }
        head.write(mask)
        val masked = ByteArray(payload.size) { (payload[it].toInt() xor mask[it and 3].toInt()).toByte() }
        synchronized(raw) {
            raw.getOutputStream().write(head.toByteArray() + masked)
            raw.getOutputStream().flush()
        }
    }

    /** The host waits here for the guest: the relay sends `peer` when one joins. Returns its name. */
    fun awaitPeer(timeoutMs: Int): String {
        raw.soTimeout = timeoutMs
        try {
            while (peerName == null) {
                val (opcode, payload) = readFrame()
                when (opcode) {
                    OP_TEXT -> {
                        val text = String(payload, Charsets.UTF_8)
                        // Data cannot precede `peer`, but keep it rather than lose it.
                        if (!absorbControl(text)) pending += (text + "\n").toByteArray(Charsets.UTF_8)
                    }
                    OP_PING -> sendFrame(OP_PONG, payload)
                    OP_CLOSE -> throw IOException("relay closed")
                }
            }
        } finally {
            raw.soTimeout = 0
        }
        return peerName ?: ""
    }

    // ---- Socket surface used by JsonLineChannel and LanLobby ---------------------------------

    private val stream = object : InputStream() {
        override fun read(): Int {
            val one = ByteArray(1)
            return if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 255
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (pendingAt >= pending.size) {
                pending = nextLine() ?: return -1
                pendingAt = 0
            }
            val n = minOf(len, pending.size - pendingAt)
            System.arraycopy(pending, pendingAt, b, off, n)
            pendingAt += n
            return n
        }
    }

    private val lines = java.io.ByteArrayOutputStream()
    private val sink = object : OutputStream() {
        override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)

        override fun write(b: ByteArray, off: Int, len: Int) {
            if (closedFlag) throw IOException("relay closed")
            lines.write(b, off, len)
            val all = lines.toByteArray()
            var start = 0
            for (i in all.indices) {
                if (all[i] == '\n'.code.toByte()) {
                    var end = i
                    if (end > start && all[end - 1] == '\r'.code.toByte()) end--
                    sendFrame(OP_TEXT, all.copyOfRange(start, end))
                    start = i + 1
                }
            }
            lines.reset()
            if (start < all.size) lines.write(all, start, all.size - start)
        }
    }

    override fun getInputStream(): InputStream = stream
    override fun getOutputStream(): OutputStream = sink
    override fun isConnected(): Boolean = raw.isConnected
    override fun isClosed(): Boolean = closedFlag || raw.isClosed
    override fun isOutputShutdown(): Boolean = raw.isOutputShutdown
    override fun setSoTimeout(timeout: Int) { raw.soTimeout = timeout }
    override fun getSoTimeout(): Int = raw.soTimeout
    override fun setTcpNoDelay(on: Boolean) { raw.tcpNoDelay = on }
    override fun setKeepAlive(on: Boolean) { raw.keepAlive = on }

    override fun close() {
        if (closedFlag) return
        closedFlag = true
        runCatching { sendFrame(OP_CLOSE, ByteArray(0)) }
        runCatching { raw.close() }
    }

    companion object {
        private const val OP_TEXT = 1
        private const val OP_CLOSE = 8
        private const val OP_PING = 9
        private const val OP_PONG = 10
        const val DEFAULT_PORT = 47830
        const val DISCOVERY_PORT = 47831
        const val PROBE = "POC_RELAY_PROBE 1"
        private const val GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"

        private fun enc(value: String) = URLEncoder.encode(value, "UTF-8")

        /** Opens the WebSocket `/room?...`; [code] null for a host that wants a generated one. */
        fun open(
            host: String,
            port: Int,
            role: String,
            game: String,
            name: String,
            code: String? = null,
            connectTimeoutMs: Int = LanLobby.CONNECT_TIMEOUT_MS,
        ): RelaySocket {
            val raw = RelayTransport.connect(host, port, connectTimeoutMs)
            try {
                raw.soTimeout = connectTimeoutMs
                val keyBytes = ByteArray(16).also { SecureRandom().nextBytes(it) }
                val key = Base64.getEncoder().encodeToString(keyBytes)
                val query = "role=$role&game=${enc(game)}&name=${enc(name)}" + (code?.let { "&code=${enc(it)}" } ?: "")
                raw.getOutputStream().write(
                    ("GET /room?$query HTTP/1.1\r\nHost: $host:$port\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n" +
                        "Sec-WebSocket-Key: $key\r\nSec-WebSocket-Version: 13\r\n\r\n").toByteArray(),
                )
                raw.getOutputStream().flush()
                val input = BufferedInputStream(raw.getInputStream())
                val head = StringBuilder()
                while (!head.endsWith("\r\n\r\n")) {
                    val b = input.read()
                    if (b < 0 || head.length > 4096) throw IOException("el servidor de salas cerró la conexión")
                    head.append(b.toChar())
                }
                if (!head.startsWith("HTTP/1.1 101")) throw IOException("el servidor de salas rechazó la conexión")
                val expected = Base64.getEncoder()
                    .encodeToString(MessageDigest.getInstance("SHA-1").digest((key + GUID).toByteArray()))
                if (!head.contains(expected)) throw IOException("respuesta inválida del servidor de salas")
                raw.soTimeout = 0
                return RelaySocket(raw, input)
            } catch (e: Exception) {
                runCatching { raw.close() }
                throw LanLobbyException("No se pudo entrar al servidor de salas $host:$port (${e.message}).")
            }
        }
    }
}

/** Finding relay servers and the rooms waiting on them. */
object RelayDirectory {

    /** Relays that answer the UDP probe within [timeoutMs]: `address to port`. */
    fun probe(timeoutMs: Int = 400): List<Pair<String, Int>> {
        val found = LinkedHashSet<Pair<String, Int>>()
        val socket = runCatching { java.net.DatagramSocket() }.getOrNull() ?: return emptyList()
        try {
            socket.broadcast = true
            socket.soTimeout = 150
            val probe = RelaySocket.PROBE.toByteArray()
            for (target in DiscoveryScanner.defaultTargets()) {
                runCatching { socket.send(java.net.DatagramPacket(probe, probe.size, target, RelaySocket.DISCOVERY_PORT)) }
            }
            val deadline = System.currentTimeMillis() + timeoutMs
            val buffer = ByteArray(256)
            while (System.currentTimeMillis() < deadline) {
                val packet = java.net.DatagramPacket(buffer, buffer.size)
                if (runCatching { socket.receive(packet) }.isFailure) continue
                val reply = runCatching {
                    MiniJson.parse(String(packet.data, 0, packet.length)) as? Map<*, *>
                }.getOrNull() ?: continue
                val port = (reply["port"] as? Number)?.toInt() ?: continue
                if (reply["t"] == "poc-relay") found += (packet.address.hostAddress ?: continue) to port
            }
        } finally {
            runCatching { socket.close() }
        }
        return found.toList()
    }

    /** Rooms waiting for a guest on one relay, as joinable sessions. */
    fun rooms(host: String, port: Int, game: String): List<LanHostInfo> = runCatching {
        // A plain socket: the app's network policy blocks cleartext HttpURLConnection, and this
        // is one GET to a LAN relay.
        val body = RelayTransport.connect(host, port, 400).use { socket ->
            socket.soTimeout = 600
            socket.getOutputStream().write(
                ("GET /rooms?game=${URLEncoder.encode(game, "UTF-8")} HTTP/1.1\r\n" +
                    "Host: $host:$port\r\nConnection: close\r\n\r\n").toByteArray(),
            )
            socket.getOutputStream().flush()
            socket.getInputStream().readBytes().toString(Charsets.UTF_8).substringAfter("\r\n\r\n")
        }
        (MiniJson.parse(body) as? List<*>).orEmpty().mapNotNull { item ->
            val room = item as? Map<*, *> ?: return@mapNotNull null
            LanHostInfo(
                address = host,
                name = (room["name"] as? String).orEmpty().ifBlank { "?" },
                game = (room["game"] as? String).orEmpty(),
                port = port,
                code = room["code"] as? String ?: return@mapNotNull null,
            )
        }
    }.getOrDefault(emptyList())
}

/**
 * Port 443 means a public room server behind TLS (`wss://` / `https://`); every other port is
 * the plain LAN relay. Certificates are checked by the platform, never trusted blindly.
 */
internal object RelayTransport {
    const val TLS_PORT = 443

    fun connect(host: String, port: Int, timeoutMs: Int): Socket {
        val plain = Socket()
        plain.connect(InetSocketAddress(host, port), timeoutMs)
        if (port != TLS_PORT) return plain
        val factory = javax.net.ssl.SSLSocketFactory.getDefault() as javax.net.ssl.SSLSocketFactory
        val tls = factory.createSocket(plain, host, port, true) as javax.net.ssl.SSLSocket
        tls.soTimeout = timeoutMs
        tls.startHandshake()
        return tls
    }
}

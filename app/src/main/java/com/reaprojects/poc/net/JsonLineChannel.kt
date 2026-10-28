package com.reaprojects.poc.net

import java.io.Closeable
import java.io.IOException
import java.io.OutputStream
import java.net.Socket
import java.nio.charset.StandardCharsets

/**
 * A TCP socket speaking the line-delimited JSON protocol (S18/T55).
 *
 * Reads are single-consumer (one reader thread per session); writes are
 * serialized on an internal lock so the UI executor, the reader thread and
 * a lobby thread can all send safely. A read that exceeds
 * [LanMessage.MAX_LINE] throws instead of buffering without bound.
 */
class JsonLineChannel(private val socket: Socket) : Closeable {

    private val input = socket.getInputStream().buffered()
    private val output: OutputStream = socket.getOutputStream()
    private val writeLock = Any()

    @Volatile
    var closed: Boolean = false
        private set

    /** Next line without its newline, or null at EOF. */
    fun readLine(): String? {
        val buffer = ArrayList<Byte>(256)
        while (true) {
            val next = input.read()
            if (next < 0) {
                if (buffer.isEmpty()) return null
                return String(buffer.toByteArray(), StandardCharsets.UTF_8)
            }
            if (next == '\n'.code) {
                if (buffer.isNotEmpty() && buffer.last() == '\r'.code.toByte()) buffer.removeAt(buffer.size - 1)
                return String(buffer.toByteArray(), StandardCharsets.UTF_8)
            }
            if (buffer.size >= LanMessage.MAX_LINE) {
                throw LanProtocolException("línea de red demasiado larga (> ${LanMessage.MAX_LINE} bytes)")
            }
            buffer.add(next.toByte())
        }
    }

    fun writeLine(line: String) {
        val bytes = (line + "\n").toByteArray(StandardCharsets.UTF_8)
        synchronized(writeLock) {
            if (closed) throw IOException("canal LAN cerrado")
            output.write(bytes)
            output.flush()
        }
    }

    fun send(message: LanMessage) = writeLine(LanProtocol.encode(message))

    fun receive(): LanMessage? = readLine()?.let(LanProtocol::decode)

    /** True while the socket looks usable for both directions. */
    fun alive(): Boolean = !closed && socket.isConnected && !socket.isClosed && !socket.isOutputShutdown

    override fun close() {
        if (closed) return
        closed = true
        runCatching { socket.close() }
    }
}

package com.reaprojects.poc.net

import java.io.InputStream
import java.net.ServerSocket
import java.security.MessageDigest
import java.util.Base64
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Test

/** RelaySocket against a minimal in-test WebSocket peer (the real relay is covered by its own tests). */
class RelaySocketTest {

    private fun readHeaders(input: InputStream): String {
        val head = StringBuilder()
        while (!head.endsWith("\r\n\r\n")) head.append(input.read().toChar())
        return head.toString()
    }

    private fun serverFrame(text: String): ByteArray {
        val body = text.toByteArray()
        val head = if (body.size < 126) byteArrayOf(0x81.toByte(), body.size.toByte())
        else byteArrayOf(0x81.toByte(), 126, (body.size shr 8).toByte(), (body.size and 255).toByte())
        return head + body
    }

    /** Reads one masked client frame and returns its text. */
    private fun clientText(input: InputStream): String {
        input.read()
        var length = input.read() and 0x7f
        if (length == 126) length = (input.read() shl 8) or input.read()
        val mask = ByteArray(4) { input.read().toByte() }
        return String(ByteArray(length) { (input.read() xor mask[it and 3].toInt()).toByte() })
    }

    @Test
    fun `lines out are masked frames and frames in are lines, control frames are absorbed`() {
        val server = ServerSocket(0)
        var received = ""
        val peer = thread {
            server.accept().use { s ->
                val key = Regex("Sec-WebSocket-Key: (.+)\r\n").find(readHeaders(s.getInputStream()))!!.groupValues[1]
                val accept = Base64.getEncoder().encodeToString(
                    MessageDigest.getInstance("SHA-1").digest((key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").toByteArray()),
                )
                s.getOutputStream().write(
                    "HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: $accept\r\n\r\n".toByteArray(),
                )
                s.getOutputStream().write(serverFrame("""{"t":"room","code":"ABCD"}"""))
                s.getOutputStream().write(serverFrame("""{"t":"peer","name":"Ana"}"""))
                received = clientText(s.getInputStream())
                s.getOutputStream().write(serverFrame("x".repeat(300)))
            }
        }
        val socket = RelaySocket.open("127.0.0.1", server.localPort, "host", "yugi", "Eros")
        assertEquals("Ana", socket.awaitPeer(2000))
        assertEquals("ABCD", socket.code)
        val channel = JsonLineChannel(socket)
        channel.writeLine("""{"t":"hello"}""")
        assertEquals("x".repeat(300), channel.readLine())
        peer.join(2000)
        assertEquals("""{"t":"hello"}""", received)
        channel.close()
        server.close()
    }
}

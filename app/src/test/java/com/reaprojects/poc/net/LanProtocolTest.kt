package com.reaprojects.poc.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** LAN protocol v1 (S18/T55): every message must survive the wire intact. */
class LanProtocolTest {

    @Test
    fun `hello round trips including deck ids`() {
        val message = LanMessage.Hello(
            version = LanMessage.VERSION,
            game = "kaiba",
            name = "Teléfono de Eros",
            deck = listOf(1, 2, 3, 4, 0xFFFF),
        )
        assertEquals(message, LanProtocol.decode(LanProtocol.encode(message)))
    }

    @Test
    fun `welcome round trips a nanosecond seed`() {
        val message = LanMessage.Welcome(
            version = LanMessage.VERSION,
            game = "yugi",
            name = "Anfitrión",
            seed = 987_654_321_012_345_678L,
            startingPlayer = 1,
            seat = 1,
        )
        val decoded = LanProtocol.decode(LanProtocol.encode(message))
        assertEquals(message, decoded)
        // The seed must not go through a Double: that would lose bits.
        assertTrue((decoded as LanMessage.Welcome).seed == 987_654_321_012_345_678L)
    }

    @Test
    fun `state payload keeps quotes newlines and unicode`() {
        val json = """{"phase":"main1","name":"Fénix \"relámpago\"\nsegunda línea"}"""
        val decoded = LanProtocol.decode(LanProtocol.encode(LanMessage.State(json)))
        assertEquals(LanMessage.State(json), decoded)
    }

    @Test
    fun `act illegal error and bye round trip`() {
        val messages = listOf(
            LanMessage.Act("summon", 3, 0b101),
            LanMessage.Illegal("attack", 12),
            LanMessage.ErrorMsg("mazo", "El mazo tiene 2 cartas; se requieren entre 40 y 60."),
            LanMessage.Bye("el anfitrión cerró el duelo"),
        )
        for (message in messages) {
            assertEquals(message, LanProtocol.decode(LanProtocol.encode(message)))
        }
    }

    @Test
    fun `unknown message type is a protocol error`() {
        try {
            LanProtocol.decode("""{"t":"teleport","x":1}""")
            fail("expected LanProtocolException")
        } catch (e: LanProtocolException) {
            assertTrue(e.message!!.contains("teleport"))
        }
    }

    @Test
    fun `wrong protocol version is rejected`() {
        try {
            LanProtocol.decode("""{"t":"hello","v":2,"game":"yugi","name":"x","deck":[]}""")
            fail("expected LanProtocolException")
        } catch (e: LanProtocolException) {
            assertTrue(e.message!!.contains("versión"))
        }
    }

    @Test
    fun `card id outside u16 is rejected`() {
        try {
            LanProtocol.decode("""{"t":"hello","v":1,"game":"yugi","name":"x","deck":[70000]}""")
            fail("expected LanProtocolException")
        } catch (e: LanProtocolException) {
            assertTrue(e.message!!.contains("rango"))
        }
    }

    @Test
    fun `malformed json and empty lines are protocol errors`() {
        for (line in listOf("", "   ", "no-json", "[1,2]")) {
            try {
                LanProtocol.decode(line)
                fail("expected LanProtocolException for '$line'")
            } catch (e: LanProtocolException) {
                // expected
            }
        }
    }

    @Test
    fun `seed must be a decimal string`() {
        try {
            LanProtocol.decode(
                """{"t":"welcome","v":1,"game":"yugi","name":"h","seed":"nope","start":0,"seat":1}""",
            )
            fail("expected LanProtocolException")
        } catch (e: LanProtocolException) {
            assertTrue(e.message!!.contains("seed"))
        }
    }

    @Test
    fun `max line cap is documented and generous`() {
        assertTrue(LanMessage.MAX_LINE >= 8 * 1024)
    }
}

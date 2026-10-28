package com.reaprojects.poc.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Encoder added for the LAN protocol (S18/T55): the wire needs to write
 * JSON, not only read it, and it has to do so on the JVM unit-test
 * classpath with zero dependencies.
 */
class MiniJsonWriteTest {

    @Test
    fun `round trips nested objects and arrays`() {
        val value = linkedMapOf<String, Any?>(
            "t" to "act",
            "kind" to "summon",
            "a" to 3,
            "b" to 0,
            "nested" to linkedMapOf("ok" to true, "none" to null),
            "list" to listOf(1, 2, 3),
        )
        val parsed = MiniJson.parse(MiniJson.write(value)) as Map<*, *>
        assertEquals("act", parsed["t"])
        assertEquals(3, (parsed["a"] as Number).toInt())
        assertEquals(true, (parsed["nested"] as Map<*, *>)["ok"])
        assertEquals(listOf<Any?>(1, 2, 3).size, (parsed["list"] as List<*>).size)
    }

    @Test
    fun `escapes quotes backslashes and control characters`() {
        val text = "línea \"uno\"\nsegunda\\parte\tfin\u0001"
        val encoded = MiniJson.write(text)
        assertTrue(encoded.startsWith("\""))
        assertEquals(text, MiniJson.parse(encoded))
    }

    @Test
    fun `integral doubles keep integer shape`() {
        assertEquals("8000", MiniJson.write(8000.0))
        assertEquals("2.5", MiniJson.write(2.5))
        assertEquals("-7", MiniJson.write(-7.0))
    }

    @Test
    fun `int array encodes as a json array`() {
        assertEquals("[1,2,3]", MiniJson.write(intArrayOf(1, 2, 3)))
        assertEquals("[]", MiniJson.write(intArrayOf()))
    }

    @Test
    fun `unsupported values are rejected`() {
        try {
            MiniJson.write(mapOf("x" to Any()))
            fail("expected IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            // expected
        }
        try {
            MiniJson.write(linkedMapOf(1 to "non-string key"))
            fail("expected IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            // expected
        }
        try {
            MiniJson.write(Double.NaN)
            fail("expected IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            // expected
        }
    }
}

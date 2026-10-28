package com.reaprojects.poc.engine

/**
 * Minimal JSON reader/writer: objects, arrays, strings (with escapes incl.
 * \uXXXX), numbers, booleans and null.
 *
 * Why not org.json: it ships inside the Android runtime but NOT on the JVM
 * unit-test classpath, and the zero-new-dependency constraint rules out the
 * standalone org.json artifact. A ~200-line hand-rolled scanner keeps every
 * JSON-facing code path (state parsing, catalog parsing, LAN protocol)
 * JVM-testable with zero dependencies. Malformed input throws
 * IllegalArgumentException.
 *
 * [write] is the encoder used by the LAN wire protocol (S18/T55): it
 * accepts Map<String, Any?>, Iterable, IntArray, String, Boolean, Int,
 * Long, Double and null. Integral Doubles are written without a fractional
 * part so a parse->write->parse round trip keeps Int-ness.
 */
object MiniJson {

    fun parse(text: String): Any? {
        val p = Parser(text)
        val value = p.parseValue()
        p.skipWs()
        require(p.atEnd()) { "JSON: trailing content at offset ${p.pos}" }
        return value
    }

    fun write(value: Any?): String = StringBuilder(64).also { append(it, value) }.toString()

    private fun append(sb: StringBuilder, value: Any?) {
        when (value) {
            null -> sb.append("null")
            is String -> quote(sb, value)
            is Boolean -> sb.append(if (value) "true" else "false")
            is Int, is Long, is Short, is Byte -> sb.append(value.toString())
            is Double -> {
                require(value.isFinite()) { "JSON: non-finite number $value" }
                if (value == Math.floor(value) && Math.abs(value) < 1e15) {
                    sb.append(value.toLong().toString())
                } else {
                    sb.append(value.toString())
                }
            }
            is Float -> append(sb, value.toDouble())
            is Map<*, *> -> {
                sb.append('{')
                var first = true
                for ((key, item) in value) {
                    require(key is String) { "JSON: non-string object key $key" }
                    if (!first) sb.append(',')
                    first = false
                    quote(sb, key)
                    sb.append(':')
                    append(sb, item)
                }
                sb.append('}')
            }
            is Iterable<*> -> {
                sb.append('[')
                var first = true
                for (item in value) {
                    if (!first) sb.append(',')
                    first = false
                    append(sb, item)
                }
                sb.append(']')
            }
            is IntArray -> append(sb, value.toList())
            is LongArray -> append(sb, value.toList())
            else -> throw IllegalArgumentException("JSON: cannot encode ${value::class.java}")
        }
    }

    private fun quote(sb: StringBuilder, text: String) {
        sb.append('"')
        for (c in text) {
            when (c) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                else -> if (c < ' ') {
                    sb.append("\\u").append(String.format("%04x", c.code))
                } else {
                    sb.append(c)
                }
            }
        }
        sb.append('"')
    }

    private class Parser(private val s: String) {
        var pos = 0
            private set

        fun atEnd() = pos >= s.length

        fun skipWs() {
            while (pos < s.length && s[pos].isWhitespace()) pos++
        }

        private fun peek(): Char {
            require(!atEnd()) { "JSON: unexpected end of input at offset $pos" }
            return s[pos]
        }

        private fun expect(c: Char) {
            require(peek() == c) { "JSON: expected '$c' at offset $pos" }
            pos++
        }

        fun parseValue(): Any? {
            skipWs()
            return when (val c = peek()) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()
                't' -> literal("true", true)
                'f' -> literal("false", false)
                'n' -> literal("null", null)
                else -> {
                    require(c == '-' || c.isDigit()) { "JSON: unexpected char '$c' at offset $pos" }
                    parseNumber()
                }
            }
        }

        private fun literal(word: String, value: Any?): Any? {
            require(s.regionMatches(pos, word, 0, word.length)) { "JSON: bad literal at offset $pos" }
            pos += word.length
            return value
        }

        private fun parseObject(): Map<String, Any?> {
            expect('{')
            val map = LinkedHashMap<String, Any?>()
            skipWs()
            if (peek() == '}') { pos++; return map }
            while (true) {
                skipWs()
                val key = parseString()
                skipWs()
                expect(':')
                map[key] = parseValue()
                skipWs()
                when (peek()) {
                    ',' -> pos++
                    '}' -> { pos++; return map }
                    else -> require(false) { "JSON: expected ',' or '}' at offset $pos" }
                }
            }
        }

        private fun parseArray(): List<Any?> {
            expect('[')
            val list = ArrayList<Any?>()
            skipWs()
            if (peek() == ']') { pos++; return list }
            while (true) {
                list.add(parseValue())
                skipWs()
                when (peek()) {
                    ',' -> pos++
                    ']' -> { pos++; return list }
                    else -> require(false) { "JSON: expected ',' or ']' at offset $pos" }
                }
            }
        }

        private fun parseString(): String {
            expect('"')
            val sb = StringBuilder()
            while (true) {
                require(!atEnd()) { "JSON: unterminated string" }
                when (val c = s[pos++]) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        require(!atEnd()) { "JSON: unterminated escape" }
                        when (val e = s[pos++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                require(pos + 4 <= s.length) { "JSON: truncated \\u escape" }
                                sb.append(s.substring(pos, pos + 4).toInt(16).toChar())
                                pos += 4
                            }
                            else -> require(false) { "JSON: bad escape '\\$e' at offset $pos" }
                        }
                    }
                    else -> sb.append(c)
                }
            }
        }

        private fun parseNumber(): Double {
            val start = pos
            if (peek() == '-') pos++
            while (!atEnd() && (s[pos].isDigit() || s[pos] in ".eE+-")) pos++
            val text = s.substring(start, pos)
            return text.toDoubleOrNull()
                ?: throw IllegalArgumentException("JSON: bad number '$text' at offset $start")
        }
    }
}

package com.reaprojects.poc.net

import com.reaprojects.poc.engine.MiniJson

/**
 * LAN wire protocol, version 1 (S18/T55).
 *
 * One message per line, UTF-8, terminated by `\n`; every message is a
 * JSON object with a `t` (type) field. The protocol is deliberately tiny:
 * the host is the ONLY authority (it owns the native duel), the guest
 * forwards intents and renders snapshots. No engine knowledge crosses
 * the wire beyond the already-serialized state JSON, so a protocol
 * mismatch can never corrupt a duel - the worst case is an honest error
 * message.
 *
 * Messages:
 * ```
 * guest -> host  hello     {v, game, name, deck:[ids]}         first message
 * host  -> guest welcome   {v, game, name, seed:"...", start, seat}
 * host  -> guest error     {code, message}                     then bye
 * host  -> guest state     {s:"<stateJsonForSeat(1) JSON>"}
 * guest -> host  act       {kind, a, b}                        same vocabulary
 *                                                              as action()
 * host  -> guest illegal   {kind, error}                       ActionError ordinal
 * either         bye       {reason}                             orderly goodbye
 * ```
 *
 * `v` is checked and must equal [VERSION]; `seed` travels as a DECIMAL
 * STRING because the minimal JSON reader parses numbers as Double and a
 * nanosecond seed does not fit in 53 bits.
 */
sealed class LanMessage {
    abstract val type: String

    data class Hello(
        val version: Int,
        val game: String,
        val name: String,
        val deck: List<Int>,
    ) : LanMessage() {
        override val type = TYPE
    }

    data class Welcome(
        val version: Int,
        val game: String,
        val name: String,
        val seed: Long,
        val startingPlayer: Int,
        val seat: Int,
    ) : LanMessage() {
        override val type = TYPE
    }

    data class State(val json: String) : LanMessage() {
        override val type = TYPE
    }

    data class Act(val kind: String, val a: Int, val b: Int) : LanMessage() {
        override val type = TYPE
    }

    data class Illegal(val kind: String, val error: Int) : LanMessage() {
        override val type = TYPE
    }

    data class ErrorMsg(val code: String, val message: String) : LanMessage() {
        override val type = TYPE
    }

    data class Bye(val reason: String) : LanMessage() {
        override val type = TYPE
    }

    companion object {
        const val VERSION = 1
        const val TYPE = "t"
        const val TYPE_HELLO = "hello"
        const val TYPE_WELCOME = "welcome"
        const val TYPE_STATE = "state"
        const val TYPE_ACT = "act"
        const val TYPE_ILLEGAL = "illegal"
        const val TYPE_ERROR = "error"
        const val TYPE_BYE = "bye"

        /** Defensive cap for one line (state + deck fit well under this). */
        const val MAX_LINE = 64 * 1024
    }
}

class LanProtocolException(message: String) : Exception(message)

object LanProtocol {

    fun encode(message: LanMessage): String = MiniJson.write(
        when (message) {
            is LanMessage.Hello -> linkedMapOf(
                LanMessage.TYPE to LanMessage.TYPE_HELLO,
                "v" to message.version,
                "game" to message.game,
                "name" to message.name,
                "deck" to message.deck,
            )
            is LanMessage.Welcome -> linkedMapOf(
                LanMessage.TYPE to LanMessage.TYPE_WELCOME,
                "v" to message.version,
                "game" to message.game,
                "name" to message.name,
                "seed" to message.seed.toString(),
                "start" to message.startingPlayer,
                "seat" to message.seat,
            )
            is LanMessage.State -> linkedMapOf(
                LanMessage.TYPE to LanMessage.TYPE_STATE,
                "s" to message.json,
            )
            is LanMessage.Act -> linkedMapOf(
                LanMessage.TYPE to LanMessage.TYPE_ACT,
                "kind" to message.kind,
                "a" to message.a,
                "b" to message.b,
            )
            is LanMessage.Illegal -> linkedMapOf(
                LanMessage.TYPE to LanMessage.TYPE_ILLEGAL,
                "kind" to message.kind,
                "error" to message.error,
            )
            is LanMessage.ErrorMsg -> linkedMapOf(
                LanMessage.TYPE to LanMessage.TYPE_ERROR,
                "code" to message.code,
                "message" to message.message,
            )
            is LanMessage.Bye -> linkedMapOf(
                LanMessage.TYPE to LanMessage.TYPE_BYE,
                "reason" to message.reason,
            )
        },
    )

    /**
     * Parses one line. Throws [LanProtocolException] for anything that is
     * not a well-formed v1 message; callers treat that as a protocol error
     * (they never guess).
     */
    fun decode(line: String): LanMessage {
        val trimmed = line.trim()
        if (trimmed.isEmpty()) throw LanProtocolException("mensaje vacío")
        val root = try {
            MiniJson.parse(trimmed) as? Map<*, *>
        } catch (e: IllegalArgumentException) {
            throw LanProtocolException("JSON inválido: ${e.message}")
        } ?: throw LanProtocolException("el mensaje no es un objeto JSON")

        fun str(key: String): String =
            root[key] as? String ?: throw LanProtocolException("falta '$key' de texto")
        fun int(key: String): Int =
            (root[key] as? Number)?.toInt() ?: throw LanProtocolException("falta '$key' numérico")
        fun optInt(key: String, fallback: Int): Int = (root[key] as? Number)?.toInt() ?: fallback
        fun version(): Int {
            val v = int("v")
            if (v != LanMessage.VERSION) {
                throw LanProtocolException("versión de protocolo $v (se esperaba ${LanMessage.VERSION})")
            }
            return v
        }
        fun ids(key: String): List<Int> {
            val raw = root[key] as? List<*> ?: throw LanProtocolException("falta '$key'")
            return raw.map { value ->
                val id = (value as? Number)?.toInt()
                    ?: throw LanProtocolException("'$key' contiene un valor no numérico")
                if (id < 0 || id > 0xFFFF) throw LanProtocolException("id de carta fuera de rango: $id")
                id
            }
        }

        return when (val type = str(LanMessage.TYPE)) {
            LanMessage.TYPE_HELLO -> LanMessage.Hello(
                version = version(),
                game = str("game"),
                name = str("name"),
                deck = ids("deck"),
            )
            LanMessage.TYPE_WELCOME -> {
                val seedText = str("seed")
                val seed = seedText.toLongOrNull()
                    ?: throw LanProtocolException("seed inválida: '$seedText'")
                LanMessage.Welcome(
                    version = version(),
                    game = str("game"),
                    name = str("name"),
                    seed = seed,
                    startingPlayer = optInt("start", 0),
                    seat = optInt("seat", 1),
                )
            }
            LanMessage.TYPE_STATE -> LanMessage.State(str("s"))
            LanMessage.TYPE_ACT -> LanMessage.Act(
                kind = str("kind"),
                a = int("a"),
                b = optInt("b", 0),
            )
            LanMessage.TYPE_ILLEGAL -> LanMessage.Illegal(
                kind = str("kind"),
                error = int("error"),
            )
            LanMessage.TYPE_ERROR -> LanMessage.ErrorMsg(
                code = str("code"),
                message = str("message"),
            )
            LanMessage.TYPE_BYE -> LanMessage.Bye(str("reason"))
            else -> throw LanProtocolException("tipo de mensaje desconocido: '$type'")
        }
    }
}

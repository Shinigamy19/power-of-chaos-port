package com.reaprojects.poc.net

import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException

class LanLobbyException(message: String) : Exception(message)

/**
 * Lobby negotiation (S18/T55), transport only: it turns a TCP socket into a
 * completed [LanHandoff.Deal] and nothing else. Deck legality, the game
 * match and the starting-player coin flip are decided by the caller (the
 * host is the authority; see [com.reaprojects.poc.ui.LanLobbyActivity]).
 *
 * Kept free of Android types so it is exercised over real loopback sockets
 * in `LanLobbyTest` - the same code path two phones run.
 */
object LanLobby {

    const val HANDSHAKE_TIMEOUT_MS = 20_000
    const val CONNECT_TIMEOUT_MS = 6_000

    /**
     * Waits for ONE guest, validates its opening [LanMessage.Hello], answers
     * [LanMessage.Welcome] and returns the open deal. Throws
     * [LanLobbyException] on protocol/mismatch/validation failure (after
     * telling the guest why) or on timeout. The channel is left OPEN for
     * the duel on success and CLOSED on failure.
     */
    fun host(
        server: ServerSocket,
        game: String,
        localName: String,
        localDeck: IntArray,
        seed: Long,
        startingPlayer: Int,
        validatePeerDeck: (List<Int>) -> String?,
    ): LanHandoff.Deal {
        val socket = try {
            server.accept()
        } catch (e: SocketTimeoutException) {
            throw LanLobbyException("Nadie se conectó a tiempo.")
        } catch (e: Exception) {
            throw LanLobbyException("No se pudo aceptar la conexión: ${e.message}")
        }

        return negotiateHost(socket, game, localName, localDeck, seed, startingPlayer, validatePeerDeck)
    }

    /** The host's half of the handshake over an already connected [socket] (TCP or a relay room). */
    fun negotiateHost(
        socket: Socket,
        game: String,
        localName: String,
        localDeck: IntArray,
        seed: Long,
        startingPlayer: Int,
        validatePeerDeck: (List<Int>) -> String?,
    ): LanHandoff.Deal {
        configure(socket)
        val channel = JsonLineChannel(socket)
        try {
            socket.soTimeout = HANDSHAKE_TIMEOUT_MS
            val hello = when (val message = channel.receive()) {
                is LanMessage.Hello -> message
                is LanMessage.ErrorMsg -> throw LanLobbyException(message.message)
                null -> throw LanLobbyException("El rival cerró la conexión durante el saludo.")
                else -> {
                    channel.send(LanMessage.ErrorMsg("saludo", "Se esperaba 'hello'."))
                    throw LanLobbyException("El rival envió un mensaje inesperado.")
                }
            }
            if (hello.game != game) {
                channel.send(
                    LanMessage.ErrorMsg(
                        "juego",
                        "El anfitrión juega $game y vos ${hello.game}.",
                    ),
                )
                throw LanLobbyException("El rival eligió otro juego (${hello.game}).")
            }
            val rejection = validatePeerDeck(hello.deck)
            if (rejection != null) {
                channel.send(LanMessage.ErrorMsg("mazo", rejection))
                throw LanLobbyException("Mazo del rival rechazado: $rejection")
            }
            channel.send(
                LanMessage.Welcome(
                    version = LanMessage.VERSION,
                    game = game,
                    name = localName,
                    seed = seed,
                    startingPlayer = startingPlayer,
                    seat = 1,
                ),
            )
            socket.soTimeout = 0  // the duel must not time out while a human thinks
            return LanHandoff.Deal(
                role = LanRole.HOST,
                channel = channel,
                peerName = hello.name.ifBlank { "Invitado" },
                game = game,
                seed = seed,
                startingPlayer = startingPlayer,
                localDeck = localDeck,
                peerDeck = hello.deck.toIntArray(),
            )
        } catch (e: LanLobbyException) {
            channel.close()
            throw e
        } catch (e: Exception) {
            channel.close()
            throw LanLobbyException("Fallo el saludo con el rival: ${e.message}")
        }
    }

    /**
     * Connects to [host]:[port], sends [LanMessage.Hello] with this device's
     * validated deck and waits for [LanMessage.Welcome]. Throws
     * [LanLobbyException] with the host's own rejection message when it
     * refuses. The channel stays open for the duel on success.
     */
    fun join(
        host: String,
        port: Int,
        game: String,
        localName: String,
        localDeck: IntArray,
        connectTimeoutMs: Int = CONNECT_TIMEOUT_MS,
    ): LanHandoff.Deal {
        val socket = Socket()
        try {
            socket.connect(InetSocketAddress(host, port), connectTimeoutMs)
        } catch (e: Exception) {
            runCatching { socket.close() }
            throw LanLobbyException("No se pudo conectar a $host:$port (${e.message}).")
        }
        return negotiateGuest(socket, game, localName, localDeck)
    }

    /** The guest's half of the handshake over an already connected [socket] (TCP or a relay room). */
    fun negotiateGuest(socket: Socket, game: String, localName: String, localDeck: IntArray): LanHandoff.Deal {
        configure(socket)
        val channel = JsonLineChannel(socket)
        try {
            socket.soTimeout = HANDSHAKE_TIMEOUT_MS
            channel.send(
                LanMessage.Hello(
                    version = LanMessage.VERSION,
                    game = game,
                    name = localName,
                    deck = localDeck.toList(),
                ),
            )
            when (val reply = channel.receive()) {
                is LanMessage.Welcome -> {
                    if (reply.game != game) {
                        throw LanLobbyException("El anfitrión juega ${reply.game} y vos $game.")
                    }
                    socket.soTimeout = 0
                    return LanHandoff.Deal(
                        role = LanRole.GUEST,
                        channel = channel,
                        peerName = reply.name.ifBlank { "Anfitrión" },
                        game = game,
                        seed = reply.seed,
                        startingPlayer = reply.startingPlayer,
                        localDeck = localDeck,
                    )
                }
                is LanMessage.ErrorMsg -> throw LanLobbyException(reply.message)
                null -> throw LanLobbyException("El anfitrión cerró la conexión.")
                is LanMessage.Bye -> throw LanLobbyException(reply.reason)
                else -> throw LanLobbyException("Respuesta inesperada del anfitrión.")
            }
        } catch (e: LanLobbyException) {
            channel.close()
            throw e
        } catch (e: SocketTimeoutException) {
            channel.close()
            throw LanLobbyException("El anfitrión no respondió a tiempo.")
        } catch (e: Exception) {
            channel.close()
            throw LanLobbyException("Fallo el saludo con el anfitrión: ${e.message}")
        }
    }

    private fun configure(socket: Socket) {
        runCatching { socket.tcpNoDelay = true }
        runCatching { socket.keepAlive = true }
    }
}

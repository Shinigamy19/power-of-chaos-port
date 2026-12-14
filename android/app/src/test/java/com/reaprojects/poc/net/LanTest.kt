package com.reaprojects.poc.net

import com.reaprojects.poc.duel.DuelSession
import com.reaprojects.poc.engine.DuelState
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** Shared helpers for the LAN tests (S18/T55). */
object LanTest {

    /** A connected channel pair over real loopback TCP (host side, guest side). */
    fun socketPair(): Pair<JsonLineChannel, JsonLineChannel> {
        val server = ServerSocket(0)
        try {
            val guestSocket = Socket("127.0.0.1", server.localPort)
            val hostSocket = server.accept()
            configure(hostSocket)
            configure(guestSocket)
            return JsonLineChannel(hostSocket) to JsonLineChannel(guestSocket)
        } finally {
            runCatching { server.close() }
        }
    }

    fun configure(socket: Socket) {
        runCatching { socket.tcpNoDelay = true }
        runCatching { socket.soTimeout = 0 }
    }

    /** Distinct card ids so both decks are individually identifiable. */
    fun deck(start: Int, size: Int = 40): IntArray = IntArray(size) { start + it }

    /**
     * Records the callbacks a session posts. Callbacks may arrive from the
     * session's own threads, so every queue is thread-safe.
     */
    class RecordingListener : DuelSession.Listener {
        val states = LinkedBlockingQueue<DuelState>()
        val illegal = LinkedBlockingQueue<Pair<String, Int>>()
        val fatal = LinkedBlockingQueue<String>()
        val rewards = LinkedBlockingQueue<List<Int>>()
        val peerStatus = LinkedBlockingQueue<String>()

        override fun onState(state: DuelState) {
            states.add(state)
        }

        override fun onIllegal(kind: String, error: Int) {
            illegal.add(kind to error)
        }

        override fun onReward(cards: IntArray) {
            rewards.add(cards.toList())
        }

        override fun onFatal(message: String) {
            fatal.add(message)
        }

        override fun onPeerStatus(text: String) {
            peerStatus.add(text)
        }

        fun awaitState(timeoutMs: Long = 3_000, predicate: (DuelState) -> Boolean = { true }): DuelState? {
            val deadline = System.currentTimeMillis() + timeoutMs
            var last: DuelState? = null
            while (System.currentTimeMillis() < deadline) {
                val state = states.poll(200, TimeUnit.MILLISECONDS) ?: continue
                if (predicate(state)) return state
                last = state
            }
            return last
        }

        fun awaitIllegal(timeoutMs: Long = 3_000): Pair<String, Int>? =
            illegal.poll(timeoutMs, TimeUnit.MILLISECONDS)

        fun awaitFatal(timeoutMs: Long = 3_000): String? =
            fatal.poll(timeoutMs, TimeUnit.MILLISECONDS)
    }
}

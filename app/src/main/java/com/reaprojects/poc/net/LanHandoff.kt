package com.reaprojects.poc.net

/** Which side of a LAN duel this device is (S18/T55). */
enum class LanRole {
    /** Owns the native duel and accepts the guest's intents. */
    HOST,

    /** Renders the host's snapshots and forwards intents. */
    GUEST;

    val extra: String get() = name.lowercase()

    companion object {
        fun fromExtra(value: String?): LanRole? =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) }
    }
}

/**
 * Hand-off between the lobby (which owns the TCP connection) and the duel
 * screen (which owns the engine and the 800x600 UI).
 *
 * The negotiated socket cannot travel through an Intent, so the lobby
 * parks the completed deal here and starts [com.reaprojects.poc.ui
 * .DuelActivity] with [com.reaprojects.poc.ui.DuelActivity.EXTRA_LAN_ROLE].
 * [take] is destructive: exactly one duel screen consumes it. If the
 * process dies in between, `take()` returns null and the duel screen
 * reports it instead of opening a dead connection.
 */
object LanHandoff {

    data class Deal(
        val role: LanRole,
        val channel: JsonLineChannel,
        val peerName: String,
        val game: String,
        val seed: Long,
        val startingPlayer: Int,
        /** Both sides: the LOCAL player's deck ids (already validated). */
        val localDeck: IntArray,
        /** Host only: the guest's deck ids, validated by the host lobby. */
        val peerDeck: IntArray? = null,
    ) {
        fun close() = channel.close()
    }

    @Volatile
    private var pending: Deal? = null

    fun put(deal: Deal) {
        pending?.close()
        pending = deal
    }

    fun take(): Deal? {
        val deal = pending
        pending = null
        return deal
    }

    /** Drops (and closes) an unconsumed deal: the lobby was cancelled. */
    fun clear() {
        pending?.close()
        pending = null
    }
}

package com.reaprojects.poc.audio

import com.reaprojects.poc.engine.DuelState

/**
 * Stateful observer of consecutive [DuelState] snapshots: holds the last
 * published state, derives the diff events with [StateDiffDetector] and
 * hands the batch to [onEvents]. The first observed state produces no
 * events (nothing to diff against); [reset] forgets the previous state
 * (e.g. between duels).
 */
class DuelEventListener(private val onEvents: (List<PocEvent>) -> Unit) {

    private var last: DuelState? = null

    fun onState(state: DuelState) {
        val prev = last
        last = state
        if (prev == null) return
        val events = StateDiffDetector.detect(prev, state)
        if (events.isNotEmpty()) onEvents(events)
    }

    fun reset() {
        last = null
    }
}

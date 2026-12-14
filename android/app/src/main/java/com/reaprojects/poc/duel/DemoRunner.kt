package com.reaprojects.poc.duel

import com.reaprojects.poc.engine.DuelState

/**
 * One observable moment of a demo auto-play duel (T9a/S9). Emitted by
 * [DemoRunner] and rendered to logcat by [DemoLog] (tag `PoCDemo`).
 */
sealed class DemoEvent {
    /** The demo duel was created and stepping is about to begin. */
    data class Started(val game: String, val level: Int) : DemoEvent()

    /** Emitted every [DemoRunner.PROGRESS_EVERY] successful steps. */
    data class Progress(val step: Int, val lp0: Int, val lp1: Int, val phase: String) : DemoEvent()

    /**
     * Terminal success-ish event: the duel ended ([hitCap] = false,
     * [winner] = 0|1) or the step cap stopped a still-running duel
     * ([hitCap] = true, [winner] = -1).
     */
    data class Finished(
        val winner: Int,
        val lp0: Int,
        val lp1: Int,
        val steps: Int,
        val hitCap: Boolean,
    ) : DemoEvent()

    /** Terminal failure: the engine reported AI errors; the run stops. */
    data class Failed(val step: Int, val errors: Int) : DemoEvent()
}

/**
 * Auto-play harness for S9 ("un duelo de inicio a fin" on device): drives
 * a COMPLETE duel with both seats AI-controlled by repeatedly calling
 * [step] (normally `EngineBridge.aiStep`, whose contract is 1 = one step
 * performed, 0 = duel already over, <0 = negated AI error count).
 *
 * Guarantees (pinned by DemoRunnerTest):
 * - NEVER loops forever: stops at [stepCap] (default
 *   [DEFAULT_STEP_CAP]), on the over sentinel, or on an AI error.
 * - NEVER calls [step] again after the over sentinel, an error, or the
 *   cap; exactly one terminal event ([DemoEvent.Finished] or
 *   [DemoEvent.Failed]) is emitted, and nothing after it.
 * - [readState] is only consulted for progress lines and terminal
 *   results, not once per step (the over sentinel needs no state read).
 */
object DemoRunner {

    /** Parent-specified hard cap: a demo never steps more than this. */
    const val DEFAULT_STEP_CAP = 5000

    /** [DemoEvent.Progress] cadence. */
    const val PROGRESS_EVERY = 50

    /** aiStep contract values (mirrors the JNI aiStep doc). */
    const val STEP_OK = 1
    const val STEP_OVER = 0

    /**
     * Runs one demo duel to a terminal event and returns it. Emits
     * [DemoEvent.Started] first, then a [DemoEvent.Progress] every
     * [PROGRESS_EVERY] successful steps, then exactly one terminal
     * event: [DemoEvent.Finished] (duel over or cap reached) or
     * [DemoEvent.Failed] (AI errors — the run stops immediately).
     */
    fun run(
        game: String,
        level: Int,
        step: () -> Int,
        readState: () -> DuelState,
        onEvent: (DemoEvent) -> Unit,
        stepCap: Int = DEFAULT_STEP_CAP,
    ): DemoEvent {
        onEvent(DemoEvent.Started(game, level))
        var steps = 0
        while (steps < stepCap) {
            when (val result = step()) {
                STEP_OVER -> {
                    // The duel ended exactly on the previous step.
                    val state = readState()
                    val finished = DemoEvent.Finished(
                        winner = state.winner,
                        lp0 = state.lp[0],
                        lp1 = state.lp[1],
                        steps = steps,
                        hitCap = false,
                    )
                    onEvent(finished)
                    return finished
                }
                STEP_OK -> {
                    steps++
                    if (steps % PROGRESS_EVERY == 0) {
                        val state = readState()
                        onEvent(
                            DemoEvent.Progress(
                                step = steps,
                                lp0 = state.lp[0],
                                lp1 = state.lp[1],
                                phase = state.phase,
                            ),
                        )
                    }
                }
                else -> {
                    // <0: negated AI error count; stop, never retry.
                    val failed = DemoEvent.Failed(step = steps + 1, errors = -result)
                    onEvent(failed)
                    return failed
                }
            }
        }
        // Cap reached: a duel that ended on the very last step reports
        // over=true here and is NOT a cap stop.
        val state = readState()
        val finished = DemoEvent.Finished(
            winner = if (state.over) state.winner else -1,
            lp0 = state.lp[0],
            lp1 = state.lp[1],
            steps = steps,
            hitCap = !state.over,
        )
        onEvent(finished)
        return finished
    }
}

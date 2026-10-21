package com.reaprojects.poc.duel

/**
 * Renders [DemoEvent]s as the stable, parseable logcat lines the S9
 * on-device verification greps verbatim (T9a). Format pinned by
 * DemoLogTest; tag [TAG] = `PoCDemo`:
 *
 * ```
 * PoCDemo: START game=yugi level=5
 * PoCDemo: PROGRESS step=50 lp=8000/8000 phase=main1
 * PoCDemo: END winner=0 lp=6000/-100 steps=213 cap=false
 * PoCDemo: END winner=none lp=1200/3400 steps=5000 cap=true
 * PoCDemo: FAIL step=123 errors=2
 * ```
 *
 * (`PoCDemo: ` is the logcat tag prefix; the message bodies are exactly
 * the strings below. `winner` prints `none` when no seat won — a cap
 * stop or a draw.)
 */
object DemoLog {

    const val TAG = "PoCDemo"

    fun line(event: DemoEvent): String = when (event) {
        is DemoEvent.Started ->
            "START game=${event.game} level=${event.level}"
        is DemoEvent.Progress ->
            "PROGRESS step=${event.step} lp=${event.lp0}/${event.lp1} phase=${event.phase}"
        is DemoEvent.Finished ->
            "END winner=${winnerToken(event.winner)} " +
                "lp=${event.lp0}/${event.lp1} steps=${event.steps} cap=${event.hitCap}"
        is DemoEvent.Failed ->
            "FAIL step=${event.step} errors=${event.errors}"
    }

    private fun winnerToken(winner: Int): String = if (winner < 0) "none" else winner.toString()
}

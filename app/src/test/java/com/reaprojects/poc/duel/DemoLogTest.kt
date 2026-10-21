package com.reaprojects.poc.duel

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Pins the exact logcat lines the S9 demo harness emits under the
 * `PoCDemo` tag (T9a). These strings are parsed verbatim by the parent's
 * on-device verification, so any format change must break this test.
 */
class DemoLogTest {

    @Test
    fun `tag is PoCDemo`() {
        assertEquals("PoCDemo", DemoLog.TAG)
    }

    @Test
    fun `START line`() {
        assertEquals("START game=yugi level=5", DemoLog.line(DemoEvent.Started("yugi", 5)))
    }

    @Test
    fun `PROGRESS line`() {
        assertEquals(
            "PROGRESS step=50 lp=8000/8000 phase=main1",
            DemoLog.line(DemoEvent.Progress(step = 50, lp0 = 8000, lp1 = 8000, phase = "main1")),
        )
    }

    @Test
    fun `END line with a winner`() {
        assertEquals(
            "END winner=0 lp=6000/-100 steps=213 cap=false",
            DemoLog.line(DemoEvent.Finished(winner = 0, lp0 = 6000, lp1 = -100, steps = 213, hitCap = false)),
        )
    }

    @Test
    fun `END line on cap or draw uses winner none`() {
        assertEquals(
            "END winner=none lp=1200/3400 steps=5000 cap=true",
            DemoLog.line(DemoEvent.Finished(winner = -1, lp0 = 1200, lp1 = 3400, steps = 5000, hitCap = true)),
        )
        assertEquals(
            "END winner=1 lp=0/2000 steps=88 cap=false",
            DemoLog.line(DemoEvent.Finished(winner = 1, lp0 = 0, lp1 = 2000, steps = 88, hitCap = false)),
        )
    }

    @Test
    fun `FAIL line`() {
        assertEquals("FAIL step=123 errors=2", DemoLog.line(DemoEvent.Failed(step = 123, errors = 2)))
    }
}

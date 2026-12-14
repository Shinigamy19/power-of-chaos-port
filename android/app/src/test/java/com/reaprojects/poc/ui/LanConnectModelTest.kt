package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class LanConnectModelTest {
    // connect.txt entries in order: bg, shutter (260,550), null, input, null, null, switch, null (y 320),
    // select, host_on, guest_on, null (y 0), wait, no_user, host_name.
    private val layout = TutorialLayout.parse(
        """
        a.bmp 000000
        b.bmp 260550
        null.bmp 260550
        c.bmp 298258
        null.bmp 053170
        null.bmp 139016
        switch.bmp 130270
        null.bmp 260320
        d.bmp 291350
        e.bmp 092418
        f.bmp 311418
        null.bmp 260000
        g.bmp 325187
        h.bmp 325187
        i.bmp 144098
        """.trimIndent().toByteArray(),
    )

    private fun advance(model: LanConnectModel, ticks: Int) = repeat(ticks) { model.tick() }

    @Test
    fun `the shutter starts above the screen and the switch is at rest`() {
        val model = LanConnectModel(layout)
        assertEquals(-550, model.shutter)
        assertEquals(4, model.switchFrame())
    }

    @Test
    fun `confirming the name drops the shutter to the middle over 32 ticks`() {
        val model = LanConnectModel(layout)
        model.confirmName()
        assertEquals(3, model.switchFrame())
        advance(model, 32)
        assertEquals(3, model.state)
        assertEquals(0, model.switchFrame())
        // Cosine ease: the last step lands one pixel short of -320.
        assertEquals(-321, model.shutter)
    }

    @Test
    fun `picking a role moves the shutter down then starts it`() {
        val model = LanConnectModel(layout)
        model.confirmName()
        advance(model, 32)
        model.pick(host = true)
        assertEquals(4, model.state)
        advance(model, 32)
        assertEquals(5, model.state)
        assertEquals(1, model.choice)
        model.started(host = true)
        assertEquals(7, model.state)
    }

    @Test
    fun `reverse brings the shutter back to the role screen`() {
        val model = LanConnectModel(layout)
        model.confirmName()
        advance(model, 32)
        model.pick(host = false)
        advance(model, 32)
        model.started(host = false)
        assertEquals(6, model.state)
        model.reverse()
        advance(model, 32)
        assertEquals(3, model.state)
        assertEquals(-1, model.choice)
    }

    @Test
    fun `picks and confirmations outside their state are ignored`() {
        val model = LanConnectModel(layout)
        model.pick(host = true)
        assertEquals(1, model.state)
        model.confirmName()
        model.confirmName()
        assertEquals(2, model.state)
    }
}

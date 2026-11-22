package com.reaprojects.poc.ui

import com.reaprojects.poc.engine.MiniJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The fixture is the blit list the original draw routine (Yugi_Pc.exe 0x43afb0) produces tick by tick,
 * recorded by `power-of-chaos-web/tools/decode/coin_trace.py` (the same file the web port is tested with).
 */
class CoinFxModelTest {
    private fun num(v: Any?) = (v as Number).toDouble()

    @Test
    fun `reproduces every blit of the original draw routine`() {
        val text = javaClass.getResourceAsStream("/coin-trace.json")!!.bufferedReader().readText()
        val cases = (MiniJson.parse(text) as Map<*, *>)["cases"] as List<*>
        assertTrue(cases.isNotEmpty())
        for (c in cases.map { it as Map<*, *> }) {
            val from = (c["from"] as List<*>).map { num(it).toInt() }
            val to = (c["to"] as List<*>).map { num(it).toInt() }
            val faces = (c["faces"] as List<*>).map { it as Boolean }
            val called = c["calledHeads"] as Boolean
            val ticks = c["ticks"] as List<*>
            val label = "from $from faces $faces called heads=$called"
            assertEquals(label, CoinFxModel.ticks(faces.size), ticks.size)
            for ((t, expected) in ticks.withIndex()) {
                val want = (expected as List<*>).map { it as Map<*, *> }.map {
                    CoinFxModel.Op(
                        CoinFxModel.Sprite.valueOf((it["sprite"] as String).uppercase()),
                        num(it["x"]).toInt(), num(it["y"]).toInt(), num(it["w"]).toInt(), num(it["h"]).toInt(),
                        num(it["frame"]).toInt(), num(it["alpha"]).toFloat(),
                    )
                }
                assertEquals("$label, tick $t", want, CoinFxModel.frame(t, from[0], from[1], to[0], to[1], faces, called))
            }
        }
    }

    @Test
    fun `draws nothing outside the effect`() {
        assertTrue(CoinFxModel.frame(-1, 0, 0, 1, 1, listOf(true), true).isEmpty())
        assertTrue(CoinFxModel.frame(CoinFxModel.ticks(1), 0, 0, 1, 1, listOf(true), true).isEmpty())
        assertEquals(96, CoinFxModel.ticks(1))
        assertEquals(128, CoinFxModel.ticks(3))
    }

    @Test
    fun `the presenter runs the effect on the 30 Hz clock and then goes idle`() {
        var now = 1000L
        val presenter = CoinFxPresenter { now }
        assertTrue(presenter.frame() == null)
        presenter.onToss(525, 460, listOf(true), true)
        assertTrue(presenter.active)
        assertTrue(presenter.frame()!!.isEmpty()) // counter -128 draws nothing
        now += CoinFxModel.TICK_MS * 8
        assertEquals(2, presenter.frame()!!.size) // resting coin: shadow + coin
        now += CoinFxModel.durationMs(1)
        assertTrue(presenter.frame() == null)
        assertTrue(!presenter.active)
    }
}

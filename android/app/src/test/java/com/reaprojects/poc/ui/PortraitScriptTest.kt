package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class PortraitScriptTest {
    private val text = "reaction/reaction03_1.bmp\t300050\t// base\r\n" +
        "null.bmp\t000070\r\nnull.bmp\t470000\r\nnull.bmp\t000345\r\nnull.bmp\t470439\r\n\r\n" +
        "null.bmp\t1\t// mouth\r\n" +
        "reaction/reaction03kuchi2.bmp\t159188\r\nreaction/reaction03kuchi1.bmp\t159188\r\n" +
        "null.bmp\t3003\t// sweat\r\n" +
        "reaction/reaction03ase01.bmp\t\t179155\r\n"

    @Test
    fun `the base and every group become layers with their animation`() {
        val scene = PortraitScript.parse("kaiba/reaction03", text)
        assertNotNull(scene)
        scene!!
        assertEquals(3, scene.layers.size)
        assertEquals("bust_up/reaction/reaction03_1", scene.primaryPath)
        assertEquals(300, scene.layers[0].x)
        assertEquals(50, scene.layers[0].y)
        val mouth = scene.layers[1].anim!!
        assertEquals(1, mouth.code)
        assertEquals("bust_up/reaction/reaction03kuchi2", mouth.frames[0].path)
        assertEquals("bust_up/reaction/reaction03kuchi1", mouth.frames[1].path)
        assertEquals(159, mouth.frames[0].x)
        assertEquals(188, mouth.frames[0].y)
        val sweat = scene.layers[2].anim!!
        assertEquals(3003, sweat.code)
        assertEquals(179, sweat.frames[0].x)
    }
}

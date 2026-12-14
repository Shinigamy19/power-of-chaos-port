package com.reaprojects.poc.ui

import com.reaprojects.poc.ui.CharacterReactions.Info
import com.reaprojects.poc.ui.CharacterReactions.Kind
import com.reaprojects.poc.ui.CharacterReactions.Trigger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CharacterReactionsTest {
    private fun yugi(rand: Int = 0) = CharacterReactions("yugi") { rand }
    private fun kaiba(rand: Int = 0) = CharacterReactions("kaiba") { rand }
    private fun joey(rand: Int = 0) = CharacterReactions("joey") { rand }

    @Test
    fun `yugi light damage with plenty of life is d1 up to 1500 and d3 up to 2000`() {
        val light = yugi(0).react(Trigger(Kind.LP, 1, delta = -1500, lifeBefore = 8000))!!
        assertEquals("reaction_d1", light.layout)
        assertEquals("yugi_35.wav", light.voice) // even draw -> 33 + 2
        val mid = yugi().react(Trigger(Kind.LP, 1, delta = -2000, lifeBefore = 8000))!!
        assertEquals("reaction_d3", mid.layout)
        assertEquals("yugi_34.wav", mid.voice)
        val heavy = yugi(1).react(Trigger(Kind.LP, 1, delta = -3000, lifeBefore = 8000))!!
        assertEquals("reaction_d2", heavy.layout)
        assertEquals("yugi_37.wav", heavy.voice)
    }

    @Test
    fun `only the rival loses face over life points`() {
        assertNull(yugi().react(Trigger(Kind.LP, 0, delta = -1000, lifeBefore = 8000)))
        assertNull(yugi().react(Trigger(Kind.LP, 1, delta = 500, lifeBefore = 8000)))
    }

    @Test
    fun `yugi destroyed monsters speak only when strong, and the rival gets the o3 scene`() {
        val strong = Info(atk = 2400)
        assertEquals("reaction_o3", yugi().react(Trigger(Kind.DESTROY, 1, 5, strong))!!.layout)
        assertEquals("yugi_18.wav", yugi().react(Trigger(Kind.DESTROY, 0, 5, strong))!!.voice)
        assertNull(yugi().react(Trigger(Kind.DESTROY, 1, 5, Info(atk = 1500))))
        assertNull(yugi().react(Trigger(Kind.DESTROY, 1, 5, Info(type = 22, atk = 3000))))
    }

    @Test
    fun `yugi swords of revealing light raises the gofu scene and signature summons their own`() {
        assertTrue(yugi().react(Trigger(Kind.CARD, 1, 0x15b, Info(type = 22)))!!.gofu)
        assertTrue(yugi().react(Trigger(Kind.SUMMON, 1, 0x15, Info(atk = 2500), summonCode = 1))!!.signatureSummon)
        assertEquals("reaction_o4", yugi().react(Trigger(Kind.SUMMON, 0, 99, Info(atk = 2500), summonCode = 1))!!.layout)
    }

    @Test
    fun `kaiba life point selection follows the 4028e0 table`() {
        val light = kaiba().react(Trigger(Kind.LP, 1, delta = -400, lifeBefore = 8000))!!
        assertEquals("reaction02", light.layout)
        assertEquals("ka33.wav", light.voice)
        val lethal = kaiba().react(Trigger(Kind.LP, 1, delta = -9000, lifeBefore = 8000))!!
        assertEquals("reaction07", lethal.layout)
        assertEquals("ka38.wav", lethal.voice)
    }

    @Test
    fun `kaiba strong summon chains the card line after the portrait line`() {
        val r = kaiba(1).react(Trigger(Kind.SUMMON, 1, 0x17b, Info(atk = 3000), summonCode = 1))!!
        assertEquals("reaction08", r.layout)
        assertEquals("ka05.wav", r.voice)
        assertEquals("ka14.wav", r.voiceAfter)
    }

    @Test
    fun `joey reacts to strong destroyed monsters and flips only once per eight turns`() {
        assertNotNull(joey().react(Trigger(Kind.DESTROY, 1, 5, Info(atk = 2100, level = 6))))
        assertNull(joey().react(Trigger(Kind.DESTROY, 1, 5, Info(atk = 2100, level = 4))))
        val j = joey()
        assertNotNull(j.react(Trigger(Kind.FLIP, 1, 5, turn = 0)))
        assertNull(j.react(Trigger(Kind.FLIP, 1, 5, turn = 3)))
        assertNotNull(j.react(Trigger(Kind.FLIP, 1, 5, turn = 8)))
    }
}

package com.reaprojects.poc.ui

import com.reaprojects.poc.ui.PortraitAnimation.Frame
import com.reaprojects.poc.ui.PortraitAnimation.Group
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PortraitAnimationTest {
    private fun frames(n: Int) = List(n) { Frame("f$it", it * 10, it * 5) }

    @Test
    fun `mouth cycles through shapes and the eyes group only blinks in the first eight ticks of 32`() {
        val mouth = Group(1, frames(2))
        assertTrue(PortraitAnimation.poses(mouth, 0, 0, 0).isEmpty())  // shape 0: base only
        assertEquals(0, PortraitAnimation.poses(mouth, 0, 0, 2).single().frame)
        assertEquals(1, PortraitAnimation.poses(mouth, 0, 0, 4).single().frame)
        val eyes = Group(2, frames(2))
        assertTrue(PortraitAnimation.poses(eyes, 0, 0, 10).isEmpty())  // tick & 0x18 set
        assertEquals(1, PortraitAnimation.poses(eyes, 0, 0, 36).single().frame)
    }

    @Test
    fun `sweat waits for half the voice then steps every two ticks up to count minus one`() {
        val sweat = Group(4003, frames(4))
        assertTrue(PortraitAnimation.poses(sweat, 15, 0, 0).isEmpty())  // voice 32 ticks, half = 16
        assertEquals(0, PortraitAnimation.poses(sweat, 16, 0, 0).single().frame)
        assertEquals(3, PortraitAnimation.poses(sweat, 100, 0, 0).single().frame)
    }

    @Test
    fun `a frame code appears at half the voice and step code 7 starts at tick 8`() {
        assertTrue(PortraitAnimation.poses(Group(4, frames(1)), 15, 0, 0).isEmpty())
        assertEquals(1, PortraitAnimation.poses(Group(4, frames(1)), 16, 0, 0).size)
        assertTrue(PortraitAnimation.poses(Group(7, frames(3)), 7, 0, 0).isEmpty())
        assertEquals(1, PortraitAnimation.poses(Group(7, frames(3)), 11, 0, 0).single().frame)
        assertEquals(2, PortraitAnimation.poses(Group(7, frames(3)), 99, 0, 0).single().frame)
    }

    @Test
    fun `sparkle draws two centred sprites and fade ramps alpha to one in 60 ticks`() {
        val spark = PortraitAnimation.poses(Group(5, frames(2)), 3, 0, 0)
        assertEquals(2, spark.size)
        assertTrue(spark.all { it.centered && it.alpha in 0f..1f })
        assertEquals(0f, PortraitAnimation.poses(Group(6, frames(1)), 0, 0, 0).single().alpha, 0f)
        assertEquals(1f, PortraitAnimation.poses(Group(6, frames(1)), 60, 0, 0).single().alpha, 0f)
    }

    @Test
    fun `joey hand slides to its second position by tick 16`() {
        val hand = Group(11, listOf(Frame("a", 0, 0), Frame("b", 160, 80)))
        assertEquals(0, PortraitAnimation.poses(hand, 0, 0, 0).single().x)
        val end = PortraitAnimation.poses(hand, 16, 0, 0).single()
        assertEquals(160, end.x)
        assertEquals(80, end.y)
    }
}

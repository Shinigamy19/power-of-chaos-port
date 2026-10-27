package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.roundToLong

/**
 * T53 (S16): the card flip.
 *
 * Ground truth: original capture `og/demo_b.mkv`, opponent monster zone 4,
 * frames 1461..1469 (48.700..48.967 s at 30 fps). The card's silhouette was
 * measured against the same zone's marble in a card-free frame, so these are
 * the card's own pixels:
 *
 * ```
 * frame  height  height/62
 *  1461    62      1.000
 *  1462    60      0.968
 *  1463    55      0.887
 *  1464    47      0.758
 *  1465     0      0.000
 *  1466    47      0.758
 *  1467    55      0.887
 *  1468    60      0.968
 *  1469    62      1.000
 * ```
 *
 * The bottom edge stayed pinned at row 71 throughout, so the animation is a
 * bottom-anchored vertical squash, not a rotation. Clock injected, exactly like
 * [FlipPresenterTest].
 *
 * Note on the clock: it is in whole milliseconds while a frame is 33.33 ms, so
 * a sample taken at "frame N" can only land within one tick of the boundary.
 * The curve itself is asserted exactly through [CardFlipPresenter.heightAt];
 * the timeline assertions use the one-tick tolerance that the clock forces.
 */
class CardFlipPresenterTest {

    private var now = 1_000L
    private val presenter = CardFlipPresenter(clock = { now })

    private fun advance(ms: Long) {
        now += ms
    }

    /** A whole-millisecond instant for frame [n] of the original's clock. */
    private fun frameAt(n: Double): Long =
        (n * CardFlipPresenter.FRAME_MS).roundToLong()

    /** Puts the clock exactly at frame [n], without accumulating drift. */
    private fun seekFrame(n: Double) {
        now = START + frameAt(n)
    }

    @Test
    fun `the height curve is the measured one`() {
        val expected = floatArrayOf(
            1.000f, 0.968f, 0.887f, 0.758f, 0.000f,
            0.758f, 0.887f, 0.968f, 1.000f,
        )
        assertEquals(expected.size, CardFlipPresenter.HEIGHT.size)
        for (i in expected.indices) {
            assertEquals("frame $i height", expected[i], CardFlipPresenter.HEIGHT[i], 0.0005f)
        }
    }

    @Test
    fun `the flip lasts eight frames at thirty fps`() {
        assertEquals(8, CardFlipPresenter.FRAMES)
        assertEquals(30f, CardFlipPresenter.FPS, 0.0001f)
        assertEquals(4f, CardFlipPresenter.MID_FRAMES, 0.0001f)
        // Eight frames are 266.7 ms; the constant rounds up to 267 ms.
        val measured = CardFlipPresenter.FRAMES * CardFlipPresenter.FRAME_MS
        assertEquals(measured, CardFlipPresenter.DURATION_MS.toFloat(), 1.0f)
    }

    @Test
    fun `a reveal starts on the full back and ends on the full front`() {
        presenter.onFlip(player = 1, zone = 4, toFaceUp = true)

        val first = presenter.tick().single()
        assertEquals(1, first.player)
        assertEquals(4, first.zone)
        assertEquals("full card at frame 0", 1.000f, first.height, 0.0005f)
        assertFalse("still the back at frame 0", first.front)

        advance(frameAt(8.0) - 1)
        val last = presenter.tick().single()
        assertTrue("front by the last frame", last.front)
        assertEquals("full card again", 1.0f, last.height, 0.01f)
    }

    @Test
    fun `the face switches at the midpoint`() {
        presenter.onFlip(player = 1, zone = 4, toFaceUp = true)

        seekFrame(3.9)
        assertFalse("just before the midpoint still shows the back",
            presenter.tick().single().front)

        seekFrame(4.1)
        assertTrue("just after the midpoint, the front",
            presenter.tick().single().front)
    }

    @Test
    fun `flipping face down mirrors the midpoint`() {
        presenter.onFlip(player = 0, zone = 2, toFaceUp = false)

        seekFrame(3.9)
        assertTrue("just before the midpoint still shows the front",
            presenter.tick().single().front)

        seekFrame(4.1)
        assertFalse("just after the midpoint, the back",
            presenter.tick().single().front)
    }

    @Test
    fun `the card collapses to nothing at the midpoint and unfolds symmetrically`() {
        presenter.onFlip(player = 1, zone = 4, toFaceUp = true)

        // Frames 1..7, each sampled at its own boundary. Frame 0 is the start
        // and the run ends at the duration, so both are covered by their own
        // tests; the seam here is the curve's shape.
        val heights = ArrayList<Float>()
        for (n in 1..7) {
            seekFrame(n.toDouble())
            heights.add(presenter.tick().single().height)
        }

        assertEquals(7, heights.size)
        // Frame 4 is the midpoint: the card is a hairline, not a full card.
        assertTrue("midpoint collapses the card", heights[3] < 0.02f)
        // The curve is symmetric: frame n and frame 8-n agree.
        for (n in 1..3) {
            assertEquals(
                "frame $n mirrors frame ${8 - n}",
                heights[n - 1], heights[7 - n], 0.005f,
            )
        }
        // Closing, then opening.
        for (n in 1..3) assertTrue("closing at $n", heights[n] <= heights[n - 1])
        for (n in 4..6) assertTrue("opening at $n", heights[n] >= heights[n - 1])
    }

    @Test
    fun `the height is linearly interpolated between measured frames`() {
        val lo = CardFlipPresenter.HEIGHT[2]
        val hi = CardFlipPresenter.HEIGHT[3]
        assertEquals((lo + hi) / 2f, CardFlipPresenter.heightAt(2.5f), 0.0005f)
        assertEquals(
            CardFlipPresenter.HEIGHT[0],
            CardFlipPresenter.heightAt(-3f), 0.0005f,
        )
        assertEquals(
            "clamped past the last frame",
            CardFlipPresenter.HEIGHT[CardFlipPresenter.FRAMES],
            CardFlipPresenter.heightAt(99f), 0.0005f,
        )
    }

    @Test
    fun `the run ends after the measured duration`() {
        presenter.onFlip(player = 1, zone = 4, toFaceUp = true)
        assertTrue(presenter.isActive)

        advance(CardFlipPresenter.DURATION_MS - 1)
        assertEquals(1, presenter.tick().size)

        advance(1)
        assertTrue("finished flips are dropped", presenter.tick().isEmpty())
        assertFalse(presenter.isActive)
        assertNull(presenter.dueInMs())
    }

    @Test
    fun `dueInMs tracks the next frame boundary`() {
        presenter.onFlip(player = 1, zone = 4, toFaceUp = true)
        val due = presenter.dueInMs()
        assertNotNull(due)
        assertTrue(
            "due within one frame",
            due!! > 0 && due <= CardFlipPresenter.FRAME_MS.toLong(),
        )

        advance(due)
        assertEquals(1, presenter.tick().size)
        assertTrue(presenter.dueInMs()!! <= CardFlipPresenter.FRAME_MS.toLong())
    }

    @Test
    fun `a second flip on the same zone replaces the running one`() {
        presenter.onFlip(player = 1, zone = 4, toFaceUp = true)
        advance(frameAt(3.0))
        presenter.onFlip(player = 1, zone = 4, toFaceUp = false)

        val flips = presenter.tick()
        assertEquals("one flip per zone, never two", 1, flips.size)
        assertEquals("restarted at frame 0", 1.000f, flips.single().height, 0.0005f)
    }

    @Test
    fun `two zones flip independently`() {
        presenter.onFlip(player = 1, zone = 4, toFaceUp = true)
        advance(frameAt(4.0))
        presenter.onFlip(player = 0, zone = 1, toFaceUp = true)

        val flips = presenter.tick()
        assertEquals(2, flips.size)
        val opp = flips.first { it.player == 1 && it.zone == 4 }
        val mine = flips.first { it.player == 0 && it.zone == 1 }
        assertTrue("the older flip is at its midpoint", opp.height < 0.02f)
        assertEquals("the newer flip is still full", 1f, mine.height, 0.0005f)
    }

    @Test
    fun `cancel clears every running flip`() {
        presenter.onFlip(player = 1, zone = 4, toFaceUp = true)
        presenter.cancel()
        assertTrue(presenter.tick().isEmpty())
        assertFalse(presenter.isActive)
        assertNull(presenter.dueInMs())
    }

    @Test
    fun `an idle presenter reports nothing`() {
        assertTrue(presenter.tick().isEmpty())
        assertNull(presenter.dueInMs())
        assertFalse(presenter.isActive)
    }

    private companion object {
        /** Arbitrary origin, so the clock is not at zero when a flip starts. */
        const val START = 1_000L
    }
}

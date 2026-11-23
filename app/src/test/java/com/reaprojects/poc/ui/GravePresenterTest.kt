package com.reaprojects.poc.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * S20.1 graveyard viewer: the panel model is pure Kotlin so the ORDER, the
 * labels and the empty case are pinned off-device; the Activity only renders
 * what this returns.
 *
 * Labels are the game's own strings: `dlg_textspa.bin` #327 "Mi Cementerio:"
 * and #328 "Cementerio del adversario:".
 */
class GravePresenterTest {

    private val names = mapOf(408 to "Metal Dragon", 556 to "Steel Ogre Grotto #1")

    @Test
    fun `the panel carries the game's own graveyard labels`() {
        assertEquals("Mi Cementerio:", GravePresenter.panel(0, emptyList(), names::get).title)
        assertEquals(
            "Cementerio del adversario:",
            GravePresenter.panel(1, emptyList(), names::get).title,
        )
    }

    @Test
    fun `rows keep the engine's graveyard order and resolve the card names`() {
        val panel = GravePresenter.panel(0, listOf(556, 408), names::get)
        assertEquals(listOf("Steel Ogre Grotto #1", "Metal Dragon"), panel.rows)
    }

    @Test
    fun `the panel carries the raw card ids so the viewer can render card art (bug 4)`() {
        // RE of Yugi_Pc.exe (0x42e820, duel/list/gravelist1.txt, list_grave.bmp):
        // the original's graveyard viewer shows rendered card FACE thumbnails
        // in a scrollable list, not a plain text list. The Activity needs the
        // raw ids (in engine order) to load miniArt; keep them in the pure
        // model so the mapping stays JVM-testable.
        val panel = GravePresenter.panel(0, listOf(556, 408), names::get)
        assertEquals(listOf(556, 408), panel.cards)
    }

    @Test
    fun `an empty pile opens its label with an empty list`() {
        val panel = GravePresenter.panel(1, emptyList(), names::get)
        assertTrue("an empty pile must still open", panel.rows.isEmpty())
        assertEquals("Cementerio del adversario:", panel.title)
    }

    @Test
    fun `an id missing from the catalog still gets a row`() {
        // A row must never vanish: the panel has to list exactly as many
        // cards as the pile holds.
        assertEquals(listOf("#9999"), GravePresenter.panel(0, listOf(9999), names::get).rows)
    }

    @Test
    fun `the parchment is cover-cropped, never stretched`() {
        // `duel/dialog/back.bmp` is a 363x208 parchment TEXTURE. Scaling it
        // into the panel's 300x360 box stretched the grain vertically and
        // squashed it horizontally, and the panel read as a flat brown slab.
        // Cover-crop keeps the source pixels at ONE uniform scale.
        val crop = GravePresenter.coverCrop(363, 208, 300, 360)
        // 360/208 = 1.73 is the binding ratio: the height fills exactly and
        // the width is trimmed to keep the destination aspect.
        assertEquals(208, crop.height)
        assertEquals(0, crop.top)
        // 300 * 208 / 360 = 173.3: the source is scaled UP by 1.73, so the
        // crop keeps the full height and takes only 173 of the 363 columns.
        assertEquals(300f * 208f / 360f, crop.width.toFloat(), 0.5f)
        assertTrue("the crop is centered", abs(crop.left - (363 - crop.width) / 2) <= 1)
        // The crop's aspect equals the DESTINATION aspect, else the draw
        // stretches again.
        val cropAspect = crop.width.toFloat() / crop.height
        assertTrue(
            "crop aspect $cropAspect must match destination ${300f / 360f}",
            abs(cropAspect - 300f / 360f) < 0.02f,
        )
        // The same texture in a WIDE box: now the width binds and the height
        // trims instead.
        val wide = GravePresenter.coverCrop(363, 208, 400, 200)
        assertEquals(363, wide.width)
        assertEquals(0, wide.left)
        assertTrue("the wide crop trims the height", wide.height < 208)
    }
}

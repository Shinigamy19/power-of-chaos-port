package com.reaprojects.poc.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * S21.2/S21.5: decoding of the packed `fusionOptions` array the native engine
 * returns (fixed 8-int records `[result, count, src0, i0, src1, i1, src2, i2]`,
 * src 0 = hand, 1 = monster zone).
 */
class FusionOptionsTest {

    @Test
    fun `decodes one two-material hand record`() {
        // Metal Dragon (408) <= Steel Ogre Grotto #1 (hand 1) + Lesser Dragon
        // (hand 2) - the measured anchor recipe, both materials in hand.
        val options = FusionOptions.decode(intArrayOf(408, 2, 0, 1, 0, 2, 0, 0))
        assertEquals(1, options.size)
        assertEquals(408, options[0].result)
        assertEquals(
            listOf(FusionMaterial(false, 1), FusionMaterial(false, 2)),
            options[0].materials,
        )
    }

    @Test
    fun `decodes a field plus hand record`() {
        // The recorded original case (L101): Steel Ogre Grotto #1 is on the
        // field (zone 0) and Lesser Dragon still in hand (slot 2).
        val options = FusionOptions.decode(intArrayOf(408, 2, 1, 0, 0, 2, 0, 0))
        assertEquals(1, options.size)
        assertEquals(
            listOf(FusionMaterial(true, 0), FusionMaterial(false, 2)),
            options[0].materials,
        )
    }

    @Test
    fun `decodes a three-material record`() {
        // Blue-Eyes Ultimate Dragon (379) <= three Blue-Eyes White Dragon:
        // id 0 is a REAL card, so the third slot is meaningful.
        val options = FusionOptions.decode(intArrayOf(379, 3, 0, 4, 0, 6, 0, 7))
        assertEquals(1, options.size)
        assertEquals(379, options[0].result)
        assertEquals(
            listOf(FusionMaterial(false, 4), FusionMaterial(false, 6), FusionMaterial(false, 7)),
            options[0].materials,
        )
    }

    @Test
    fun `decodes several records in the engine's order`() {
        val options = FusionOptions.decode(
            intArrayOf(
                408, 2, 0, 1, 0, 2, 0, 0,
                379, 3, 0, 4, 0, 6, 0, 7,
            ),
        )
        assertEquals(listOf(408, 379), options.map { it.result })
    }

    @Test
    fun `empty answer decodes to no options`() {
        assertTrue(FusionOptions.decode(IntArray(0)).isEmpty())
        // Fewer ints than one record cannot be a record either.
        assertTrue(FusionOptions.decode(intArrayOf(408, 2, 0, 1)).isEmpty())
    }

    @Test
    fun `a trailing partial record is ignored instead of throwing`() {
        val options = FusionOptions.decode(intArrayOf(408, 2, 0, 1, 0, 2, 0, 0, 379, 3))
        assertEquals(1, options.size)
        assertEquals(408, options[0].result)
    }

    @Test
    fun `a record with an impossible material count is discarded`() {
        // The data only holds widths 2 and 3; anything else would make the
        // caller index into slots that do not exist.
        assertTrue(FusionOptions.decode(intArrayOf(408, 0, 0, 0, 0, 0, 0, 0)).isEmpty())
        assertTrue(FusionOptions.decode(intArrayOf(408, 1, 0, 3, 0, 0, 0, 0)).isEmpty())
        assertTrue(FusionOptions.decode(intArrayOf(408, 4, 0, 3, 0, 4, 0, 5)).isEmpty())
    }

    @Test
    fun `a record with a negative index is discarded`() {
        // A negative index names no card; submitting it could only be rejected.
        assertTrue(FusionOptions.decode(intArrayOf(408, 2, 0, -1, 0, 2, 0, 0)).isEmpty())
    }

    @Test
    fun `encodeRefs round-trips the materials into the flat engine payload`() {
        val materials = listOf(FusionMaterial(true, 0), FusionMaterial(false, 2))
        assertEquals(listOf(1, 0, 0, 2), FusionOptions.encodeRefs(materials).toList())
    }
}

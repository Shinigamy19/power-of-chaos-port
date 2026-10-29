package com.reaprojects.poc.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * S21.2: decoding of the packed `fusionOptions` array the native engine
 * returns (fixed 5-int records `[result, count, i0, i1, i2]`).
 */
class FusionOptionsTest {

    @Test
    fun `decodes one two-material record into result and hand indices`() {
        // Metal Dragon (408) <= Steel Ogre Grotto #1 (hand 1) + Lesser Dragon
        // (hand 2) - the measured anchor recipe.
        val options = FusionOptions.decode(intArrayOf(408, 2, 1, 2, 0))
        assertEquals(1, options.size)
        assertEquals(408, options[0].result)
        assertEquals(listOf(1, 2), options[0].materialIndices)
    }

    @Test
    fun `decodes a three-material record`() {
        // Blue-Eyes Ultimate Dragon (379) <= three Blue-Eyes White Dragon:
        // id 0 is a REAL card, so the third slot is meaningful.
        val options = FusionOptions.decode(intArrayOf(379, 3, 4, 6, 7))
        assertEquals(1, options.size)
        assertEquals(379, options[0].result)
        assertEquals(listOf(4, 6, 7), options[0].materialIndices)
    }

    @Test
    fun `decodes several records in the engine's order`() {
        val options = FusionOptions.decode(intArrayOf(408, 2, 1, 2, 0, 379, 3, 4, 6, 7))
        assertEquals(listOf(408, 379), options.map { it.result })
    }

    @Test
    fun `empty answer decodes to no options`() {
        assertTrue(FusionOptions.decode(IntArray(0)).isEmpty())
        // Fewer ints than one record cannot be a record either.
        assertTrue(FusionOptions.decode(intArrayOf(408, 2, 1)).isEmpty())
    }

    @Test
    fun `a trailing partial record is ignored instead of throwing`() {
        val options = FusionOptions.decode(intArrayOf(408, 2, 1, 2, 0, 379, 3))
        assertEquals(1, options.size)
        assertEquals(408, options[0].result)
    }

    @Test
    fun `a record with an impossible material count is discarded`() {
        // The data only holds widths 2 and 3; anything else would make the
        // caller index into slots that do not exist.
        assertTrue(FusionOptions.decode(intArrayOf(408, 0, 0, 0, 0)).isEmpty())
        assertTrue(FusionOptions.decode(intArrayOf(408, 1, 3, 0, 0)).isEmpty())
        assertTrue(FusionOptions.decode(intArrayOf(408, 4, 3, 4, 5)).isEmpty())
    }
}

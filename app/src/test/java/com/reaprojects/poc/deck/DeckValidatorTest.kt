package com.reaprojects.poc.deck

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Deck legality rules verified in S10/L12: size 40..60, max 3 copies per
 * id (the community "limited" approximation — the true limited/forbidden
 * tables have no identified data source yet) and forward-only pool
 * membership (a card is legal in game G iff its mask carries G's bit).
 */
class DeckValidatorTest {

    // Shared master masks: yugi ids usable everywhere, kaiba-only ids,
    // joey-only ids (the S8 forward-only mask convention).
    private val masks: Map<Int, Int> = buildMap {
        for (id in 1..30) put(id, 0b111)
        for (id in 101..104) put(id, 0b110)
        for (id in 201..204) put(id, 0b100)
    }
    private val yugiBit = 0b001
    private val kaibaBit = 0b010

    /** 40 cards, every id at most 3 copies (13x3 + 1). */
    private fun deck40(): List<Int> = (1..13).flatMap { listOf(it, it, it) } + 14

    /**
     * 60 cards at the size upper bound (20 ids x 3 copies). Ids 16..20 are
     * the Exodia pieces (limit 1 in the original), so they are skipped.
     */
    private fun deck60(): List<Int> = ((1..15) + (21..25)).flatMap { listOf(it, it, it) }

    /** Legal 40-card deck for Kaiba including its own pool-only cards. */
    private fun kaibaDeck(): List<Int> = (101..104).toList() + (1..12).flatMap { listOf(it, it, it) }

    // ------------------------------------------------------------ validate

    @Test
    fun `a 40 card deck of pool cards is valid`() {
        val result = DeckValidator.validate(deck40(), masks, yugiBit)
        assertTrue(result.ok)
        assertEquals(emptyList<String>(), result.errors)
    }

    @Test
    fun `a 60 card deck is valid at the size upper bound`() {
        val result = DeckValidator.validate(deck60(), masks, yugiBit)
        assertTrue(result.ok)
    }

    @Test
    fun `the original limit list caps Exodia and Pot of Greed at one copy and others at two`() {
        assertEquals(1, CardLimits.maxCopies(16))      // Exodia piece
        assertEquals(1, CardLimits.maxCopies(1010))    // Pot of Greed
        assertEquals(1, CardLimits.maxCopies(1027))    // Change of Heart
        assertEquals(2, CardLimits.maxCopies(1157))
        assertEquals(3, CardLimits.maxCopies(1005))    // not on the list
    }

    @Test
    fun `a limited card with too many copies is reported with its own limit`() {
        val masksWithLimited = masks + mapOf(1010 to 0b111, 1157 to 0b111)
        val base = (1..12).flatMap { listOf(it, it, it) }
        val result = DeckValidator.validate(base + listOf(1010, 1010, 1157, 1157, 1157), masksWithLimited, yugiBit)
        assertFalse(result.ok)
        assertTrue(result.message, result.message.contains("#1010 tiene 2 copias (máximo 1)"))
        assertTrue(result.message, result.message.contains("#1157 tiene 3 copias (máximo 2)"))
    }

    @Test
    fun `a 39 card deck reports the size error in Spanish`() {
        val result = DeckValidator.validate(deck40().dropLast(1), masks, yugiBit)
        assertFalse(result.ok)
        assertTrue("message: ${result.message}", result.message.contains("39"))
        assertTrue("message: ${result.message}", result.message.contains("40"))
        assertTrue("message: ${result.message}", result.message.contains("60"))
    }

    @Test
    fun `a 61 card deck reports the size error`() {
        val cards = deck60() + 21  // 61 cards, no id above 3 copies
        val result = DeckValidator.validate(cards, masks, yugiBit)
        assertFalse(result.ok)
        assertTrue("message: ${result.message}", result.message.contains("61"))
        assertTrue("message: ${result.message}", result.message.contains("40"))
    }

    @Test
    fun `more than three copies of one id are rejected`() {
        val cards = deck40() + 1  // 41 cards (size ok), id 1 now has 4 copies
        val result = DeckValidator.validate(cards, masks, yugiBit)
        assertFalse(result.ok)
        assertTrue("message: ${result.message}", result.message.contains("#1"))
        assertTrue("message: ${result.message}", result.message.contains("4"))
        assertTrue("message: ${result.message}", result.message.contains("3"))
    }

    @Test
    fun `a card whose mask lacks the game bit is rejected by id`() {
        val cards = (1..12).flatMap { listOf(it, it, it) } + listOf(101, 102, 103, 104)
        val result = DeckValidator.validate(cards, masks, yugiBit)
        assertFalse(result.ok)
        assertTrue("message: ${result.message}", result.message.contains("#101"))
        assertTrue("the forward-only criterion must be named", result.message.contains("hacia adelante"))
    }

    @Test
    fun `a card absent from the pool map is rejected by id`() {
        val cards = deck40().dropLast(1) + 999
        val result = DeckValidator.validate(cards, masks, yugiBit)
        assertFalse(result.ok)
        assertTrue("message: ${result.message}", result.message.contains("#999"))
    }

    @Test
    fun `a deck saved for kaiba loaded under yugi lists every illegal id`() {
        // S10: "un deck del juego A es rechazado por B si contiene cartas
        // fuera del pool de B" — the user must SEE which ids were rejected.
        val result = DeckValidator.validate(kaibaDeck(), masks, yugiBit)
        assertFalse(result.ok)
        for (id in 101..104) {
            assertTrue("illegal id #$id must be listed: ${result.message}", result.message.contains("#$id"))
        }
        // Size and copies are fine: only the pool criterion rejects it.
        assertEquals(1, result.errors.size)
    }

    @Test
    fun `the same deck validates for kaiba (forward-only direction works)`() {
        val result = DeckValidator.validate(kaibaDeck(), masks, kaibaBit)
        assertTrue(result.ok)
    }

    // ------------------------------------------------------- status strings

    @Test
    fun `status without a saved deck offers the random fallback`() {
        val text = DeckValidator.deckStatusText(LoadResult.Missing, "yugi", masks, yugiBit)
        assertEquals("Sin mazo (se usará el predeterminado del juego)", text)
    }

    @Test
    fun `status for a corrupt deck file reports it as invalid`() {
        val text = DeckValidator.deckStatusText(LoadResult.Corrupt, "yugi", masks, yugiBit)
        assertTrue("text: $text", text.startsWith("Mazo inválido"))
        assertTrue("text: $text", text.contains("dañado"))
    }

    @Test
    fun `status for a valid deck shows the count and the checkmark`() {
        val result = LoadResult.Loaded(DeckModel(DeckModel.FORMAT, "yugi", deck40()))
        val text = DeckValidator.deckStatusText(result, "yugi", masks, yugiBit)
        assertEquals("Mazo: 40 cartas ✓", text)
    }

    @Test
    fun `status for a cross-game deck surfaces the origin and the illegal ids`() {
        val result = LoadResult.Loaded(DeckModel(DeckModel.FORMAT, "kaiba", kaibaDeck()))
        val text = DeckValidator.deckStatusText(result, "yugi", masks, yugiBit)
        assertTrue("text: $text", text.startsWith("Mazo inválido"))
        assertTrue("origin game must be named: $text", text.contains("kaiba"))
        assertTrue("illegal ids must be listed: $text", text.contains("#101"))
        assertTrue("illegal ids must be listed: $text", text.contains("#104"))
    }

    // ------------------------------------------------------------ plan

    @Test
    fun `plan uses the saved ids when the deck is valid`() {
        val result = LoadResult.Loaded(DeckModel(DeckModel.FORMAT, "yugi", deck40()))
        val plan = DeckValidator.plan(result, "yugi", masks, yugiBit)
        assertNotNull(plan.ids)
        assertArrayEquals(deck40().toIntArray(), plan.ids)
        assertNull(plan.notice)
    }

    @Test
    fun `plan falls back to a random deck when nothing is saved`() {
        val plan = DeckValidator.plan(LoadResult.Missing, "yugi", masks, yugiBit)
        assertNull(plan.ids)
        assertNull(plan.notice)
    }

    @Test
    fun `plan falls back with a visible notice when the deck is invalid`() {
        val result = LoadResult.Loaded(DeckModel(DeckModel.FORMAT, "kaiba", kaibaDeck()))
        val plan = DeckValidator.plan(result, "yugi", masks, yugiBit)
        assertNull(plan.ids)
        assertNotNull("the rejection must be surfaced, never silent", plan.notice)
        assertTrue("notice: ${plan.notice}", plan.notice!!.contains("#101"))
    }

    // ------------------------------------------------------ fusion deck (S19.5)

    private val subTypes: Map<Int, String> =
        mapOf(20 to "Fusion", 21 to "Fusion", 22 to "Normal")

    @Test
    fun `an empty fusion deck is valid`() {
        assertTrue(DeckValidator.validateFusion(emptyList(), subTypes, masks, yugiBit).ok)
    }

    @Test
    fun `fusion monsters of the pool are valid regardless of the main deck size`() {
        // The game's own text (dlg_textspa.bin #465): Fusion Deck cards do
        // not count toward the 40-card main-deck minimum, so four fusion
        // cards alone are legal here.
        val result = DeckValidator.validateFusion(listOf(20, 21, 21, 21), subTypes, masks, yugiBit)
        assertTrue("message: ${result.message}", result.ok)
    }

    @Test
    fun `more than three copies of a fusion card are rejected`() {
        val result = DeckValidator.validateFusion(listOf(20, 20, 20, 20), subTypes, masks, yugiBit)
        assertFalse(result.ok)
        assertTrue("message: ${result.message}", result.message.contains("#20"))
        assertTrue("message: ${result.message}", result.message.contains("4"))
    }

    @Test
    fun `a non-fusion card in the fusion deck is rejected by id`() {
        val result = DeckValidator.validateFusion(listOf(20, 22), subTypes, masks, yugiBit)
        assertFalse(result.ok)
        assertTrue("message: ${result.message}", result.message.contains("#22"))
        assertTrue("message: ${result.message}", result.message.contains("Fusión"))
    }

    @Test
    fun `a fusion card outside the loading game pool is rejected`() {
        val result = DeckValidator.validateFusion(listOf(101), mapOf(101 to "Fusion"), masks, yugiBit)
        assertFalse(result.ok)
        assertTrue("message: ${result.message}", result.message.contains("#101"))
    }

    @Test
    fun `plan carries the fusion ids of a valid deck`() {
        val result = LoadResult.Loaded(
            DeckModel(DeckModel.FORMAT, "yugi", deck40(), listOf(20)),
        )
        val plan = DeckValidator.plan(result, "yugi", masks, yugiBit)
        assertTrue("expected UseIds, got $plan", plan is PlayerDeckPlan.UseIds)
        val useIds = plan as PlayerDeckPlan.UseIds
        assertArrayEquals(deck40().toIntArray(), useIds.ids)
        assertArrayEquals(intArrayOf(20), useIds.fusionIds)
    }

    @Test
    fun `a legacy format 1 deck plans with an empty fusion deck`() {
        val result = LoadResult.Loaded(
            DeckModel(DeckModel.FORMAT_LEGACY, "yugi", deck40()),
        )
        val plan = DeckValidator.plan(result, "yugi", masks, yugiBit) as PlayerDeckPlan.UseIds
        assertEquals(0, plan.fusionIds.size)
    }

    // --------------------------------------------------------------- validateSide

    @Test
    fun `side deck empty is valid`() {
        assertEquals(ValidationResult.VALID, DeckValidator.validateSide(emptyList(), masks, yugiBit))
    }

    @Test
    fun `side deck up to 15 cards is valid`() {
        val side = (1..15).toList()
        assertTrue(DeckValidator.validateSide(side, masks, yugiBit).ok)
    }

    @Test
    fun `side deck over 15 cards is invalid`() {
        val side = (1..16).toList()
        assertFalse(DeckValidator.validateSide(side, masks, yugiBit).ok)
    }

    @Test
    fun `side deck enforces the 3-copy cap`() {
        val side = listOf(1, 1, 1, 1)
        assertFalse(DeckValidator.validateSide(side, masks, yugiBit).ok)
    }

    @Test
    fun `side deck rejects cards outside the pool`() {
        val side = listOf(201) // joey-only
        assertFalse(DeckValidator.validateSide(side, masks, yugiBit).ok)
    }

}

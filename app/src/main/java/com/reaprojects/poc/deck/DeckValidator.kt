package com.reaprojects.poc.deck

/**
 * Deck legality for the trilogy as verified in S10/L12:
 *
 * - Size 40..60 cards.
 * - Max 3 copies per card id. This is the community's "limited"
 *   APPROXIMATION: the original games' true per-card limited/forbidden
 *   tables have no identified data source yet (documented L12 residual),
 *   so the 3-copy cap is the enforced stand-in and the rule that gets
 *   surfaced in the UI.
 * - Forward-only membership: a card is legal in game G iff its pool mask
 *   carries G's bit (bit0 yugi, bit1 kaiba, bit2 joey). This IS the S10
 *   criterion "un deck del juego A es rechazado por B si contiene cartas
 *   fuera del pool de B" — ids absent from the pool map are rejected too.
 *
 * Every error message is a localized Spanish string for the UI.
 */
data class ValidationResult(val ok: Boolean, val errors: List<String>) {
    val message: String get() = errors.joinToString(" ")

    companion object {
        val VALID = ValidationResult(true, emptyList())
    }
}

/** How a duel should start given the saved-deck state. */
sealed class PlayerDeckPlan {
    /** Ids of the saved deck (use the createDuelFromIds JNI path). */
    abstract val ids: IntArray?
    /** Non-null = the reason the saved deck was rejected; surface it. */
    abstract val notice: String?

    data class UseIds(override val ids: IntArray) : PlayerDeckPlan() {
        override val notice: String? = null
    }

    data class UseRandom(override val notice: String?) : PlayerDeckPlan() {
        override val ids: IntArray? = null
    }
}

/**
 * Deck status line variants shown by GameSelectActivity (S6). The four
 * deck states themselves are produced by
 * [DeckValidator.deckStatusText]; this covers the fifth display-only
 * state where no pack (and therefore no pool) is installed.
 */
object DeckStatus {
    const val PACK_MISSING_TEXT = "Sin content pack"
}

object DeckValidator {

    const val MIN_CARDS = 40
    const val MAX_CARDS = 60
    const val MAX_COPIES = 3

    /** Validates [cards] against the pool masks of the LOADING game. */
    fun validate(cards: List<Int>, poolMaskById: Map<Int, Int>, gameBit: Int): ValidationResult {
        val errors = mutableListOf<String>()

        if (cards.size < MIN_CARDS || cards.size > MAX_CARDS) {
            errors += "El mazo tiene ${cards.size} cartas; se requieren entre $MIN_CARDS y $MAX_CARDS."
        }

        val counts = cards.groupingBy { it }.eachCount()
        for ((id, copies) in counts.toSortedMap()) {
            if (copies > MAX_COPIES) {
                errors += "La carta #$id tiene $copies copias (máximo $MAX_COPIES)."
            }
        }

        val illegal = cards.distinct()
            .filter { id ->
                val mask = poolMaskById[id]
                mask == null || (mask and gameBit) == 0
            }
            .sorted()
        if (illegal.isNotEmpty()) {
            errors += "Fuera del pool de este juego (compatibilidad solo hacia adelante): #" +
                illegal.joinToString(", #") + "."
        }

        return if (errors.isEmpty()) ValidationResult.VALID else ValidationResult(false, errors)
    }

    /**
     * Deck status line for the game-select screen — the four observable
     * states: no deck, corrupt file, valid deck, rejected deck (with the
     * origin game and the specific illegal ids when it came from another
     * game's file).
     */
    fun deckStatusText(
        result: LoadResult,
        loadingGame: String,
        poolMaskById: Map<Int, Int>,
        gameBit: Int,
    ): String = when (result) {
        is LoadResult.Missing -> "Sin mazo (se usará el predeterminado del juego)"
        is LoadResult.Corrupt -> "Mazo inválido: archivo dañado o formato desconocido"
        is LoadResult.Loaded -> {
            val validation = validate(result.deck.cards, poolMaskById, gameBit)
            when {
                validation.ok -> "Mazo: ${result.deck.cards.size} cartas ✓"
                result.deck.game != loadingGame ->
                    "Mazo inválido (guardado para ${result.deck.game}): ${validation.message}"
                else -> "Mazo inválido: ${validation.message}"
            }
        }
    }

    /**
     * Decides how a duel starts: the saved ids when the deck validates for
     * the loading game, otherwise the fallback path with a non-null
     * [PlayerDeckPlan.notice] so the rejection is shown (never silent).
     * The fallback's actual deck is resolved by the activity: the pack's
     * starter `player.ydc` when it ships one, else a random bundle deck
     * (T24).
     */
    fun plan(
        result: LoadResult,
        loadingGame: String,
        poolMaskById: Map<Int, Int>,
        gameBit: Int,
    ): PlayerDeckPlan = when (result) {
        is LoadResult.Missing -> PlayerDeckPlan.UseRandom(null)
        is LoadResult.Corrupt ->
            PlayerDeckPlan.UseRandom(deckStatusText(result, loadingGame, poolMaskById, gameBit))
        is LoadResult.Loaded ->
            if (validate(result.deck.cards, poolMaskById, gameBit).ok) {
                PlayerDeckPlan.UseIds(result.deck.cards.toIntArray())
            } else {
                PlayerDeckPlan.UseRandom(
                    deckStatusText(result, loadingGame, poolMaskById, gameBit),
                )
            }
    }
}

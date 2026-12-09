package com.reaprojects.poc.deck
import com.reaprojects.poc.data.GameText.tr
import com.reaprojects.poc.data.GameText.tr

/**
 * Deck legality for the trilogy as verified in S10/L12:
 *
 * - Size 40..60 cards.
 * - Max 3 copies per card id, except the cards of the original's own limit
 *   list ([CardLimits], read from `Yugi_Pc.exe`): 1 or 2 copies.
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

    data class UseIds(
        override val ids: IntArray,
        /** Fusion Deck ids (S19.4); empty for a legacy format-1 deck. */
        val fusionIds: IntArray = IntArray(0),
    ) : PlayerDeckPlan() {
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
    val PACK_MISSING_TEXT: String get() = tr("Sin content pack")
}

object DeckValidator {

    const val MIN_CARDS = 40
    const val MAX_CARDS = 60
    const val MAX_COPIES = 3

    /** Validates [cards] against the pool masks of the LOADING game. */
    fun validate(cards: List<Int>, poolMaskById: Map<Int, Int>, gameBit: Int): ValidationResult {
        val errors = mutableListOf<String>()

        if (cards.size < MIN_CARDS || cards.size > MAX_CARDS) {
            errors += tr("El mazo tiene %s cartas; se requieren entre %s y %s.", cards.size, MIN_CARDS, MAX_CARDS)
        }

        val counts = cards.groupingBy { it }.eachCount()
        for ((id, copies) in counts.toSortedMap()) {
            val limit = CardLimits.maxCopies(id)
            if (copies > limit) {
                errors += tr("La carta #%s tiene %s copias (máximo %s).", id, copies, limit)
            }
        }

        val illegal = cards.distinct()
            .filter { id ->
                val mask = poolMaskById[id]
                mask == null || (mask and gameBit) == 0
            }
            .sorted()
        if (illegal.isNotEmpty()) {
            errors += tr("Fuera del pool de este juego (compatibilidad solo hacia adelante): #") +
                illegal.joinToString(", #") + "."
        }

        return if (errors.isEmpty()) ValidationResult.VALID else ValidationResult(false, errors)
    }

    // ------------------------------------------------------- fusion deck (S19.5)

    /** `sub_type` of a catalog record that belongs in the Fusion Deck. */
    const val FUSION_SUB_TYPE = "Fusion"

    /**
     * Validates the Fusion Deck (S19.5) against the pool masks of the
     * LOADING game plus the catalog's `sub_type`.
     *
     * Two rules, both from the game's own text:
     * - only Fusion monsters (`dlg_textspa.bin` #465: "Tu Fusion Deck esta
     *   compuesto unicamente por Cartas de Monstruo de Fusion");
     * - it does NOT count toward the 40..60 main-deck requirement (#465:
     *   "las cartas de tu Fusion Deck no cuentan de cara al requisito
     *   minimo de 40 cartas de tu Deck"), so there is no size rule here.
     *
     * The 3-copy cap and the forward-only pool rule are the same ones the
     * main deck uses.
     */
    fun validateFusion(
        fusion: List<Int>,
        subTypeById: Map<Int, String>,
        poolMaskById: Map<Int, Int>,
        gameBit: Int,
    ): ValidationResult {
        if (fusion.isEmpty()) return ValidationResult.VALID
        val errors = mutableListOf<String>()

        val counts = fusion.groupingBy { it }.eachCount()
        for ((id, copies) in counts.toSortedMap()) {
            val limit = CardLimits.maxCopies(id)
            if (copies > limit) {
                errors += tr("La carta de fusión #%s tiene %s copias (máximo %s).", id, copies, limit)
            }
        }

        val notFusion = fusion.distinct()
            .filter { id -> subTypeById[id] != FUSION_SUB_TYPE }
            .sorted()
        if (notFusion.isNotEmpty()) {
            errors += tr("Solo Monstruos de Fusión van en el mazo de fusión: #") +
                notFusion.joinToString(", #") + "."
        }

        val illegal = fusion.distinct()
            .filter { id ->
                val mask = poolMaskById[id]
                mask == null || (mask and gameBit) == 0
            }
            .sorted()
        if (illegal.isNotEmpty()) {
            errors += tr("Fuera del pool de este juego (mazo de fusión): #") +
                illegal.joinToString(", #") + "."
        }

        return if (errors.isEmpty()) ValidationResult.VALID else ValidationResult(false, errors)
    }

    const val MAX_SIDE_CARDS = 15

    /**
     * Validates the Side Deck (S11.4): 0..15 cards, max 3 copies, forward-only
     * pool. Any card type is allowed (the Side Deck is unrestricted by type).
     */
    fun validateSide(
        side: List<Int>,
        poolMaskById: Map<Int, Int>,
        gameBit: Int,
    ): ValidationResult {
        if (side.isEmpty()) return ValidationResult.VALID
        val errors = mutableListOf<String>()
        if (side.size > MAX_SIDE_CARDS) {
            errors += tr("El mazo lateral tiene %s cartas; máximo %s.", side.size, MAX_SIDE_CARDS)
        }
        val counts = side.groupingBy { it }.eachCount()
        for ((id, copies) in counts.toSortedMap()) {
            val limit = CardLimits.maxCopies(id)
            if (copies > limit) {
                errors += tr("La carta #%s tiene %s copias en el mazo lateral (máximo %s).", id, copies, limit)
            }
        }
        val illegal = side.distinct()
            .filter { id ->
                val mask = poolMaskById[id]
                mask == null || (mask and gameBit) == 0
            }
            .sorted()
        if (illegal.isNotEmpty()) {
            errors += tr("Fuera del pool de este juego (mazo lateral): #") +
                illegal.joinToString(", #") + "."
        }
        return if (errors.isEmpty()) ValidationResult.VALID else ValidationResult(false, errors)
    }
    /**
     * Deck status line for the game-select screen — the four observable
     * origin game and the specific illegal ids when it came from another
     * game's file).
     */
    fun deckStatusText(
        result: LoadResult,
        loadingGame: String,
        poolMaskById: Map<Int, Int>,
        gameBit: Int,
    ): String = when (result) {
        is LoadResult.Missing -> tr("Sin mazo (se usará el predeterminado del juego)")
        is LoadResult.Corrupt -> tr("Mazo inválido: archivo dañado o formato desconocido")
        is LoadResult.Loaded -> {
            val validation = validate(result.deck.cards, poolMaskById, gameBit)
            val fusionSuffix =
                if (result.deck.fusion.isEmpty()) "" else " · fusion: ${result.deck.fusion.size}"
            when {
                validation.ok -> tr("Mazo: %s cartas ✓%s", result.deck.cards.size, fusionSuffix)
                result.deck.game != loadingGame ->
                    tr("Mazo inválido (guardado para %s): %s", result.deck.game, validation.message)
                else -> tr("Mazo inválido: %s", validation.message)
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
                PlayerDeckPlan.UseIds(
                    result.deck.cards.toIntArray(),
                    result.deck.fusion.toIntArray(),
                )
            } else {
                PlayerDeckPlan.UseRandom(
                    deckStatusText(result, loadingGame, poolMaskById, gameBit),
                )
            }
    }
}

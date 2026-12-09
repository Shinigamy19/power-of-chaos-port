package com.reaprojects.poc.deck

/**
 * The original's own card limit list, read from `Yugi_Pc.exe` (file offset
 * 0x1AA77C, 41 pairs of `u16 card id, u16 copies`, next to the fusion
 * tables). A card absent from the list keeps the general cap of
 * [DeckValidator.MAX_COPIES] copies.
 *
 * - 1 copy: the five Exodia pieces (16..20), Pot of Greed, Graceful
 *   Charity, Change of Heart, Dark Hole, Raigeki, Monster Reborn, Mirror
 *   Force and the other cards of [ONE_COPY].
 * - 2 copies: [TWO_COPIES].
 *
 * The id 1150 appears twice in the original table; one entry is enough.
 */
object CardLimits {
    val ONE_COPY: Set<Int> = setOf(
        20, 17, 19, 16, 18, 1010, 968, 1027, 335, 336, 1008, 1056, 1071, 1070, 1081, 1077,
        1068, 1106, 1065, 347, 1221, 573, 1154, 751, 1150, 1160, 1095, 1314, 47, 1061, 671,
        1214, 939, 1450, 1449, 474,
    )

    val TWO_COPIES: Set<Int> = setOf(1157, 1147, 1163, 590)

    /** Copies of [id] a deck may hold. */
    fun maxCopies(id: Int): Int = when (id) {
        in ONE_COPY -> 1
        in TWO_COPIES -> 2
        else -> DeckValidator.MAX_COPIES
    }

    // --- Reglas completas del editor original (reference native_card_limits.gd,
    // de Y53fd30 / Ka542400 / Jo5be190): además de la tabla hay cartas
    // PROHIBIDAS, un override por flags nativos y reglas propias de Joey.

    /** Prohibidas en el mazo (0 copias). */
    val FORBIDDEN: Set<Int> = setOf(1902, 1903, 1910, 1911, 1912, 1920, 1921, 1922, 1923)

    /** Prohibidas para Joey: con el byte nativo +0x10ee distinto de 0 quedan en 0; si no, 1. */
    val JOEY_FORBIDDEN: Set<Int> = setOf(1106, 1071, 1081, 1027, 336, 671, 1154)

    /** Limitadas a 1 en el mazo de Joey. */
    val JOEY_LIMITED: Set<Int> = setOf(
        474, 47, 573, 751, 20, 17, 19, 16, 18, 1070, 1061, 1077, 1068, 1010, 1008, 1449,
        1221, 968, 1065, 1160, 347, 335, 1450, 1056, 1150, 939, 1214, 1095,
    )

    /**
     * Copias máximas por juego, igual que el editor del original.
     * [limitFlags]: bit 0 fuerza el tope general sobre la tabla.
     * [joeyBlockByte]: byte +0x10ee del bloque de Joey (null = no disponible).
     */
    fun maxCopiesForGame(game: String, id: Int, limitFlags: Int = 0, joeyBlockByte: Int? = null): Int {
        if (game == "joey") {
            if (id in JOEY_FORBIDDEN) return if (joeyBlockByte != null && joeyBlockByte != 0) 0 else 1
            if (id in JOEY_LIMITED) return 1
            return if (id == 1163 || id == 590 || id == 1157) 2 else DeckValidator.MAX_COPIES
        }
        if (id in FORBIDDEN) return 0
        if (limitFlags and 1 != 0) return DeckValidator.MAX_COPIES
        if (id in ONE_COPY) return 1
        return if (id in TWO_COPIES) 2 else DeckValidator.MAX_COPIES
    }
}

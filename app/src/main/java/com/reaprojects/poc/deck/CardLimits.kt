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
}

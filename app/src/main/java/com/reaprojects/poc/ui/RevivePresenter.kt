package com.reaprojects.poc.ui

/**
 * Monster Reborn asks two things in the original (footage
 * `2026-11-12_06-0*.mp4`): which monster of EITHER graveyard to revive
 * (a list), then its position. The choice travels to the engine as one int:
 * `1 + (gy_index shl 2) + (opponent_graveyard shl 1) + defense`
 * (see `Duel::activate_hand_spell`).
 */
object RevivePresenter {
    const val MONSTER_REBORN_ID = 1008
    const val ACTION_PICK = "revive"
    const val ACTION_POSITION = "revive_pos"

    /** Engine encoding of a pick: [side] 0 = own graveyard, 1 = the rival's. */
    fun code(index: Int, side: Int, defense: Boolean): Int =
        1 + (index shl 2) + (side shl 1) + (if (defense) 1 else 0)

    /**
     * One row per monster in the graveyards (own first); [gy] is
     * `[own, rival]` in ENGINE order, so the row's index is the engine's.
     */
    fun targets(
        gy: List<List<Int>>,
        isMonster: (Int) -> Boolean,
        label: (Int) -> String,
    ): List<PopupItem> {
        val rows = mutableListOf<PopupItem>()
        for (side in 0..1) {
            gy.getOrNull(side).orEmpty().forEachIndexed { index, id ->
                if (isMonster(id)) {
                    val owner = if (side == 0) "tuyo" else "rival"
                    rows += PopupItem("$ACTION_PICK:$index:$side", "${label(id)} ($owner)", true)
                }
            }
        }
        return rows
    }

    /** The position prompt for a picked target: attack, then defense. */
    fun positions(index: Int, side: Int): List<PopupItem> = listOf(
        PopupItem("$ACTION_POSITION:${code(index, side, false)}", "Posición de ataque", true),
        PopupItem("$ACTION_POSITION:${code(index, side, true)}", "Posición de defensa", true),
    )

    /** `revive:<index>:<side>` -> (index, side), or null for any other id. */
    fun parsePick(id: String): Pair<Int, Int>? {
        val parts = id.split(':')
        if (parts.size != 3 || parts[0] != ACTION_PICK) return null
        val index = parts[1].toIntOrNull() ?: return null
        val side = parts[2].toIntOrNull() ?: return null
        return index to side
    }

    /** `revive_pos:<code>` -> the engine choice, or null for any other id. */
    fun parsePosition(id: String): Int? {
        val parts = id.split(':')
        if (parts.size != 2 || parts[0] != ACTION_POSITION) return null
        return parts[1].toIntOrNull()
    }
}

/**
 * Change of Heart asks which rival monster to take (the original runs the
 * card's target filter over the rival's slots and lists the matches). The
 * choice travels to the engine as `1 + rival_zone`
 * (see `Duel::activate_hand_spell`), so it needs no new LAN message.
 */
object TakeControlPresenter {
    const val CHANGE_OF_HEART_ID = 1027
    const val ACTION_TAKE = "take"

    /** One row per rival monster, in zone order; face-down ones are unnamed. */
    fun targets(
        rivalMonsters: List<com.reaprojects.poc.engine.ZoneMonster?>,
        label: (Int) -> String,
    ): List<PopupItem> = rivalMonsters.mapIndexedNotNull { zone, monster ->
        monster?.let {
            val name = if (it.down) "Carta boca abajo" else label(it.id)
            PopupItem("$ACTION_TAKE:$zone", name, true)
        }
    }

    /** Engine choice for a row id, or null for any other id. */
    fun parse(id: String): Int? {
        val parts = id.split(':')
        if (parts.size != 2 || parts[0] != ACTION_TAKE) return null
        return parts[1].toIntOrNull()?.let { 1 + it }
    }
}

/**
 * Hane-Hane and Man-Eater Bug: when the monster flips, its owner picks ANY
 * monster on the field (the original's filter 0x5505b0 accepts both sides).
 * The pick travels as `1 + side * 5 + zone`, side 0 = the picker's own field
 * (see `Duel::choose_flip_target`).
 */
object FlipTargetPresenter {
    const val ACTION_FLIP = "flip"

    /** Rows for `mon = [own, rival]`; the rival's face-down cards stay unnamed. */
    fun targets(
        mon: List<List<com.reaprojects.poc.engine.ZoneMonster?>>,
        label: (Int) -> String,
    ): List<PopupItem> {
        val rows = mutableListOf<PopupItem>()
        for (side in 0..1) {
            mon.getOrNull(side).orEmpty().forEachIndexed { zone, monster ->
                if (monster != null) {
                    val name = if (side == 1 && monster.down) "Carta boca abajo" else label(monster.id)
                    val owner = if (side == 0) "tuyo" else "rival"
                    rows += PopupItem("$ACTION_FLIP:$side:$zone", "$name ($owner)", true)
                }
            }
        }
        return rows
    }

    /** Engine choice for a row id, or null for any other id. */
    fun parse(id: String): Int? {
        val parts = id.split(':')
        if (parts.size != 3 || parts[0] != ACTION_FLIP) return null
        val side = parts[1].toIntOrNull() ?: return null
        val zone = parts[2].toIntOrNull() ?: return null
        return 1 + side * 5 + zone
    }
}

/**
 * Target lists for the other targeted cards, each encoded as the engine's
 * `choice` int (see `Duel::activate_hand_spell`):
 * - Reinforcements / Castle Walls: `1 + own zone`.
 * - De-Spell: `1 + side * 5 + zone` over the spell/trap rows.
 * - Two-Pronged Attack: three steps, `1 + a + 5 * b + 25 * c` (own a != b, rival c).
 */
object PickPresenter {
    const val DE_SPELL_ID = 1009

    /** Remove Trap lists the same rows (`despell:<side>:<zone>`, 1 + side * 5 + zone). */
    const val REMOVE_TRAP_ID = 1004
    const val TWO_PRONGED_ID = 1005
    val BOOST_IDS = setOf(1015, 1016)

    /** Armed Ninja shares De-Spell's list, answered through the flip window. */
    const val ARMED_NINJA_ID = 468

    private fun monsters(
        prefix: String,
        mon: List<com.reaprojects.poc.engine.ZoneMonster?>,
        skip: Set<Int>,
        hideFaceDown: Boolean,
        label: (Int) -> String,
    ): List<PopupItem> = mon.mapIndexedNotNull { zone, monster ->
        if (monster == null || zone in skip) return@mapIndexedNotNull null
        val name = if (hideFaceDown && monster.down) "Carta boca abajo" else label(monster.id)
        PopupItem("$prefix$zone", name, true)
    }

    /** Own monsters, row id `<prefix><zone>`. */
    fun ownMonsters(
        prefix: String,
        mon: List<List<com.reaprojects.poc.engine.ZoneMonster?>>,
        skip: Set<Int> = emptySet(),
        label: (Int) -> String,
    ) = monsters(prefix, mon.getOrNull(0).orEmpty(), skip, false, label)

    /** Rival monsters, row id `<prefix><zone>`; face-down ones stay unnamed. */
    fun rivalMonsters(
        prefix: String,
        mon: List<List<com.reaprojects.poc.engine.ZoneMonster?>>,
        label: (Int) -> String,
    ) = monsters(prefix, mon.getOrNull(1).orEmpty(), emptySet(), true, label)

    /** Every card of both spell/trap rows, row id `<prefix><side>:<zone>`. */
    fun spellRows(
        prefix: String,
        st: List<List<com.reaprojects.poc.engine.SetCard?>>,
        label: (Int) -> String,
    ): List<PopupItem> {
        val rows = mutableListOf<PopupItem>()
        for (side in 0..1) {
            st.getOrNull(side).orEmpty().forEachIndexed { zone, card ->
                if (card != null) {
                    val name = if (side == 1 && card.down) "Carta boca abajo" else label(card.id)
                    val owner = if (side == 0) "tuyo" else "rival"
                    rows += PopupItem("$prefix$side:$zone", "$name ($owner)", true)
                }
            }
        }
        return rows
    }

    /** `<prefix><n>[:<n>...]` -> the numbers, or null when the prefix differs. */
    fun numbers(id: String, prefix: String): List<Int>? {
        if (!id.startsWith(prefix)) return null
        val parts = id.removePrefix(prefix).split(':')
        val numbers = parts.mapNotNull { it.toIntOrNull() }
        return if (numbers.size == parts.size && numbers.isNotEmpty()) numbers else null
    }

    fun boostChoice(zone: Int) = 1 + zone
    fun spellChoice(side: Int, zone: Int) = 1 + side * 5 + zone
    fun twoProngedChoice(a: Int, b: Int, c: Int) = 1 + a + 5 * b + 25 * c
}

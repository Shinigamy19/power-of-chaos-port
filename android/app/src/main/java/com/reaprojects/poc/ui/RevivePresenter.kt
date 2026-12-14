package com.reaprojects.poc.ui
import com.reaprojects.poc.data.GameText.tr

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
        PopupItem("$ACTION_POSITION:${code(index, side, false)}", tr("Posición de ataque"), true),
        PopupItem("$ACTION_POSITION:${code(index, side, true)}", tr("Posición de defensa"), true),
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
 * The engine's `choice` ints for the targeted cards (see
 * `Duel::activate_hand_spell` / `activate_set_trap`) and the card ids the UI
 * routes to a field pick:
 * - Change of Heart: `1 + rival zone`.
 * - Reinforcements / Castle Walls: `1 + own zone`.
 * - De-Spell / Remove Trap and the flip effects: `1 + side * 5 + zone`
 *   (side 0 = own, 1 = rival).
 * - Two-Pronged Attack: `1 + a + 5 * b + 25 * c` (own a != b, rival c).
 */
object PickPresenter {
    const val CHANGE_OF_HEART_ID = 1027
    const val DE_SPELL_ID = 1009
    const val GROUND_COLLAPSE_ID = 1320
    const val REMOVE_TRAP_ID = 1004
    const val TWO_PRONGED_ID = 1005
    val BOOST_IDS = setOf(1015, 1016)
    const val ARMED_NINJA_ID = 468
    const val REAPER_OF_THE_CARDS_ID = 83
    /** Crass Clown / Dream Clown: their target is on the OPPONENT's side only. */
    val RIVAL_ONLY_FLIP_IDS = setOf(94, 119, 729, 1255)  // + Dark-Eyes Illusionist, Electromagnetic Bagworm
    const val MAN_EATER_BUG_ID = 500

    /** Electromagnetic Bagworm: only a face-up Machine of the rival can be taken. */
    const val ELECTROMAGNETIC_BAGWORM_ID = 1255

    /** Invitation to a Dark Sleep: on summon, the owner designates a rival monster. */
    const val INVITATION_TO_A_DARK_SLEEP_ID = 1332

    /** Relinquished / Thousand-Eyes Restrict: the owner points at the rival monster to equip. */
    val EQUIP_RIVAL_IDS = setOf(730, 1334)

    fun boostChoice(zone: Int) = 1 + zone
    fun rivalMonsterChoice(zone: Int) = 1 + zone
    fun sideZoneChoice(player: Int, zone: Int) = 1 + player * 5 + zone
    fun twoProngedChoice(a: Int, b: Int, c: Int) = 1 + a + 5 * b + 25 * c

    /** Ground Collapse: two different monster zones, each coded side * 5 + zone. */
    fun groundCollapseChoice(a: Int, b: Int) = 1 + a + 10 * b
}

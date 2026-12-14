package com.reaprojects.poc.engine

/**
 * Immutable UI snapshot of a duel, parsed from the JSON emitted by the
 * native `stateJson` (schema documented there, mirrored here):
 *
 * ```json
 * {
 *  "phase":"draw"|"standby"|"main1"|"battle"|"main2"|"end",
 *  "current":0|1, "over":bool, "winner":-1|0|1,
 *  "lp":[p0,p1], "deck":[n,n], "fusion":[n,n],  // S19.7: Fusion Deck sizes
 *  "fusion_ids":[[ids...],[ids...]],           // S21.2: Fusion Deck contents
 *  "hand":[[ids...],[ids...]],
 *  "mon":[[{"id","pos":"atk"|"def","down":bool,"attacked":bool,"changed":bool,
 *          "special":bool}|null x5] x2],
 *  "st":[[{"id","down":bool}|null x5] x2],
 *  "gy":[[ids...],[ids...]],
 *  "window":{"open":bool,"owner":-1|0|1,"kind":"none"|"summon"|"attack"|
 *            "self"|"flip"|"response","zones":[...],"cards":[...]},
 *  "can_act":{"summon","set_monster","set_st","activate_spell","enter_battle",
 *             "attack","change_pos","end_turn","attack_locked"}
 * }
 * ```
 *
 * For a "response" window (S23) `zones` holds the responder's HAND indices
 * and `cards` their ids; every other kind keeps `zones` as set-zone indices
 * and omits `cards` (it parses as empty).
 *
 * `mon`/`st` row 0 = the human player (seat 0), row 1 = the opponent.
 * `can_act` is computed by the engine for seat 0 while it is their turn
 * with no window open. `attack_locked` says every attack is refused this
 * turn (Swords-style attack lock or the opener's first turn); it is a
 * newer key, so a producer that omits it parses as false. Face-down cards
 * still carry real id/atk/def (local single-player data); the UI must not
 * display hidden values.
 */
data class ZoneMonster(
    val id: Int,
    val pos: String,
    val down: Boolean,
    val attacked: Boolean,
    val changed: Boolean,
    /** True when the monster was normal/tribute/set summoned this turn: Duel::change_position
     * refuses such a monster (CannotChangeYet), so the popup must not offer Cambiar. */
    val summoned: Boolean = false,
    /**
     * T52 (S15.1): this instance reached the field through an EFFECT
     * (Monster Reborn and friends), not a normal/tribute/set summon. The
     * original animates ONLY these summons, so the UI uses the flag to gate
     * the shine. Defaults to false so older snapshots/tests stay valid.
     */
    val special: Boolean = false,
)

/** A spell/trap slot; [race] is the monster Type a face-up DNA Surgery / Regulation of Tribe names (0 = none). */
data class SetCard(val id: Int, val down: Boolean, val race: Int = 0)

/**
 * T123: one monster that changed side (Change of Heart take or the end-of-turn
 * return). [from] and [to] are seats in the viewer's frame (0 = me).
 */
data class ControlChange(val seq: Int, val from: Int, val to: Int, val id: Int)

/**
 * T74: one resolved card activation from the native log (both seats, AI
 * included), oldest first. [kind] is "spell", "trap", "flip" or "self";
 * [zone] is the card's field zone, -1 for a hand spell or a GY trigger.
 */
data class Activation(val seq: Int, val side: Int, val id: Int, val kind: String, val zone: Int)

data class WindowInfo(
    val open: Boolean = false,
    val owner: Int = -1,
    val kind: String = "none",
    val zones: List<Int> = emptyList(),
    /** T120: card id of a "self" window (destroyed-card trigger); 0 otherwise. */
    val card: Int = 0,
    /**
     * S23: for a "response" window (Magic Jammer / Seven Tools), the card
     * ids of the responder's HAND candidates, parallel to [zones] (which
     * hold HAND indices for this kind, not set zones). Empty for every
     * other kind, and empty when the producer omits the key.
     */
    val cards: List<Int> = emptyList(),
) {
    companion object {
        val CLOSED = WindowInfo()
    }
}

data class CanAct(
    val summon: Boolean = false,
    val setMonster: Boolean = false,
    val setSt: Boolean = false,
    val activateSpell: Boolean = false,
    val enterBattle: Boolean = false,
    val attack: Boolean = false,
    val changePos: Boolean = false,
    val endTurn: Boolean = false,
    /**
     * The engine refuses every attack this turn: an attack lock (Swords of
     * Revealing Light, Nightmare's Steelcage, a continuous card) or the
     * opener's first turn. The popup greys "Atacar" for it instead of
     * offering an attack the engine would reject with a toast.
     */
    val attackLocked: Boolean = false,
    /** Per own hand card: the original's activation precondition holds (absent = true). */
    val handActivatable: List<Boolean> = emptyList(),
    /**
     * Per own hand card: the legal targets of an equip spell, encoded
     * `1 + side * 5 + zone` (side 0 = own); empty for every other card.
     */
    val handTargets: List<List<Int>> = emptyList(),
    /** Own spell/trap zones holding a set continuous trap that can be activated now. */
    val setActivatable: List<Int> = emptyList(),
    /** Own monster zone -> monsters to offer, for the field effects that can activate now. */
    val monsterActivatable: Map<Int, Int> = emptyMap(),
    /** Per own hand card: (level to offer, ritual monster id) for a ritual spell, null otherwise. */
    val handRitual: List<Pair<Int, Int>?> = emptyList(),
    /** Ids of the monsters destroyed in battle this turn that a rescue monster can bring back. */
    val rescuePool: List<Int> = emptyList(),
) {
    companion object {
        val NONE = CanAct()
    }
}

data class DuelState(
    val phase: String,
    val current: Int,
    val over: Boolean,
    val winner: Int,
    val lp: List<Int>,
    val deck: List<Int>,
    val hand: List<List<Int>>,
    val mon: List<List<ZoneMonster?>>,
    val st: List<List<SetCard?>>,
    val gy: List<List<Int>>,
    val window: WindowInfo,
    val canAct: CanAct,
    /**
     * S19.7: Fusion Deck sizes `[mine, rival]`. Absent from pre-S19
     * snapshots and fakes, so it defaults to empty rather than failing.
     */
    val fusion: List<Int> = emptyList(),
    /** True when the duel ended by holding the five Exodia pieces (own scene). */
    val exodia: Boolean = false,
    /** `[seq, attacker seat (0 = me), from zone, named zone (-1 = direct)]` of the last accepted attack. */
    val lastAttack: List<Int> = listOf(0, -1, -1, -1),
    /** Field zone card ids `[own, rival]` (Forest, Umi...); 0 = empty. */
    val field: List<Int> = emptyList(),
    /** Monster zones Ground Collapse blocks, as 5-bit masks [mine, rival] (bit = zone). */
    val blocked: List<Int> = listOf(0, 0),
    /**
     * S21.2: the Fusion Deck CONTENTS `[mine, rival]`, so the fusion
     * chooser can name the results. The rival's row comes back empty from
     * `stateJsonForSeat` (hidden identities are masked); absent from
     * pre-S21 snapshots and fakes, hence the default.
     */
    val fusionIds: List<List<Int>> = emptyList(),
    /** Removed-from-play pile `[mine, rival]`; absent from older snapshots. */
    val banished: List<List<Int>> = emptyList(),
    /**
     * S21.2: the fusions the player can perform RIGHT NOW, filled by
     * [com.reaprojects.poc.duel.DuelController] from the engine query (the
     * JSON snapshot never carries them: the recipe table lives in the
     * engine). Empty for hand-built states, fakes and LAN sessions.
     */
    val fusionOptions: List<FusionOption> = emptyList(),
    /** T74: native activation log; absent from pre-T74 snapshots and fakes. */
    val activations: List<Activation> = emptyList(),
    /** T123: native control-change log; absent from older snapshots and fakes. */
    val controlChanges: List<ControlChange> = emptyList(),
) {
    companion object {

        @JvmStatic
        fun parse(json: String): DuelState {
            val root = MiniJson.parse(json) as? Map<*, *>
                ?: throw IllegalArgumentException("state JSON root is not an object")
            fun arr(key: String): List<*> =
                root[key] as? List<*> ?: throw IllegalArgumentException("state JSON missing array '$key'")
            fun int(value: Any?): Int = (value as? Number)?.toInt()
                ?: throw IllegalArgumentException("state JSON expected number, got $value")
            fun bool(value: Any?): Boolean = value as? Boolean
                ?: throw IllegalArgumentException("state JSON expected boolean, got $value")

            fun idRow(row: List<*>): List<Int> = row.map { int(it) }

            fun monsterRow(row: List<*>): List<ZoneMonster?> = row.map { slot ->
                val obj = slot as? Map<*, *> ?: return@map null
                ZoneMonster(
                    id = int(obj["id"]),
                    pos = obj["pos"] as String,
                    down = bool(obj["down"]),
                    attacked = bool(obj["attacked"]),
                    changed = bool(obj["changed"]),
                    // Absent in older snapshots/fakes -> false (like `special`).
                    summoned = (obj["summoned"] as? Boolean) ?: false,
                    // T52: absent in pre-T52 snapshots/fakes -> false.
                    special = (obj["special"] as? Boolean) ?: false,
                )
            }

            fun setRow(row: List<*>): List<SetCard?> = row.map { slot ->
                val obj = slot as? Map<*, *> ?: return@map null
                SetCard(id = int(obj["id"]), down = bool(obj["down"]), race = (obj["race"] as? Number)?.toInt() ?: 0)
            }

            val window = root["window"] as? Map<*, *>
                ?: throw IllegalArgumentException("state JSON missing 'window'")
            val canAct = root["can_act"] as? Map<*, *>
                ?: throw IllegalArgumentException("state JSON missing 'can_act'")

            return DuelState(
                phase = root["phase"] as String,
                current = int(root["current"]),
                over = bool(root["over"]),
                winner = int(root["winner"]),
                exodia = root["exodia"] as? Boolean ?: false,
                lastAttack = (root["last_attack"] as? List<*>)?.map { (it as? Number)?.toInt() ?: 0 }
                    ?: listOf(0, -1, -1, -1),
                field = (root["field"] as? List<*>)?.map { (it as? Number)?.toInt() ?: 0 }
                    ?: emptyList(),
                blocked = (root["blocked"] as? List<*>)?.map { (it as? Number)?.toInt() ?: 0 }
                    ?: listOf(0, 0),
                lp = arr("lp").let { row -> row.map { int(it) } },
                deck = arr("deck").let { row -> row.map { int(it) } },
                hand = arr("hand").map { row -> idRow(row as List<*>) },
                mon = arr("mon").map { row -> monsterRow(row as List<*>) },
                st = arr("st").map { row -> setRow(row as List<*>) },
                gy = arr("gy").map { row -> idRow(row as List<*>) },
                fusion = (root["fusion"] as? List<*>)?.map { int(it) } ?: emptyList(),
                banished = (root["ex"] as? List<*>)?.map { row -> idRow(row as List<*>) } ?: emptyList(),
                fusionIds = (root["fusion_ids"] as? List<*>)
                    ?.map { row -> idRow(row as List<*>) } ?: emptyList(),
                activations = (root["activations"] as? List<*>)?.map { entry ->
                    val obj = entry as Map<*, *>
                    Activation(
                        seq = int(obj["seq"]),
                        side = int(obj["side"]),
                        id = int(obj["id"]),
                        kind = obj["kind"] as String,
                        zone = int(obj["zone"]),
                    )
                } ?: emptyList(),
                controlChanges = (root["control_changes"] as? List<*>)?.map { entry ->
                    val obj = entry as Map<*, *>
                    ControlChange(
                        seq = int(obj["seq"]),
                        from = int(obj["from"]),
                        to = int(obj["to"]),
                        id = int(obj["id"]),
                    )
                } ?: emptyList(),
                window = WindowInfo(
                    open = bool(window["open"]),
                    owner = int(window["owner"]),
                    kind = window["kind"] as String,
                    zones = (window["zones"] as List<*>).map { int(it) },
                    card = (window["card"] as? Number)?.toInt() ?: 0,
                    // S23: only a response window carries candidate ids; an
                    // older producer without the key parses as empty.
                    cards = (window["cards"] as? List<*>)?.map { int(it) } ?: emptyList(),
                ),
                canAct = CanAct(
                    summon = bool(canAct["summon"]),
                    setMonster = bool(canAct["set_monster"]),
                    setSt = bool(canAct["set_st"]),
                    activateSpell = bool(canAct["activate_spell"]),
                    enterBattle = bool(canAct["enter_battle"]),
                    attack = bool(canAct["attack"]),
                    changePos = bool(canAct["change_pos"]),
                    endTurn = bool(canAct["end_turn"]),
                    // Optional newer key: a producer without it means "no lock".
                    attackLocked = canAct["attack_locked"] as? Boolean ?: false,
                    handActivatable = (canAct["hand_activatable"] as? List<*>)
                        ?.map { it as? Boolean ?: true } ?: emptyList(),
                    handTargets = (canAct["hand_targets"] as? List<*>)?.map { row ->
                        (row as? List<*>)?.mapNotNull { (it as? Number)?.toInt() } ?: emptyList()
                    } ?: emptyList(),
                    setActivatable = (canAct["set_activatable"] as? List<*>)
                        ?.mapNotNull { (it as? Number)?.toInt() } ?: emptyList(),
                    monsterActivatable = (canAct["monster_activatable"] as? List<*>)
                        ?.mapNotNull { pair ->
                            val cells = (pair as? List<*>)?.mapNotNull { (it as? Number)?.toInt() }
                            if (cells != null && cells.size == 2) cells[0] to cells[1] else null
                        }?.toMap() ?: emptyMap(),
                    handRitual = (canAct["hand_ritual"] as? List<*>)?.map { row ->
                        val cells = (row as? List<*>)?.mapNotNull { (it as? Number)?.toInt() }
                        if (cells != null && cells.size == 2) cells[0] to cells[1] else null
                    } ?: emptyList(),
                    rescuePool = (canAct["rescue_pool"] as? List<*>)
                        ?.mapNotNull { (it as? Number)?.toInt() } ?: emptyList(),
                ),
            )
        }
    }
}

/**
 * Ordinals of the C++ `ActionError` enum (core/include/poc/duel/duel.hpp);
 * the values cross the JNI boundary as plain ints.
 */
object ActionErrors {
    // Ordinals of the C++ enum, also exposed as constants so intent guards
    // and tests can name a rejection instead of writing a magic number.
    // They MUST stay in lockstep with NAMES below (pinned by DuelStateParseTest).
    const val NONE = 0
    const val DUEL_OVER = 1
    const val WRONG_PHASE = 2
    const val NO_CARD_IN_HAND = 3
    const val HAND_INDEX_OUT_OF_RANGE = 4
    const val INVALID_CARD_TYPE = 5
    const val ZONE_FULL = 6
    const val ALREADY_SUMMONED = 7
    const val INVALID_TRIBUTES = 8
    const val NO_MONSTERS_TO_TRIBUTE = 9
    const val CANNOT_CHANGE_YET = 10
    const val ALREADY_CHANGED = 11
    const val CANNOT_ATTACK_FACE_DOWN = 12
    const val CANNOT_ATTACK_DEFENSE = 13
    const val ALREADY_ATTACKED = 14
    const val INVALID_TARGET = 15
    const val NO_EFFECT = 16
    const val TRAP_JUST_SET = 17
    const val WINDOW_OPEN = 18
    const val ATTACK_LOCKED = 19
    // S21.2: Polymerization's rejections, appended in C++ too.
    const val NO_POLYMERIZATION = 20
    const val INVALID_FUSION_MATERIALS = 21
    const val NO_FUSION_TARGET = 22

    val NAMES = listOf(
        "None", "DuelOver", "WrongPhase", "NoCardInHand", "HandIndexOutOfRange",
        "InvalidCardType", "ZoneFull", "AlreadySummoned", "InvalidTributes",
        "NoMonstersToTribute", "CannotChangeYet", "AlreadyChanged",
        "CannotAttackFaceDown", "CannotAttackDefense", "AlreadyAttacked",
        "InvalidTarget", "NoEffect", "TrapJustSet", "WindowOpen",
        // Mirrors poc::duel::ActionError in duel.hpp — keep in lockstep
        // (pinned by ActionErrorsTest).
        "AttackLocked", "NoPolymerization", "InvalidFusionMaterials", "NoFusionTarget",
    )

    fun name(ordinal: Int): String = NAMES.getOrElse(ordinal) { "Error#$ordinal" }
}

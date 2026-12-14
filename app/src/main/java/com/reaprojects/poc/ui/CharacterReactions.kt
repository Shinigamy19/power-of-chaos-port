package com.reaprojects.poc.ui

/**
 * Who speaks, and what they say, when something happens in a duel. A literal port of the
 * reference's `duel_portrait_effects.gd` rule tables (themselves ported from the exe handlers
 * 0x4023d0 / 0x401e00 / 0x401ca0 / 0x4024c0 / 0x402090 for Yugi, the 0x4024xx family for Kaiba and
 * Jo402e00.. for Joey). `side` is the seat that caused the event (0 = the human, 1 = the rival):
 * the rival's character always reacts, as the original does.
 *
 * Card ids are the catalogue ids the reference calls `card` (e.g. 0x15b = Swords of Revealing Light).
 * Where the original draws a random number the caller supplies [rand] (a visual RNG, never the
 * duel's).
 *
 * Not ported: the commands 0x07 / 0xad / 0xe9 (no Android event carries them), Blue-Eyes and Joey's
 * two signature summons (they have their own scenes), and the `flags & 1` turn-owner bit that picks
 * between two voice sets (the unbiased pick is used).
 */
class CharacterReactions(private val game: String, private val rand: () -> Int) {

    enum class Kind { DESTROY, FLIP, CARD, LP, SUMMON }

    /** What the catalogue says about a card; [type] is 0 monster, 21 trap, 22 spell, 24 fusion. */
    data class Info(val type: Int = 0, val atk: Int = 0, val level: Int = 0, val spellSub2: Boolean = false)

    /**
     * [summonCode]: the 0xe6 command's `c` (1 normal, 2 tribute, 3 set, 4 flip, 5 other).
     * [lifeBefore]: the seat's life points before the loss (LP events).
     */
    data class Trigger(
        val kind: Kind,
        val side: Int,
        val card: Int = -1,
        val info: Info = Info(),
        val delta: Int = 0,
        val lifeBefore: Int = 0,
        val summonCode: Int = 0,
        val turn: Int = 0,
    )

    /**
     * [layout] is the portrait script (null = voice only); [voice] and [voiceAfter] are file names
     * under `internal/`; [signatureSummon] asks for the summon scene; [gofu] for the Swords scene.
     */
    data class Reaction(
        val layout: String? = null,
        val voice: String? = null,
        val voiceAfter: String? = null,
        val wait: Boolean = true,
        val signatureSummon: Boolean = false,
        val gofu: Boolean = false,
    )

    private var joeyFlipTurn = -8

    fun react(t: Trigger): Reaction? = when (game) {
        "kaiba" -> kaiba(t)
        "joey" -> joey(t)
        else -> yugi(t)
    }

    private fun yv(n: Int, wait: Boolean = true) = if (n < 0x1e) null else Reaction(voice = "yugi_%02d.wav".format(n - 0x1d), wait = wait)
    private fun kv(n: Int, wait: Boolean = true) = if (n < 0x21) null else Reaction(voice = "ka%02d.wav".format(n - 0x20), wait = wait)
    private fun kp(layout: String, voice: String) = Reaction(layout, "$voice.wav")
    private fun jo(portrait: Int, id: Int, wait: Boolean = true): Reaction? {
        if (id < 0x25) return null
        val file = "joey_%02d.wav".format(if (id == 0x6d) 74 else id - 0x24)
        return if (portrait != 0) Reaction("reaction%02d".format(portrait), file) else Reaction(voice = file, wait = wait)
    }

    // ------------------------------------------------------------------ Yugi

    private fun yugi(t: Trigger): Reaction? {
        val type = t.info.type
        val p = t.side
        when (t.kind) {
            Kind.DESTROY -> {
                if (type in 21..23 || (type != 24 && t.info.atk < 2000)) return null
                return if (p == 0) yv(0x2f, false) else Reaction("reaction_o3", "yugi_52.wav")
            }
            Kind.FLIP -> {
                if (p != 0) {
                    if (t.card == 0x15b) return null
                    YUGI_FLIP_VOICES[t.card]?.let { return yv(it) }
                    return if (type == 21) yv(0x32) else null
                }
                if (type != 21) return null
                return Reaction("reaction_o2", "yugi_%02d.wav".format(46 + (rand() and 1)))
            }
            Kind.CARD -> {
                if (p == 1) {
                    if (t.card == 0x15b) return Reaction(gofu = true)
                    if (t.card == 0x3f0) return yv(0x3c + (rand() and 1))
                    if (type == 21) return yv(0x2f + rand() % 3)
                    if (type == 22) return yv(if (t.info.spellSub2) 0x4a else 0x33)
                    return null
                }
                return if (type == 22) Reaction("reaction_o1", "yugi_51.wav") else null
            }
            Kind.LP -> {
                if (p != 1 || t.delta >= 0) return null
                val damage = -t.delta
                val life = t.lifeBefore
                if (damage <= 2000 && life > 4000) {
                    return if (damage <= 1500) {
                        Reaction("reaction_d1", "yugi_%02d.wav".format(33 + if ((rand() and 1) == 0) 2 else 0))
                    } else {
                        Reaction("reaction_d3", "yugi_34.wav")
                    }
                }
                val choice = rand() % (if (damage < life) 3 else 2)
                return Reaction(if (choice == 0) "reaction_d3" else "reaction_d2", "yugi_%02d.wav".format(36 + choice))
            }
            Kind.SUMMON -> {
                val c = t.summonCode
                if (p == 1) {
                    if (t.card in YUGI_SIGNATURE && c < 3) return Reaction(signatureSummon = true)
                    val id = YUGI_SUMMON_VOICES[t.card] ?: if (c == 3) 0x46 else 0
                    return yv(id)
                }
                if (c == 4) return yv(0x4b, false)
                if (c !in 1..2) return null
                if (t.info.atk < 2000) return yv(0x4d)
                return Reaction("reaction_o4", "yugi_48.wav")
            }
        }
    }

    // ----------------------------------------------------------------- Kaiba

    private fun kaiba(t: Trigger): Reaction? {
        val type = t.info.type
        val p = t.side
        val card = t.card
        when (t.kind) {
            Kind.DESTROY -> {
                if (type in 21..23) return null
                if (p == 0) return if (type != 24 && t.info.atk < 2400) null else kv(0x24)
                if (type != 24 && t.info.atk < 2000) return null
                return kp("reaction03", "ka52")
            }
            Kind.FLIP -> {
                if (p == 0) {
                    if (type == 21) return kp("reaction11", "ka46")
                    if (type == 22) return if (card == 0x3f0) kp("reaction03", "ka48") else kp("reaction11", "ka51")
                    return null
                }
                if (card == 0x3c0) return kp("reaction12", "ka68")
                if (card == 0x4c4) return kv(0x62)
                if (card in intArrayOf(0x290, 0x3ca)) return null
                KAIBA_FLIP_VOICES[card]?.let { return kp("reaction09", it) }
                return if (type == 21) kp("reaction09", "ka21") else null
            }
            Kind.CARD -> {
                if (p == 0 || card == 0x3c0) return null
                var voiceId = when (card) { 0x290 -> 0x61; 0x3ca -> 0x63; else -> 0 }
                if (card == 0x294) voiceId = 0x2f + (rand() and 1)
                if (card == 0x3f0) voiceId = 0x3f + (rand() and 1)
                if (voiceId != 0) {
                    return if (type == 22) kp("reaction09", "ka%02d".format(voiceId - 0x20)) else kv(voiceId)
                }
                if (type == 21) return kp("reaction05", "ka%02d".format(18 + rand() % 3))
                if (type == 22) return kp("reaction09", if (t.info.spellSub2) "ka45" else "ka22")
                return null
            }
            Kind.LP -> {
                val life = t.lifeBefore
                if (p != 1 || t.delta >= 0 || life == 0) return null
                val damage = -t.delta
                val selection = when {
                    life + t.delta <= 0 -> 5
                    life <= 4000 -> if (damage > 2000) 4 else if (damage <= 1000) 3 else 2
                    else -> ((damage - 1) / 500 - 1).coerceIn(0, 3)
                }
                return kp("reaction%02d".format(intArrayOf(2, 6, 10, 10, 3, 7)[selection]), "ka%02d".format(33 + selection))
            }
            Kind.SUMMON -> {
                val c = t.summonCode
                if (p == 0) {
                    if (c == 4) return kv(0x4e, false)
                    if (c !in 1..2) return null
                    return if (t.info.atk < 2000) kv(0x4f) else kp("reaction03", "ka47")
                }
                if (card == 0 || card == 0x7d0) return null // Blue-Eyes has its own scene
                var id = KAIBA_SUMMON_VOICES[card] ?: 0
                if (id == 0 && c == 3) return kv(0x49)
                if (c in 1..2 && t.info.atk >= 2000) {
                    if (id == 0) id = 0x28 - if (c != 1) 1 else 0
                    return Reaction("reaction08", "ka%02d.wav".format(4 + rand() % 3), voiceAfter = "ka%02d.wav".format(id - 0x20))
                }
                return kv(id)
            }
        }
    }

    // ------------------------------------------------------------------ Joey

    /** Jo403bc0: the rival activates a card (the original's `reaction_activation`). */
    private fun joeyActivation(t: Trigger): Reaction? {
        val card = t.card
        if (card < 0) return null
        if (card == 0x3f0 || card == 0x447 || card == 0x487) return jo(0, 0x43 + (rand() and 1))
        if (card in JOEY_ACTIVATION_SILENT) return null
        if (card == 0x420) return jo(5, 0x37)
        return when (t.info.type) {
            21 -> {
                val choice = rand() % 3
                jo(intArrayOf(2, 0, 2, 1, 5, 10)[choice], intArrayOf(0x33, 0x36, 0x38, 0x34, 0x37, 0x39)[choice])
            }
            22 -> jo(7, if (t.info.spellSub2) 0x51 else 0x3a)
            else -> null
        }
    }

    private fun joey(t: Trigger): Reaction? {
        val type = t.info.type
        val p = t.side
        val card = t.card
        when (t.kind) {
            Kind.CARD -> {
                if (p == 1) {
                    JOEY_CARD[card]?.let { return jo(it.first, it.second) }
                    return joeyActivation(t)
                }
                return when (type) {
                    21 -> jo(4, 0x52 + (rand() and 1))
                    22 -> jo(4, 0x57)
                    else -> null
                }
            }
            Kind.DESTROY -> {
                if (p == 0) return if (t.info.atk >= 2400) jo(0, 0x36) else null
                return if (t.info.atk >= 2000 && t.info.level > 4) jo(4, 0x58) else null
            }
            Kind.FLIP -> {
                if (p != 1) return null
                val old = joeyFlipTurn
                if (t.turn >= old && t.turn < old + 8) return null
                joeyFlipTurn = t.turn
                return jo(5, 0x41)
            }
            Kind.LP -> {
                val life = t.lifeBefore
                if (p != 1 || t.delta >= 0 || life == 0) return null
                val damage = -t.delta
                val choice = when {
                    life + t.delta < 1 -> 5
                    life <= 4000 -> if (damage <= 2000) (if (damage <= 1000) 3 else 2) else 4
                    else -> ((damage - 1) / 500 - 1).coerceIn(0, 3)
                }
                return jo(intArrayOf(10, 10, 6, 6, 12, 12)[choice], 0x45 + choice)
            }
            Kind.SUMMON -> {
                val c = t.summonCode
                if (p == 0) {
                    if (c in 1..2) return jo(if (t.info.atk >= 2000) 1 else 0, 0x54)
                    if (c == 4) return jo(0, 0x58, false)
                    if (c == 5) return jo(1, 0x55)
                    return null
                }
                if (card == 0x51 || card == 0x2e8) return null // Joey's own summon scenes
                var id = when (card) {
                    0xf -> 0x61; 0x44 -> 0x32; 0x4cf -> 0x62; 0x2f8 -> 0x63; 0x2f9 -> 0x2e
                    0x2ef -> if (c in 1..2) 0x65 else 0x2f
                    else -> if (c == 3) 0x4d else 0
                }
                if (c in 1..2 && t.info.atk >= 1850) {
                    val r = rand()
                    val special = card == 0x2ef || card == 0x2f9 || card == 0x52e
                    var voice = if (special) 0x29 else 0x28 + (r and 1) * 2
                    if (id == 0) id = 0x2c - if (c != 1) 1 else 0
                    if (id == 0x65) { voice = 0x65; id = 0 }
                    val after = if (id != 0) "joey_%02d.wav".format(id - 0x24) else null
                    return jo(if (special) 8 else 13, voice)?.copy(voiceAfter = after)
                }
                return jo(if (card == 0x44) 2 else 0, id)
            }
        }
    }

    companion object {
        val YUGI_SIGNATURE = setOf(0x15, 0x22, 0x26, 0x4ba, 0x7f2)
        private val YUGI_FLIP_VOICES = mapOf(
            0x3f0 to 0x36, 0x3b1 to 0x61, 0x150 to 0x34, 0x15c to 0x63, 0x3c9 to 0x64, 0x3ea to 0x37,
            0x403 to 0x35, 0x420 to 0x38, 0x4be to 0x62, 0x4c5 to 0x65, 0x4d0 to 0x5f,
        )
        private val YUGI_SUMMON_VOICES = mapOf(
            0x2f7 to 0x5a, 0x24 to 0x2b, 0x2d1 to 0x5b, 0x328 to 0x5c, 0x34d to 0x5d,
            0x15 to 0x27, 0x26 to 0x28, 0x22 to 0x26, 0x4ba to 0x26, 0x7f2 to 0x26,
        )
        private val KAIBA_FLIP_VOICES = mapOf(
            0x150 to "ka23", 0x294 to "ka17", 0x3ab to "ka27", 0x3ea to "ka26", 0x3f0 to "ka25", 0x403 to "ka24", 0x4db to "ka64",
        )
        private val KAIBA_SUMMON_VOICES = mapOf(0x17b to 0x2e, 0x179 to 0x2b, 0x20 to 0x2a, 0x17a to 0x5f, 0x345 to 0x5d, 0x581 to 0x5e)
        private val JOEY_ACTIVATION_SILENT = setOf(0x28a, 0x3c7, 0x3de, 0x438, 0x443, 0x4b3, 0x4b4, 0x4de, 0x76e)
        private val JOEY_CARD = mapOf(
            0x420 to (0 to 0x3f), 0x3de to (7 to 0x6c), 0x14f to (0 to 0x3b), 0x28a to (2 to 0x35), 0x3c7 to (7 to 0x68),
            0x3ea to (0 to 0x3e), 0x3f0 to (0 to 0x3d), 0x403 to (0 to 0x3c), 0x4b4 to (7 to 0x6a), 0x438 to (2 to 0x69),
            0x443 to (2 to 0x6b), 0x4b3 to (7 to 0x66), 0x4de to (5 to 0x6d), 0x76e to (7 to 0x67),
        )
    }
}

package com.reaprojects.poc.ui

import com.reaprojects.poc.data.GameClock
import com.reaprojects.poc.data.UiRandom
import com.reaprojects.poc.audio.PocEvent

/**
 * T11f/S11.3: summon/attack cut-in state machine for ONE overlay slot.
 *
 * Pure Kotlin (no Android types), JVM-tested ([CutInPresenterTest]). It
 * consumes the EXISTING [PocEvent]s produced by the audio pipeline's
 * StateDiffDetector (reused through its public API - no second detector)
 * and emits at most one [CutInModel] per call for the view.
 *
 * ## Art mapping (per-game inventory evidence, `chrome/<c>/bust_up/`)
 *
 * See [CutInArt] for the full table and the source scene scripts
 * (`summon.txt`, `reaction*.txt`, `win.txt`, `lose.txt` - Shift-JIS
 * comments). Language suffix `s` = Spanish, the port's language (L27),
 * the same rule `Games.listChrome` applies to its `{l}` paths.
 *
 * ## Rules (parent-decided design)
 *
 * 1. ONE cut-in at a time: a new event outside the rate window REPLACES
 *    the current cut-in.
 * 2. Priority summon > reaction > number-only:
 *    - inside one batch a summon bust wins and the batch's latest damage
 *      amount rides along as its number,
 *    - while a summon bust is active a Damage shows ONLY the number and
 *      keeps the summon bust (the reaction art is suppressed),
 *    - a number-only model never displaces an existing bust.
 * 3. Rate limit: at most one BUST per [MIN_BUST_INTERVAL_MS] (1.2 s).
 *    Events arriving inside the window are dropped from the stream and
 *    coalesced into `pending` (intermediates dropped, LATEST kept);
 *    [tick] flushes the pending model once the window is free (the
 *    Activity ticks when the current cut-in hides).
 *    Models that change no art (kaiba's card-only summon) and the
 *    number-attached to an active summon bust are exempt - neither
 *    churns the art the window exists to protect.
 * 4. Missing/unmapped art never crashes: the presenter emits path
 *    STRINGS (or null) and the view decides what it can load.
 */
class CutInPresenter(
    private val game: String,
    private val clock: () -> Long = { GameClock.now() },
    private val minBustIntervalMs: Long = MIN_BUST_INTERVAL_MS,
    /** Catalog level by card id (null = unknown); picks the T118 tribute line. */
    private val levelOf: (Int) -> Int? = { null },
    /**
     * The only cards whose summon plays the summon scene (null = every card, the legacy
     * behaviour). The exe handler 0x402090 raises scene 0x40f250 for nine ids only:
     * see [SIGNATURE_SUMMONS].
     */
    private val signatureSummons: Set<Int>? = null,
    /**
     * Life points of a seat after the damage (null result = unknown). With it the damage
     * reaction follows the exe rules of handler 0x4024c0 ([damageSceneIndex]); without it the
     * port keeps cycling the d-series.
     */
    private val lifeOf: (Int) -> Int? = { null },
    /**
     * Original damage rules (footage `06-04-17` and `06-06-53`, exe handler 0x4024c0): the d-series
     * cut-in plays when the RIVAL loses life, even from the human's own attack (the top counter fell
     * 3000 -> 500 under the scared portrait), and the handler has no branch for the human being
     * hurt, so then nothing plays. Off keeps the legacy per-seat behaviour.
     */
    private val originalDamageRules: Boolean = false,
    /**
     * Original reaction rules (exe handlers 0x401ca0, 0x401e00, 0x4023d0, 0x402090): the rival's
     * face reacts to the human's plays. A spell the human activates -> `reaction_o1`, a trap ->
     * `reaction_o2`, a normal or tribute summon with ATK >= 2000 -> `reaction_o4`; a rival monster
     * with ATK >= 2000 that is not a signature summon -> `reaction_o3`. Needs [atkOf].
     */
    private val originalReactions: Boolean = false,
    private val atkOf: (Int) -> Int? = { null },
    /**
     * Reference rule tables ([CharacterReactions]) for every game: who speaks and what they say.
     * Replaces the per-event branches above when on. [infoOf] describes a card, [layoutScene]
     * builds the scene of a portrait script (null = voice only).
     */
    private val characterRules: Boolean = false,
    private val infoOf: (Int) -> CharacterReactions.Info = { CharacterReactions.Info() },
    private val layoutScene: (String) -> CutInScene? = { null },
    rand: () -> Int = { UiRandom.drawMod(32768) },
) {
    private val reactions = CharacterReactions(game, rand)
    private var turnCount = 0

    /**
     * What the view shows for one cut-in: original bust art under
     * `chrome/<c>/` ([artPath], null = no bust), the layered scene
     * composition when the game ships one (T33 [scene], null = single
     * bust), the floating damage number ([text], null = none), how long
     * to show it, and the card the detail panel should present while it
     * shows ([detailCardId], null = leave the panel alone).
     */
    data class CutInModel(
        val artPath: String?,
        val scene: CutInScene? = null,
        val text: String?,
        val durationMs: Long,
        val detailCardId: Int?,
        /** `internal/yugi_NN.wav` played with the cut-in (yugi pack, from the exe's sound table), or null. */
        val voice: String? = null,
        /** A second line played once [voice] has finished (the original chains two voices on strong summons). */
        val voiceAfter: String? = null,
        /** `stream/` track that replaces the duel music for the scene (`music_once`), or null. */
        val music: String? = null,
    )

    /** Card the CURRENT cut-in presents in the detail panel (last emitted). */
    var detailCardId: Int? = null
        private set

    /** When the last art-changing model was emitted (rate window anchor). */
    private var lastBustAt: Long? = null

    /** The active summon bust (art, card, absolute expiry) - drives rule 2. */
    private var summonArtPath: String? = null
    private var summonScene: CutInScene? = null
    private var summonCardId: Int? = null
    private var summonUntil: Long = 0L

    /** T33: deterministic reaction-pool cycling per side. */
    private var reactionIndex = intArrayOf(0, 0)

    /** T118: next generic summon speech line (advances only on generic lines). */
    private var summonLineIndex = 0
    private var voiceCycle = 0

    /** Overflow slot: latest rate-limited candidate, flushed by [tick]. */
    private var pending: Candidate? = null

    /**
     * T44 (S14.7, L78): the original plays the character cut-ins ONLY
     * for the RIVAL's actions (verified interactively: the human's
     * summon showed no announce - series bb - while the rival's did).
     * Set false in demo mode, where the AI plays both seats and every
     * actor is "the rival" (the original's demo animates everything).
     */
    var suppressHumanInitiated: Boolean = true

    // ------------------------------------------------------------- events

    /** Handles one diff batch (the Activity's delivery shape). */
    fun onEvents(events: List<PocEvent>): CutInModel? {
        val candidate = select(events) ?: return null
        return accept(candidate)
    }

    /** Single-event convenience (delegates to [onEvents]). */
    fun onEvent(event: PocEvent): CutInModel? = onEvents(listOf(event))

    /**
     * Flushes the rate-limited LATEST candidate once the window is free.
     * The Activity calls this when a cut-in hides (and re-arms through
     * [pendingDueInMs] while something is still pending). Returns null
     * when there is nothing to flush or the window is still closing.
     */
    fun tick(): CutInModel? {
        val overflow = pending ?: return null
        val last = lastBustAt ?: return null
        val now = clock()
        if (now - last < minBustIntervalMs) return null
        pending = null
        return emit(overflow, now)
    }

    /** Milliseconds until [tick] could flush, or null when nothing pending. */
    fun pendingDueInMs(): Long? {
        if (pending == null) return null
        val last = lastBustAt ?: return 0L
        return (last + minBustIntervalMs - clock()).coerceAtLeast(0L)
    }

    // ---------------------------------------------------------- selection

    /**
     * Batch -> ONE candidate (rule 2):
     * - a summon wins and carries the batch's latest damage amount as
     *   its number,
     * - otherwise the LATEST qualifying event wins (the detector emits
     *   `duel_won` last, so a win is never displaced by earlier damage).
     */
    private fun select(events: List<PocEvent>): Candidate? {
        if (characterRules) return selectByRules(events)
        var summon: Candidate? = null
        var latestDamage: PocEvent.Damage? = null
        val others = mutableListOf<Candidate>()
        val hasActivationLog = events.any { it is PocEvent.CardActivated }
        for (event in events) {
            when (event) {
                is PocEvent.CardActivated -> if (originalReactions && (event.kind == "spell" || event.kind == "trap")) {
                    // Swords of Revealing Light raises the `activate` scene for EITHER
                    // seat's own activation (exe handler 0x401ca0, card-based rule; the
                    // human's cast used to fall into reaction_o1 and the scene never
                    // showed - user report). The other cards keep the seat split: the
                    // rival reacts to the human's plays (o1/o2), the rival's own
                    // activations are voice only (handlers 0x401ca0 / 0x401e00).
                    when {
                        event.cardId == SWORDS_OF_REVEALING_LIGHT -> {
                            val scene = CutInScenes.activate(game)
                            if (scene != null) {
                                others += Candidate(
                                    artPath = scene.primaryPath,
                                    scene = scene,
                                    text = null,
                                    durationMs = REACTION_MS,
                                    detailCardId = null,
                                    summon = false,
                                )
                            }
                        }
                        event.side == 0 -> when (event.kind) {
                            "spell" -> others += opponentReaction(0)
                            else -> others += opponentReaction(1)  // trap
                        }
                        else -> rivalActivationVoice(event.cardId, event.kind == "trap")?.let { voice ->
                            others += Candidate(
                                artPath = null,
                                scene = null,
                                text = null,
                                durationMs = 0L,
                                detailCardId = null,
                                summon = false,
                                voice = voice,
                            )
                        }
                    }
                }
                is PocEvent.SpellActivated -> if (originalReactions && event.side == 0 && !hasActivationLog) {
                    others += opponentReaction(0)
                }
                is PocEvent.MonsterSummoned -> {
                    if (originalReactions && !event.special) {
                        val strong = (atkOf(event.cardId) ?: 0) >= STRONG_ATK
                        val signature = signatureSummons?.contains(event.cardId) ?: false
                        if (strong && event.side == 0) others += opponentReaction(3)
                        if (strong && event.side == 1 && !signature) others += opponentReaction(2)
                    }
                    // T44: human seat summons never animate; the rival's do.
                    val signature = signatureSummons?.contains(event.cardId) ?: true
                    if (signature && !(suppressHumanInitiated && event.side == 0)) {
                        summon = summonCandidate(event)
                    }
                }
                is PocEvent.Damage -> {
                    latestDamage = event
                    // T44: damage the RIVAL took from the human's attack
                    // is a human-initiated reaction (victim side 1); the
                    // rival hurting US (victim side 0) keeps animating.
                    if (originalDamageRules) {
                        if (event.side == 1) others += reactionCandidate(event)
                    } else if (!(suppressHumanInitiated && event.side == 1)) {
                        others += reactionCandidate(event)
                    }
                }
                is PocEvent.DuelWon -> others += winCandidate(event)
                else -> Unit
            }
        }
        if (summon != null) {
            return summon.withText(latestDamage?.let { "${it.amount}" })
        }
        return others.lastOrNull()
    }

    /** Batch -> ONE candidate from the reference's rule tables; a summon scene wins, else the latest. */
    private fun selectByRules(events: List<PocEvent>): Candidate? {
        var summon: Candidate? = null
        var latestDamage: PocEvent.Damage? = null
        val others = mutableListOf<Candidate>()
        val hasActivationLog = events.any { it is PocEvent.CardActivated }
        fun run(trigger: CharacterReactions.Trigger, summonEvent: PocEvent.MonsterSummoned? = null, number: Int? = null) {
            val reaction = reactions.react(trigger) ?: return
            if (reaction.signatureSummon && summonEvent != null) {
                summon = summonCandidate(summonEvent)
                return
            }
            others += reactionCandidate(reaction, number)
        }
        for (event in events) {
            when (event) {
                is PocEvent.TurnChanged -> turnCount++
                is PocEvent.CardActivated -> if (event.kind == "spell" || event.kind == "trap") {
                    val kind = if (event.kind == "trap" && game != "joey") CharacterReactions.Kind.FLIP else CharacterReactions.Kind.CARD
                    run(CharacterReactions.Trigger(kind, event.side, event.cardId, infoOf(event.cardId), turn = turnCount))
                }
                is PocEvent.SpellActivated -> if (!hasActivationLog) {
                    run(CharacterReactions.Trigger(CharacterReactions.Kind.CARD, event.side, event.cardId, infoOf(event.cardId), turn = turnCount))
                }
                is PocEvent.MonsterSummoned -> if (!event.special) {
                    if (game == "joey" && event.side == 1 && event.cardId in JOEY_SUMMON_SCENES) {
                        // Jo414a20: the rival's Red-Eyes B. Dragon and Panther Warrior get their own scene.
                        summon = Candidate(
                            artPath = "$JOEY_SUMMON_PREFIX${event.cardId}",
                            scene = null,
                            text = null,
                            durationMs = JoeySummonFx.totalTicks(JOEY_VOICE_TICKS) * 33L,
                            detailCardId = event.cardId,
                            summon = true,
                            voice = "internal/gofuken.wav",
                        )
                        continue
                    }
                    val code = if (tributesForLevel(levelOf(event.cardId)) > 0) 2 else 1
                    run(CharacterReactions.Trigger(CharacterReactions.Kind.SUMMON, event.side, event.cardId, infoOf(event.cardId), summonCode = code), event)
                }
                is PocEvent.MonsterSet -> run(
                    CharacterReactions.Trigger(CharacterReactions.Kind.SUMMON, event.side, event.cardId, infoOf(event.cardId), summonCode = 3),
                )
                is PocEvent.MonsterDestroyed -> run(
                    CharacterReactions.Trigger(CharacterReactions.Kind.DESTROY, event.side, event.cardId, infoOf(event.cardId)),
                )
                is PocEvent.Damage -> {
                    latestDamage = event
                    val after = lifeOf(event.side)
                    run(
                        CharacterReactions.Trigger(
                            CharacterReactions.Kind.LP, event.side, delta = -event.amount,
                            lifeBefore = (after ?: 0) + event.amount, turn = turnCount,
                        ),
                        number = event.amount,
                    )
                }
                is PocEvent.DuelWon -> others += winCandidate(event)
                else -> Unit
            }
        }
        return summon?.withText(latestDamage?.let { "${it.amount}" }) ?: others.lastOrNull()
    }

    private fun reactionCandidate(reaction: CharacterReactions.Reaction, number: Int?): Candidate {
        val voice = reaction.voice?.let { "internal/$it" }
        val scene = when {
            reaction.gofu -> CutInScenes.activate(game)
            reaction.layout == null -> null
            game == "yugi" && reaction.layout.startsWith("reaction_o") ->
                CutInScenes.opponentReactionAt(game, reaction.layout.last().digitToInt() - 1)
            game == "yugi" && reaction.layout.startsWith("reaction_d") ->
                CutInScenes.damageReactionAt(game, reaction.layout.last().digitToInt() - 1)
            else -> layoutScene(reaction.layout)
        }
        return Candidate(
            artPath = scene?.primaryPath,
            scene = scene,
            text = number?.takeIf { scene != null }?.toString(),
            durationMs = if (scene != null) CutInDurations.forVoice(voice) ?: REACTION_MS else 0L,
            detailCardId = null,
            summon = false,
            voice = voice,
            voiceAfter = reaction.voiceAfter?.let { "internal/$it" },
            // `_gofu` (0x40f500): the portrait stops the duel music for j_hg.
            music = if (reaction.gofu) "stream/j_hg.wav" else null,
        )
    }

    // ----------------------------------------------------------- accepting

    private fun accept(candidate: Candidate): CutInModel? {
        // Nothing presentable at all (e.g. an event whose art does not
        // exist for an unknown pack) -> no action, never a crash.
        if (candidate.artPath == null && candidate.text == null && candidate.detailCardId == null &&
            candidate.voice == null
        ) {
            return null
        }
        val now = clock()

        // Rule 2: damage during an ACTIVE summon bust -> number attached
        // to the SAME bust for its remaining time; no art change, so the
        // rate window (art churn protection) does not apply.
        if (!candidate.summon && candidate.text != null && summonArtPath != null && now < summonUntil) {
            return emitModel(
                CutInModel(
                    artPath = summonArtPath,
                    scene = summonScene,
                    text = candidate.text,
                    durationMs = summonUntil - now,
                    detailCardId = summonCardId,
                ),
            )
        }

        val changesArt = candidate.artPath != null || candidate.scene != null || candidate.text != null
        if (changesArt) {
            val last = lastBustAt
            if (last != null && now - last < minBustIntervalMs) {
                pending = candidate  // drop intermediate, keep LATEST
                return null
            }
        }
        return emit(candidate, now)
    }

    private fun emit(candidate: Candidate, now: Long): CutInModel {
        val model = CutInModel(
            artPath = candidate.artPath,
            scene = candidate.scene,
            text = candidate.text,
            durationMs = candidate.durationMs,
            detailCardId = candidate.detailCardId,
            voice = candidate.voice,
            voiceAfter = candidate.voiceAfter,
            music = candidate.music,
        )
        if (candidate.artPath != null || candidate.scene != null) {
            // This emission changes the art: it supersedes any older
            // pending event (the incoming event IS the latest now) and
            // (re)anchors the rate window.
            pending = null
            lastBustAt = now
            if (candidate.summon) {
                summonArtPath = candidate.artPath
                summonScene = candidate.scene
                summonCardId = candidate.detailCardId
                summonUntil = now + candidate.durationMs
            } else {
                summonArtPath = null
                summonScene = null
                summonCardId = null
                summonUntil = 0L
            }
        }
        return emitModel(model)
    }

    private fun emitModel(model: CutInModel): CutInModel {
        detailCardId = model.detailCardId
        return model
    }

    // --------------------------------------------------------- candidates

    private fun summonCandidate(event: PocEvent.MonsterSummoned): Candidate {
        val tributes = if (event.special) 0 else tributesForLevel(levelOf(event.cardId))
        val speech = CutInScenes.summonSpeech(tributes, summonLineIndex)
        if (tributes == 0) summonLineIndex++
        val scene = CutInScenes.summon(game, speech)
        return Candidate(
            artPath = scene?.primaryPath ?: CutInArt.summon(game),
            scene = scene,
            text = null,
            durationMs = SUMMON_MS,
            detailCardId = event.cardId,
            summon = true,
            // `_summon` (0x40f250): Yugi's summon portrait stops the duel music for j_bm.
            music = if (game == "yugi") "stream/j_bm.wav" else null,
        )
    }

    private fun reactionCandidate(event: PocEvent.Damage): Candidate {
        // T33: yugi composes the reaction scene from the side's pool
        // (deterministic cycle); other games keep the single bust.
        val cycle = reactionIndex[event.side]++
        val ruleSeat = if (originalDamageRules) 1 else 0
        val rule = if (game == "yugi" && event.side == ruleSeat) damageSceneIndex(event.amount, lifeOf(event.side), cycle) else null
        val scene = if (rule != null) CutInScenes.damageReactionAt(game, rule) else CutInScenes.reaction(game, event.side, cycle)
        return Candidate(
            artPath = scene?.primaryPath ?: CutInArt.reaction(game, event.side),
            scene = scene,
            text = "${event.amount}",
            // D4: el exe dimensiona el cut-in por la duración de su voz
            // (FUN_0040d680: voiceMs/33 ticks, piso 32). Tabla generada de
            // los WAV reales; fallback al valor medido del port.
            durationMs = run {
                val v = if (rule != null) damageVoice(rule, event.amount, cycle, lifeOf(event.side)) else null
                CutInDurations.forVoice(v) ?: REACTION_MS
            },
            detailCardId = null,
            summon = false,
            voice = if (rule != null) damageVoice(rule, event.amount, cycle, lifeOf(event.side)) else null,
        )
    }

    private fun opponentReaction(poolIndex: Int): Candidate {
        val scene = CutInScenes.opponentReactionAt(game, poolIndex)
        val cycle = voiceCycle++
        return Candidate(
            artPath = scene?.primaryPath,
            scene = scene,
            text = null,
            durationMs = run {
                val v = if (game == "yugi") opponentVoice(poolIndex, cycle) else null
                CutInDurations.forVoice(v) ?: REACTION_MS
            },
            detailCardId = null,
            summon = false,
            voice = if (game == "yugi") opponentVoice(poolIndex, cycle) else null,
        )
    }

    private fun winCandidate(event: PocEvent.DuelWon) = Candidate(
        artPath = CutInArt.win(game, event.winner),
        scene = null,  // U6 owns the victory lettering/wipe composition
        text = null,
        durationMs = WIN_MS,
        detailCardId = null,
        summon = false,
    )

    /** Internal model: a candidate with nothing presentable is no action. */
    private data class Candidate(
        val artPath: String?,
        val scene: CutInScene?,
        val text: String?,
        val durationMs: Long,
        val detailCardId: Int?,
        val summon: Boolean,
        val voice: String? = null,
        val voiceAfter: String? = null,
        val music: String? = null,
    ) {
        fun withText(text: String?): Candidate = copy(text = text ?: this.text)
    }

    companion object {
        /**
         * Cards whose normal or tribute summon raises the summon scene in the original (exe handler
         * 0x402090): Summoned Skull, Dark Magician, Gaia the Dragon Champion, Curse of Dragon,
         * Magician of Black Chaos, Dark Magician Girl, Buster Blader and the ids 1210 and 2034.
         */
        const val JOEY_SUMMON_PREFIX = "joey_summon:"
        val JOEY_SUMMON_SCENES = setOf(JoeySummonFx.RED_EYES, JoeySummonFx.PANTHER_WARRIOR)

        /** Length of the summon voice in ticks while its clip is not measured. */
        const val JOEY_VOICE_TICKS = 40

        val SIGNATURE_SUMMONS = setOf(21, 34, 36, 38, 721, 759, 808, 1210, 2034)

        /**
         * Which d-series scene (0 = d1, 1 = d2, 2 = d3) the exe handler 0x4024c0 picks for [damage]
         * with [life] remaining, or null when the life is unknown. The original draws a random
         * number where several scenes are possible; the port cycles through them with [cycle]:
         * - damage below 2000 and life above 4000: below 1500 -> d1, otherwise d3;
         * - everything else: d3 or d2 (d3 once in three, d2 twice; a lethal hit alternates).
         */
        fun damageSceneIndex(damage: Int, life: Int?, cycle: Int): Int? {
            if (life == null) return null
            // Reference `reaction_lp`: the light branch includes exactly 2000 and exactly 1500.
            if (damage <= 2000 && life > 4000) return if (damage <= 1500) 0 else 2
            val lethal = life <= 0
            return if (lethal) {
                if (cycle % 2 == 0) 2 else 1
            } else {
                if (cycle % 3 == 0) 2 else 1
            }
        }

        /** Summon bust dwell (parent: ~1.4 s). */
        /** File of the exe sound-table entry [index] (0x5ad3d0): entries 30.. are `Yugi_01..`, so `Yugi_(index - 29)`. */
        fun yugiVoice(index: Int): String = "internal/yugi_%02d.wav".format(index - 29)

        /**
         * The voice that goes with an o-series scene (exe handlers): o1 -> 0x50, o2 -> 0x4b or 0x4c
         * (the original draws one at random, the port alternates), o3 -> 0x51, o4 -> 0x4d.
         */
        fun opponentVoice(poolIndex: Int, cycle: Int): String = yugiVoice(
            when (poolIndex) {
                0 -> 0x50
                1 -> 0x4b + cycle % 2
                2 -> 0x51
                else -> 0x4d
            },
        )

        /**
         * The voice of a d-series reaction (handler 0x4024c0): d1 -> 0x3e or 0x40, d3 for 1500-1999 ->
         * 0x3f, otherwise d3 -> 0x41 and d2 -> 0x42 or 0x43 (random in the original, alternated here).
         */
        fun damageVoice(sceneIndex: Int, damage: Int, cycle: Int, life: Int? = null): String = yugiVoice(
            when (sceneIndex) {
                0 -> if (cycle % 2 == 0) 0x3e else 0x40
                // 0x3f only belongs to the light branch (life above 4000), as in the reference.
                else -> if (damage <= 2000 && (life ?: Int.MAX_VALUE) > 4000) 0x3f else if (sceneIndex == 2) 0x41 else 0x42 + cycle % 2
            },
        )

        /** Swords of Revealing Light: the only card whose rival activation raises a scene (0x401ca0). */
        const val SWORDS_OF_REVEALING_LIGHT = 347

        /**
         * Voice of the rival's activation of [cardId] (handler 0x401e00; whether the exe plays it on
         * activation or on resolution was not settled, activation is assumed): Raigeki 0x34,
         * Change of Heart 0x35, Monster Reborn 0x36, Trap Hole 0x37, Mirror Force 0x38, Mulitply 0x5f,
         * Magical Hats 0x61, Magic Cylinder 0x62, Spellbinding Circle 0x63, Chain Destruction 0x64,
         * Card Destruction 0x65; any other trap 0x32; other spells none.
         */
        fun rivalActivationVoice(cardId: Int, trap: Boolean): String? {
            val index = when (cardId) {
                336 -> 0x34
                1027 -> 0x35
                1008 -> 0x36
                1002 -> 0x37
                1056 -> 0x38
                1232 -> 0x5f
                945 -> 0x61
                1214 -> 0x62
                348 -> 0x63
                969 -> 0x64
                1221 -> 0x65
                else -> if (trap) 0x32 else return null
            }
            return yugiVoice(index)
        }

        /** ATK from which the original reacts to a monster (0x4023d0, 0x402090: `atk >= 0x7d0`). */
        const val STRONG_ATK = 2000

        const val SUMMON_MS = 1400L

        /** Reaction bust dwell: ~1.5 s in the footage (it used to be 0.9 s). */
        const val REACTION_MS = 1500L

        /** Win/lose bust dwell (documented inference - no parent figure). */
        const val WIN_MS = 1600L

        /**
         * Era-2003 normal summon cost: level 5-6 takes one tribute, level
         * 7+ takes two; unknown or lower levels take none.
         */
        fun tributesForLevel(level: Int?): Int = when {
            level == null -> 0
            level >= 7 -> 2
            level >= 5 -> 1
            else -> 0
        }

        /** Rate limit: max one art-changing cut-in per 1.2 s. */
        const val MIN_BUST_INTERVAL_MS = 1200L
    }
}

/**
 * T11f: the ORIGINAL bust-up art per event and game, mapped from the
 * bundled scene scripts under `chrome/<c>/bust_up/` (inventory evidence,
 * paths verified inside `assets-built/<game>/chrome/<c>/bust_up/`):
 *
 * | game  | source script            | mapped art                            |
 * |-------|--------------------------|---------------------------------------|
 * | yugi  | `summon.txt`             | `shoukan/shoukan_1?.yga` (`?`=lang, 694x247 bust) -> `shoukan_1s` (Spanish) |
 * | joey  | `summon.txt`/`summon2.txt` | `summon/reaction11.bmp` ("JOEY" layer shared by BOTH card scenes = generic) |
 * | kaiba | `summon.txt`             | NONE - every layer maps to `null.bmp`; only per-card `blueeyes/` art exists -> skip cut-in (documented fallback) |
 * | yugi  | `reaction_d1.txt`/`reaction_o1.txt` | `reaction/yugi_d1_1.bmp` (800x398) / `reaction/yugi_o1_1.bmp` (800x292) |
 * | kaiba | `reaction01.txt`/`reaction02.txt`   | `reaction/reaction01_1.bmp` (703x330) / `reaction02_1.bmp` (276x583) |
 * | joey  | `reaction01.txt`/`reaction02.txt`   | `reaction/reaction01.bmp` (504x240) / `reaction02.bmp` (336x547) |
 * | yugi/kaiba | `win.txt`/`lose.txt`  | `win/win03?.yga` / `win/lose03?.yga` -> `...3s` (Spanish) |
 * | joey  | `win.txt`/`lose.txt`     | `win/reaction09.bmp` (kachi=win) / `win/reaction14.bmp` (make=lose) |
 *
 * The per-SIDE split (first series = the player's damage reaction,
 * second = the opponent's) is a DOCUMENTED INFERENCE: the scene scripts
 * name variants (`d`/`o` in yugi, numbered 01/02 elsewhere) without
 * side semantics; both seats show the same character bust, so the split
 * only gives the two seats visual variety.
 */
object CutInArt {

    /** Generic summon bust, or null when the game ships none (kaiba). */
    fun summon(game: String): String? = when (game) {
        "yugi" -> "bust_up/shoukan/shoukan_1s"
        "joey" -> "bust_up/summon/reaction11"
        else -> null  // kaiba: summon.txt maps every layer to null.bmp
    }

    /** Reaction bust for the seat that took the damage (0 = player). */
    fun reaction(game: String, side: Int): String? = when (game) {
        "yugi" -> if (side == 0) "bust_up/reaction/yugi_d1_1" else "bust_up/reaction/yugi_o1_1"
        "kaiba" -> if (side == 0) "bust_up/reaction/reaction01_1" else "bust_up/reaction/reaction02_1"
        "joey" -> if (side == 0) "bust_up/reaction/reaction01" else "bust_up/reaction/reaction02"
        else -> null
    }

    /** Win/lose bust for [winner] (0 = player won, 1 = opponent won). */
    fun win(game: String, winner: Int): String? = when (game) {
        "yugi", "kaiba" -> if (winner == 0) "bust_up/win/win03s" else "bust_up/win/lose03s"
        "joey" -> if (winner == 0) "bust_up/win/reaction09" else "bust_up/win/reaction14"
        else -> null
    }
}

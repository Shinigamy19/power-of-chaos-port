package com.reaprojects.poc.audio

import java.io.File
import java.util.Random

/**
 * Resolves duel events to audio files inside the loaded content bundle
 * (S7/T7). Bundle layout (packbuild.py, verbatim Voice.dat contents):
 *
 * ```
 * <pack>/<game>/audio/<game>/<lang>/internal/   short SFX + character voice lines
 * <pack>/<game>/audio/<game>/<lang>/stream/      long BGM + jingles
 * ```
 *
 * The language dir (`spanish` in the locally built bundles) is discovered,
 * not hardcoded.
 *
 * ## Event -> file mapping (evidence: real filenames in assets-built/)
 *
 * Every `internal/` SFX below exists in ALL THREE bundles with the same
 * name (verified by directory listing of yugi/kaiba/joey):
 *
 * | Event                  | File                          | Evidence |
 * |------------------------|-------------------------------|----------|
 * | TurnChanged            | internal/turn_change.wav      | exact name |
 * | PhaseChanged(battle)   | internal/battle_turn.wav      | "battle turn" |
 * | MonsterSummoned        | internal/card_normal_brake.wav| "card normal" = normal summon, "brake/break" = materialization (inference, documented) |
 * | MonsterDestroyed       | internal/card_attacked_brake.wav | "card attacked break" = destroyed by battle (inference) |
 * | Damage                 | internal/damage.wav           | exact name |
 * | Damage(direct=true)    | + internal/attack.wav         | "attack" played on top of the damage cue |
 * | WindowOpen             | internal/chain.wav            | "chain" = trap chaining prompt (inference) |
 * | SpellActivated         | internal/magic_active.wav     | "magic active" |
 * | DuelWon(0)             | stream/j_win.wav (yugi), stream/m_win.wav (kaiba, joey) | "win" jingle |
 * | DuelWon(1)             | stream/j_lose.wav (yugi), stream/m_lose.wav (kaiba, joey) | "lose" jingle |
 * | reward (not an event)  | stream/j_get.wav (yugi), stream/m_get.wav (kaiba, joey) | "get" = card obtained |
 * | duel start (not an event) | internal/start.wav         | exact name |
 * | BGM (not an event)     | stream/stage1.wav + stage2.wav (yugi); stream/m_duel1.wav + m_duel2.wav (kaiba); + m_duel3.wav (joey) | duel-stage music by name; one is picked at random per duel |
 * | ANY unmapped event     | internal/decide.wav           | single documented fallback (generic confirm chime) |
 *
 * Per-game stream naming (evidence): yugi ships `j_win/j_lose/j_get` +
 * `stage1/stage2`; kaiba ships `m_win/m_lose/m_get` + `m_duel1/m_duel2`;
 * joey ships `m_win/m_lose/m_get` + `m_duel1/m_duel2/m_duel3`.
 *
 * Character voice lines (`yugi_01..72`, `ka01..69`, `joey_01..74`) and the
 * fusion/reborn/special-card cues are intentionally NOT mapped: the
 * filenames carry no event semantics, so any mapping would be guesswork.
 * The Exodia clips are the exception: `Yugi_Pc.exe` plays `exodia_a..e` on
 * the first frame of five phases of its scene (see `ExodiaTimeline.CUES`).
 */
class SoundBank(
    /** The bundle's audio root: `<pack>/<game>/audio/<game>/`. */
    private val audioGameDir: File,
    private val game: String,
    private val random: Random = Random(),
) {

    /** Discovered `<lang>` dir (`spanish` in the built bundles); null when absent. */
    private val langDir: File? =
        audioGameDir.listFiles()?.firstOrNull { it.isDirectory }

    /** Resolves a mapping-relative path (`internal/x.wav`) to a real file, or null. */
    fun resolve(relative: String): File? {
        val lang = langDir ?: return null
        val file = File(lang, relative)
        if (file.isFile) return file
        // Compacted packs ship long clips as Ogg Vorbis under the same name.
        val ogg = File(lang, relative.removeSuffix(".wav") + ".ogg")
        return if (relative.endsWith(".wav") && ogg.isFile) ogg else null
    }

    /** The cue for [event], falling back to the documented default file. */
    fun cueFor(event: PocEvent): File? =
        resolve(Mapping.fileFor(event, game)?.file ?: Mapping.FALLBACK)
            ?: resolve(Mapping.FALLBACK)

    /** Extra cue for direct attacks (played on top of the damage cue), or null. */
    fun directAttackCue(): File? = resolve(Mapping.DIRECT_ATTACK_CUE)

    /** The duel-start chime, or null. */
    fun startCue(): File? = resolve(Mapping.DUEL_START_CUE)

    /** Any bundle-relative cue (`internal/x.wav`), or null when absent. */
    fun cue(relative: String): File? = resolve(relative)

    /** One of the five Exodia scene clips (`exodia_a..e`), or null. */
    fun exodiaCue(letter: Char): File? =
        if (letter in '1'..'5') resolve("internal/exodia_a$letter.wav") ?: resolve("internal/exodia_a.wav")
        else resolve("internal/exodia_$letter.wav")

    /** The original's volume for [file] in this game. */
    fun gain(file: File): Float = nativeGain(game, wavName(file))

    /** True when [file] is a line of the queued speaker. */
    fun isSpeech(file: File): Boolean = isQueuedSpeech(game, wavName(file))

    /** The tables are keyed by the original `.wav` name even when the pack stores `.ogg`. */
    private fun wavName(file: File): String = file.name.removeSuffix(".ogg").let { if (it == file.name) it else "$it.wav" }

    /** One `stream/` track by bare name, or null. */
    fun stream(name: String): File? = resolve("stream/$name.wav")

    /** The reward ("card obtained") jingle, or null. */
    fun rewardCue(): File? = resolve(Mapping.rewardJingle(game))

    fun titleTrack(): File? = resolve(Mapping.titleTrack(game))

    fun tutorialTrack(): File? = Mapping.tutorialTrack(game)?.let { resolve(it) }

    /** The LAN screen plays Joey's `m_kaban` whatever game opened it (`lan_connect.gd`). */
    fun lanTrack(): File? = resolve("stream/m_kaban.wav")

    /** The duel track for the match type and the life totals (`duel_music.gd`), or null. */
    fun bgmTrack(lan: Boolean, lpMe: Int, lpRival: Int): File? =
        resolve(Mapping.duelTrack(game, lan, lpMe, lpRival))

    /**
     * Pure mapping table: event -> bundle-relative file. Kept free of I/O so
     * the table itself is JVM-testable on machines without bundles.
     */
    object Mapping {

        /** The single documented fallback for unmapped events. */
        const val FALLBACK = "internal/decide.wav"

        /** Played on top of the damage cue when the attack was direct. */
        const val DIRECT_ATTACK_CUE = "internal/attack.wav"

        /** Played once when the duel begins, before the music. */
        const val DUEL_START_CUE = "internal/start.wav"

        enum class AudioFileKind { SHORT, LONG }

        /** internal/ = short SFX (SoundPool); stream/ = long files (MediaPlayer). */
        fun kindOf(file: String): AudioFileKind =
            if (file.startsWith("stream/")) AudioFileKind.LONG else AudioFileKind.SHORT

        data class Entry(val file: String)

        /**
         * Bug 3: an effect summon (Monster Reborn, fusion, ...) emits BOTH a
         * `MonsterSummoned(special=true)` and a `SpecialSummoned`. The original's
         * effect player sounds `reborn`/`fusion` for such a summon and NOT the
         * normal `card_normal_brake` (Yugi_Pc.exe 0x43e817; the brake is a
         * position-change sound - duel-effects-re.md L232-235). Playing both
         * masks the reborn cue and takes one of the [SFX_CHANNELS]. Suppress the summon brake for effect
         * summons so [PocEvent.SpecialSummoned] is the sole cue.
         */
        fun isSilent(event: PocEvent): Boolean =
            (event is PocEvent.MonsterSummoned && event.special) ||
                // Destruction is voiced by its cause (battle or effect) in the duel screen.
                event is PocEvent.MonsterDestroyed

        fun fileFor(event: PocEvent, game: String): Entry? = when (event) {
            is PocEvent.TurnChanged -> Entry("internal/turn_change.wav")
            is PocEvent.PhaseChanged -> Entry("internal/battle_turn.wav")
            // `duel_presentation.gd`: a summon only asks for card_move (the flight from the hand);
            // card_normal_brake belongs to an effect destruction, never to a summon.
            is PocEvent.MonsterSummoned -> Entry("internal/card_move.wav")
            is PocEvent.MonsterDestroyed -> Entry("internal/card_attacked_brake.wav")
            is PocEvent.Damage -> Entry("internal/damage.wav")
            is PocEvent.WindowOpen -> Entry("internal/chain.wav")
            // The dice cues (two per roll, ticks 64 and 80) are played by the dice effect itself.
            is PocEvent.SpellActivated -> Entry("internal/magic_active.wav")
            is PocEvent.DuelWon ->
                Entry(if (event.winner == 0) winJingle(game) else loseJingle(game))
            // S15.2/S15.5/T78: the set and special-summon FX events have no
            // cue of their own yet (the summon cue already fires through
            // MonsterSummoned), so they stay silent instead of guessing.
            // T74: CardActivated drives the activation FX only; a hand spell
            // already sounds through SpellActivated and trap/flip/self cues
            // are not mapped yet.
            // The original's effect player plays `reborn` for a summon by effect
            // (`Yugi_Pc.exe` 0x43e817); a fusion plays fusion1/fusion2 instead
            // (AudioDirector.fusionInFlight).
            is PocEvent.SpecialSummoned -> Entry("internal/reborn.wav")
            // `card_effect` -> magic_active for a trap or flip effect; a hand spell already
            // sounded through SpellActivated and a dice roll through the dice effect.
            is PocEvent.CardActivated ->
                if (event.kind == "spell" || event.kind == "dice") null else Entry("internal/magic_active.wav")
            // A set only flies from the hand: card_move (the effect constructor itself is silent).
            is PocEvent.MonsterSet, is PocEvent.SpellTrapSet -> Entry("internal/card_move.wav")
            is PocEvent.ControlChanged -> null
        }

        fun rewardJingle(game: String): String =
            if (game == "yugi") "stream/j_get.wav" else "stream/m_get.wav"

        /** Music of the game select and title screens. */
        fun tutorialTrack(game: String): String? = when (game) {
            "yugi" -> "stream/tutomenu.wav"
            "kaiba" -> "stream/m_tutome.wav"
            else -> null
        }

        fun titleTrack(game: String): String = when (game) {
            "kaiba" -> "stream/m_title.wav"
            "joey" -> "stream/m_menu.wav"
            else -> "stream/menu.wav"
        }

        /**
         * `duel_music.gd` (Yu437530, Ka437ae0, Jo44c320): a 3000 LP lead for the rival plays the
         * "furi" track (disadvantage), a 3000 LP lead for the player the "yuri" one; otherwise the
         * stage track of the match type. The LAN match is the reference's duel mode 3.
         */
        fun duelTrack(game: String, lan: Boolean, lpMe: Int, lpRival: Int): String {
            val diff = lpRival - lpMe
            val name = when {
                diff > 2999 -> if (game == "yugi") "lp_furi" else "m_furi"
                diff < -2999 -> if (game == "yugi") "lp_yuri" else "m_yuri"
                game == "yugi" -> "stage1"
                game == "kaiba" -> "m_duel1"
                else -> if (lan) "m_duel1" else "m_duel2"
            }
            return "stream/$name.wav"
        }

        fun bgmTracks(game: String): List<String> = when (game) {
            "yugi" -> listOf("stream/stage1.wav", "stream/stage2.wav")
            "kaiba" -> listOf("stream/m_duel1.wav", "stream/m_duel2.wav")
            "joey" -> listOf("stream/m_duel1.wav", "stream/m_duel2.wav", "stream/m_duel3.wav")
            else -> emptyList()
        }

        private fun winJingle(game: String): String =
            if (game == "yugi") "stream/j_win.wav" else "stream/m_win.wav"

        private fun loseJingle(game: String): String =
            if (game == "yugi") "stream/j_lose.wav" else "stream/m_lose.wav"
    }
}

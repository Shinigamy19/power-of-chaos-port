package com.reaprojects.poc.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Test
import java.io.File

/**
 * Pins the event -> file mapping table of [SoundBank.Mapping].
 *
 * The table itself is pure data, so the first group of tests runs
 * everywhere. The second group verifies that every mapped file REALLY
 * exists inside the built bundles; those tests are documented as
 * OPTIONAL and skip themselves when the (gitignored, locally built)
 * `assets-built` directory is absent, so the suite stays green on
 * machines without bundles.
 */
class SoundBankMappingTest {

    /** Every event kind the detector can emit; side/card id are irrelevant to the mapping key. */
    private val everyEvent = listOf(
        PocEvent.TurnChanged(1),
        PocEvent.PhaseChanged("battle"),
        PocEvent.MonsterSummoned(0, 7),
        PocEvent.MonsterDestroyed(1, 9),
        PocEvent.Damage(0, 1000, direct = false),
        PocEvent.Damage(1, 800, direct = true),
        PocEvent.WindowOpen(0, "summon"),
        PocEvent.SpellActivated(0, 1010),
        PocEvent.SpecialSummoned(0, 5, 1, false),
        PocEvent.DuelWon(0),
        PocEvent.DuelWon(1),
    )

    @Test
    fun `the table follows the reference duel_presentation sounds`() {
        for (game in listOf("yugi", "kaiba", "joey")) {
            fun cue(event: PocEvent) = SoundBank.Mapping.fileFor(event, game)?.file
            // A summon and a set only ask for the flight from the hand.
            assertEquals("internal/card_move.wav", cue(PocEvent.MonsterSummoned(0, 7)))
            assertEquals("internal/card_move.wav", cue(PocEvent.MonsterSet(0, 7, 1)))
            assertEquals("internal/card_move.wav", cue(PocEvent.SpellTrapSet(0, 7, 1)))
            // The dice cues come from the roll itself, so the activation is the plain spell cue.
            assertEquals("internal/magic_active.wav", cue(PocEvent.SpellActivated(0, 1203)))
            assertEquals(null, cue(PocEvent.CardActivated(0, 1204, "dice", 3)))
            assertEquals(null, cue(PocEvent.CardActivated(0, 1010, "spell", 0)))
            assertEquals("internal/magic_active.wav", cue(PocEvent.CardActivated(0, 1100, "trap", 0)))
        }
    }

    @Test
    fun `duel music follows the lead and the match type like duel_music gd`() {
        val t = SoundBank.Mapping::duelTrack
        assertEquals("stream/stage1.wav", t("yugi", false, 8000, 8000))
        assertEquals("stream/lp_furi.wav", t("yugi", false, 5000, 8000))
        assertEquals("stream/lp_yuri.wav", t("yugi", false, 8000, 5000))
        assertEquals("stream/stage1.wav", t("yugi", false, 5001, 8000))
        assertEquals("stream/m_duel1.wav", t("kaiba", false, 8000, 8000))
        assertEquals("stream/m_furi.wav", t("kaiba", false, 1000, 8000))
        assertEquals("stream/m_yuri.wav", t("joey", false, 8000, 1000))
        assertEquals("stream/m_duel2.wav", t("joey", false, 8000, 8000))
        assertEquals("stream/m_duel1.wav", t("joey", true, 8000, 8000))
    }

    // ------------------------------------------------------ mapping table

    @Test
    fun `every detector event kind resolves to a documented file for every game`() {
        for (game in listOf("yugi", "kaiba", "joey")) {
            for (event in everyEvent) {
                val entry = SoundBank.Mapping.fileFor(event, game)
                assertTrue("unmapped event: $event ($game)", entry != null)
                assertTrue(
                    "$event maps to the fallback in $game: ${entry!!.file}",
                    entry.file != SoundBank.Mapping.FALLBACK,
                )
                assertTrue(
                    "$event maps outside the bundle audio dirs: ${entry.file}",
                    entry.file.startsWith("internal/") || entry.file.startsWith("stream/"),
                )
            }
        }
    }

    @Test
    fun `internal sfx are short SoundPool cues and stream files are long MediaPlayer cues`() {
        for (event in everyEvent) {
            val entry = SoundBank.Mapping.fileFor(event, "yugi")!!
            val expected = if (entry.file.startsWith("stream/")) {
                SoundBank.Mapping.AudioFileKind.LONG
            } else {
                SoundBank.Mapping.AudioFileKind.SHORT
            }
            assertEquals("kind mismatch for $event", expected, SoundBank.Mapping.kindOf(entry.file))
        }
    }

    @Test
    fun `unmapped events fall back to a single documented file`() {
        assertEquals("internal/decide.wav", SoundBank.Mapping.FALLBACK)
        // The fallback itself must be classified (SoundPool, short cue).
        assertEquals(SoundBank.Mapping.AudioFileKind.SHORT, SoundBank.Mapping.kindOf(SoundBank.Mapping.FALLBACK))
    }

    @Test
    fun `the attack cue is the shared attack wav`() {
        assertEquals("internal/attack.wav", SoundBank.Mapping.DIRECT_ATTACK_CUE)
        assertEquals(SoundBank.Mapping.AudioFileKind.SHORT, SoundBank.Mapping.kindOf(SoundBank.Mapping.DIRECT_ATTACK_CUE))
    }

    @Test
    fun `an effect summon's MonsterSummoned is silent so reborn is the sole cue (bug 3)`() {
        // RE (Yugi_Pc.exe 0x43e817, duel-effects-re.md L232-235): the original's
        // effect player sounds `reborn` for a summon by effect, NOT the normal
        // position-change brake. A Monster Reborn revive emits BOTH a
        // MonsterSummoned(special=true) AND a SpecialSummoned; if the former
        // also plays card_normal_brake.wav (3.776s) it masks/starves reborn.wav
        // (2.487s) through the 4-per-second rate limiter. The special summon's
        // MonsterSummoned must therefore be suppressed.
        assertTrue(
            "effect-summon MonsterSummoned must be silent",
            SoundBank.Mapping.isSilent(PocEvent.MonsterSummoned(0, 1008, special = true)),
        )
        assertFalse(
            "a normal summon still sounds its cue",
            SoundBank.Mapping.isSilent(PocEvent.MonsterSummoned(0, 7, special = false)),
        )
        assertFalse(
            "SpecialSummoned itself must NOT be suppressed (it IS reborn)",
            SoundBank.Mapping.isSilent(PocEvent.SpecialSummoned(0, 1008, 1, false)),
        )
        assertEquals(
            "internal/reborn.wav",
            SoundBank.Mapping.fileFor(PocEvent.SpecialSummoned(0, 1008, 1, false), "yugi")!!.file,
        )
    }

    @Test
    fun `bgm tracks are defined per game and shuffle across the duel tracks`() {
        val yugi = SoundBank.Mapping.bgmTracks("yugi")
        assertTrue("yugi ships stage1/stage2 as duel BGM: $yugi", "stream/stage1.wav" in yugi && "stream/stage2.wav" in yugi)
        val kaiba = SoundBank.Mapping.bgmTracks("kaiba")
        assertTrue("kaiba ships m_duel1/m_duel2: $kaiba", "stream/m_duel1.wav" in kaiba && "stream/m_duel2.wav" in kaiba)
        val joey = SoundBank.Mapping.bgmTracks("joey")
        assertTrue(
            "joey ships m_duel1..3: $joey",
            joey.containsAll(listOf("stream/m_duel1.wav", "stream/m_duel2.wav", "stream/m_duel3.wav")),
        )
    }

    @Test
    fun `reward jingle is defined per game`() {
        assertEquals("stream/j_get.wav", SoundBank.Mapping.rewardJingle("yugi"))
        assertEquals("stream/m_get.wav", SoundBank.Mapping.rewardJingle("kaiba"))
        assertEquals("stream/m_get.wav", SoundBank.Mapping.rewardJingle("joey"))
    }

    @Test
    fun `duel start plays the start cue before the music`() {
        assertEquals("internal/start.wav", SoundBank.Mapping.DUEL_START_CUE)
    }

    @Test
    fun `victory and defeat jingles are defined for every game`() {
        for (game in listOf("yugi", "kaiba", "joey")) {
            val win = SoundBank.Mapping.fileFor(PocEvent.DuelWon(0), game)!!.file
            val lose = SoundBank.Mapping.fileFor(PocEvent.DuelWon(1), game)!!.file
            assertTrue("$game win jingle must be a stream file: $win", win.startsWith("stream/") && win.contains("win"))
            assertTrue("$game lose jingle must be a stream file: $lose", lose.startsWith("stream/") && lose.contains("lose"))
        }
        // Exact yugi names pinned (evidence: assets-built/yugi/audio listing).
        assertEquals("stream/j_win.wav", SoundBank.Mapping.fileFor(PocEvent.DuelWon(0), "yugi")!!.file)
        assertEquals("stream/j_lose.wav", SoundBank.Mapping.fileFor(PocEvent.DuelWon(1), "yugi")!!.file)
    }

    // ------------------------------------------- OPTIONAL bundle checks

    /** Locates assets-built/<game> walking up from the test working dir; null when absent. */
    private fun builtBundle(game: String): File? {
        var dir: File? = File(".").absoluteFile
        repeat(6) {
            if (dir == null) return null
            val candidate = File(File(dir, "assets-built"), game)
            if (File(candidate, "manifest.json").isFile) return candidate
            dir = dir.parentFile
        }
        return null
    }

    /** Bundle audio root: <bundle>/audio/<game>/<lang>; discovers the language dir. */
    private fun audioRoot(bundle: File, game: String): File? {
        val gameAudio = File(File(bundle, "audio"), game)
        return gameAudio.listFiles()?.firstOrNull { it.isDirectory }
    }

    @Test
    fun `OPTIONAL - every mapped file exists in the built yugi bundle`() {
        val bundle = builtBundle("yugi")
        Assume.assumeTrue("assets-built/yugi not present on this machine: skipping file-existence check", bundle != null)
        val root = audioRoot(bundle!!, "yugi")
        Assume.assumeTrue("yugi bundle has no audio/yugi/<lang>: skipping", root != null && root.isDirectory)
        val dir = root!!

        for (event in everyEvent) {
            val entry = SoundBank.Mapping.fileFor(event, "yugi")!!
            assertTrue("mapped file missing from the yugi bundle: ${entry.file}", File(dir, entry.file).isFile)
        }
        assertTrue(File(dir, SoundBank.Mapping.FALLBACK).isFile)
        assertTrue(File(dir, SoundBank.Mapping.DUEL_START_CUE).isFile)
        assertTrue(File(dir, SoundBank.Mapping.DIRECT_ATTACK_CUE).isFile)
        for (track in SoundBank.Mapping.bgmTracks("yugi")) {
            assertTrue("bgm track missing: $track", File(dir, track).isFile)
        }
        assertTrue(File(dir, SoundBank.Mapping.rewardJingle("yugi")).isFile)
    }

    @Test
    fun `OPTIONAL - every mapped file exists in the built kaiba and joey bundles`() {
        for (game in listOf("kaiba", "joey")) {
            val bundle = builtBundle(game)
            Assume.assumeTrue("assets-built/$game not present: skipping", bundle != null)
            val root = audioRoot(bundle!!, game)
            Assume.assumeTrue("$game bundle has no audio dir: skipping", root != null && root.isDirectory)
            val dir = root!!
            for (event in everyEvent) {
                val entry = SoundBank.Mapping.fileFor(event, game)!!
                assertTrue("$game: mapped file missing: ${entry.file}", File(dir, entry.file).isFile)
            }
            assertTrue(File(dir, SoundBank.Mapping.FALLBACK).isFile)
            assertTrue(File(dir, SoundBank.Mapping.DUEL_START_CUE).isFile)
            assertTrue(File(dir, SoundBank.Mapping.rewardJingle(game)).isFile)
            for (track in SoundBank.Mapping.bgmTracks(game)) {
                assertTrue("$game: bgm track missing: $track", File(dir, track).isFile)
            }
        }
    }
}

package com.reaprojects.poc.audio

import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.SoundPool
import java.io.File

/**
 * Plays the duel audio (S7/T7): owns the [SoundPool] (short SFX, lazily
 * loaded per file, capped concurrent voices) and the [MediaPlayer]s (long
 * BGM/jingles). Receives [PocEvent] batches on the MAIN thread — the same
 * thread the controller delivers states on — and applies:
 *
 * - a rate limit of at most [MAX_SFX_PER_SECOND] short SFX per second
 *   ([SfxRateLimiter], injected clock for testability of the policy),
 * - BGM that starts at duel begin and is only restarted when the chosen
 *   track changes,
 * - a master mute ([muted]) that silences SFX and pauses the music,
 * - [release] that frees every native player (no leaks after
 *   `DuelController.shutdown()` / `Activity.onDestroy()`).
 *
 * This class is deliberately NOT JVM-tested (it is pure Android glue);
 * every policy it applies (mapping, rate window, event derivation) lives
 * in the JVM-tested SoundBank/SfxRateLimiter/StateDiffDetector.
 */
class AudioDirector(
    private val bank: SoundBank,
    private val clock: () -> Long = { System.nanoTime() / 1_000_000L },
) {

    /** Master mute: silences SFX and pauses/resumes the music. */
    var muted: Boolean = false
        private set

    private var pool: SoundPool? = null
    private val soundIds = HashMap<String, Int>()          // path -> sample id
    private val pendingPlays = HashMap<Int, PlayRequest>() // sample id -> play when loaded
    private val limiter = SfxRateLimiter(MAX_SFX_PER_SECOND, 1_000L, clock)

    private var bgm: MediaPlayer? = null
    private var bgmTrack: File? = null
    private var jingle: MediaPlayer? = null

    private data class PlayRequest(val volume: Float)

    // ------------------------------------------------------------- events

    /** Handles one diff batch emitted by [DuelEventListener]. Main thread only. */
    fun onEvents(events: List<PocEvent>) {
        for (event in events) {
            // Bug 3: an effect summon's MonsterSummoned is silent - reborn.wav
            // (SpecialSummoned) is the sole cue, so it cannot be masked/starved
            // by the wrong position-change brake sound.
            if (SoundBank.Mapping.isSilent(event)) continue
            when (event) {
                is PocEvent.DuelWon -> playJingle(bank.cueFor(event))
                is PocEvent.Damage -> {
                    playSfx(bank.cueFor(event), SoundBank.Mapping.volumeFor(event))
                    if (event.direct) playSfx(bank.directAttackCue(), 1.0f)
                }
                is PocEvent.SpecialSummoned ->
                    if (fusionInFlight) playCue("internal/fusion2.wav") else playSfx(bank.cueFor(event), 1.0f)
                else -> playSfx(bank.cueFor(event), SoundBank.Mapping.volumeFor(event))
            }
        }
    }

    /** True while a fusion is being summoned: its summon sounds fusion2, not reborn. */
    var fusionInFlight: Boolean = false

    /** A bundle cue by relative path (`internal/ikenie.wav`), at full volume. */
    fun playCue(relative: String) {
        playSfx(bank.cue(relative), 1.0f)
    }

    /** One Exodia scene clip (`a`..`e`), at full volume. */
    fun playExodiaCue(letter: Char) {
        playSfx(bank.exodiaCue(letter), 1.0f)
    }

    /** Duel begin: start chime, then the BGM. */
    fun onDuelBegin() {
        playSfx(bank.startCue(), 1.0f)
        startBgm(bank.bgmTrack())
    }

    /** Duel end: stop the music; the win/lose jingle plays through its own player. */
    fun onDuelEnd() {
        stopBgm()
    }

    /** Reward dialog: the "card obtained" jingle. */
    fun onReward() {
        playJingle(bank.rewardCue())
    }

    fun setMuted(value: Boolean) {
        if (muted == value) return
        muted = value
        val player = bgm ?: return
        if (value) {
            if (player.isPlaying) player.pause()
        } else {
            player.start()
        }
    }

    /** Frees every native player. Idempotent; call from the activity teardown. */
    fun release() {
        pendingPlays.clear()
        pool?.release()
        pool = null
        soundIds.clear()
        stopBgm()
        jingle?.runCatching { release() }
        jingle = null
    }

    // -------------------------------------------------------------- music

    private fun startBgm(track: File?) {
        if (track == null) return
        // Restart only when the track actually changes (parent rule).
        if (track == bgmTrack && bgm != null) return
        stopBgm()
        val player = MediaPlayer()
        try {
            player.setDataSource(track.absolutePath)
            player.isLooping = true
            player.setVolume(BGM_VOLUME, BGM_VOLUME)
            player.setOnErrorListener { mp, _, _ -> mp.release(); true }
            player.prepare()
            if (!muted) player.start()
            bgm = player
            bgmTrack = track
        } catch (e: Exception) {
            player.release()
        }
    }

    private fun stopBgm() {
        bgm?.runCatching {
            if (isPlaying) stop()
            release()
        }
        bgm = null
        bgmTrack = null
    }

    private fun playJingle(file: File?) {
        if (file == null || muted) return
        jingle?.runCatching { release() }
        jingle = null
        val player = MediaPlayer()
        try {
            player.setDataSource(file.absolutePath)
            player.setOnCompletionListener { mp -> mp.release() }
            player.prepare()
            player.start()
            jingle = player
        } catch (e: Exception) {
            player.release()
        }
    }

    // --------------------------------------------------------------- sfx

    private fun playSfx(file: File?, volume: Float) {
        if (file == null || muted) return
        if (!limiter.tryAcquire()) return
        val pool = pool ?: newPool()
        val path = file.absolutePath
        val id = soundIds[path]
        if (id != null) {
            pool.play(id, volume, volume, 1, 0, 1.0f)
        } else {
            // Lazy load: queue the play for when the sample finishes loading.
            val newId = pool.load(path, 1)
            soundIds[path] = newId
            pendingPlays[newId] = PlayRequest(volume)
        }
    }

    private fun newPool(): SoundPool {
        val built = SoundPool.Builder()
            .setMaxStreams(MAX_CONCURRENT_STREAMS)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
            )
            .build()
        built.setOnLoadCompleteListener { sp, sampleId, _ ->
            pendingPlays.remove(sampleId)?.let { request ->
                if (!muted) sp.play(sampleId, request.volume, request.volume, 1, 0, 1.0f)
            }
        }
        pool = built
        return built
    }

    companion object {
        /** Parent rule: at most 4 short SFX per second. */
        const val MAX_SFX_PER_SECOND = 4

        /** Cap on simultaneous SoundPool voices. */
        const val MAX_CONCURRENT_STREAMS = 4

        private const val BGM_VOLUME = 0.6f
    }
}

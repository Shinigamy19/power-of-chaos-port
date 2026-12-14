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
 * - the original's mixer: per-file volume ([nativeGain]), [SFX_CHANNELS] voices
 *   and one queued speaker for Kaiba's lines,
 * - BGM that starts at duel begin and is only restarted when the chosen
 *   track changes,
 * - a master mute ([muted]) that silences SFX and pauses the music,
 * - [release] that frees every native player (no leaks after
 *   `DuelController.shutdown()` / `Activity.onDestroy()`).
 *
 * This class is deliberately NOT JVM-tested (it is pure Android glue);
 * every policy it applies (mapping, rate window, event derivation) lives
 * in the JVM-tested SoundBank/NativeMix/StateDiffDetector.
 */
class AudioDirector(private val bank: SoundBank) {

    /** Master mute: silences SFX and pauses/resumes the music. */
    var muted: Boolean = false
        private set

    private var pool: SoundPool? = null
    private val soundIds = HashMap<String, Int>()          // path -> sample id
    private val pendingPlays = HashMap<Int, PlayRequest>() // sample id -> play when loaded
    private val speechQueue = ArrayDeque<File>()
    private var speech: MediaPlayer? = null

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
                is PocEvent.Damage -> playSfx(bank.cueFor(event))
                // A fusion plays fusion2 on its own timeline (tick 96), never reborn.
                is PocEvent.SpecialSummoned -> if (!fusionInFlight) playSfx(bank.cueFor(event))
                else -> playSfx(bank.cueFor(event))
            }
        }
    }

    /** True while a fusion is being summoned: its summon sounds fusion2, not reborn. */
    var fusionInFlight: Boolean = false

    /** A bundle cue by relative path (`internal/ikenie.wav`). */
    fun playCue(relative: String) {
        playSfx(bank.cue(relative))
    }

    /** One Exodia scene clip (`a`..`e`). */
    fun playExodiaCue(letter: Char) {
        playSfx(bank.exodiaCue(letter))
    }

    private var lanDuel = false

    /** Duel begin: start chime, then the BGM for the match type and the starting life. */
    fun onDuelBegin(lan: Boolean, lpMe: Int, lpRival: Int) {
        lanDuel = lan
        playSfx(bank.startCue())
        startBgm(bank.bgmTrack(lan, lpMe, lpRival))
    }

    /** `music_by_lp`: after each life change the track follows the lead; the same track keeps playing. */
    fun onLifeChanged(lpMe: Int, lpRival: Int) {
        startBgm(bank.bgmTrack(lanDuel, lpMe, lpRival))
    }

    /**
     * `music_once`: [name] replaces the duel track and plays once; the duel track comes back when
     * it ends or after [restoreAfterMs] (the scene's end), whichever the caller knows.
     */
    fun playMusicOnce(name: String, restoreAfterMs: Long? = null) {
        val file = bank.stream(name)
        if (file == null || muted) return
        val back = bgmTrack
        stopBgm()
        val player = MediaPlayer()
        try {
            player.setDataSource(file.absolutePath)
            player.setVolume(bank.gain(file), bank.gain(file))
            player.prepare()
            player.start()
        } catch (e: Exception) {
            player.release()
            startBgm(back)
            return
        }
        jingle?.runCatching { release() }
        jingle = player
        val restore = Runnable {
            player.runCatching { release() }
            if (jingle === player) jingle = null
            if (bgm == null) startBgm(back)
        }
        player.setOnCompletionListener { restore.run() }
        if (restoreAfterMs != null) mainHandler.postDelayed(restore, restoreAfterMs)
    }

    private val mainHandler by lazy { android.os.Handler(android.os.Looper.getMainLooper()) }

    /** A menu screen's looping track by bare name (`menu`, `kaban`, `m_jyank`...). */
    fun onMenuTrack(name: String) {
        startBgm(bank.stream(name))
    }

    /** A menu cue (`cursor`, `decide`, `return`, `unable`...). */
    fun ui(name: String) {
        playCue("internal/$name.wav")
    }

    /** Leaving a screen: the music stops now, the effect pool lives on so a closing click is heard. */
    fun releaseSoon(delayMs: Long = 1500L) {
        stopBgm()
        stopSpeech()
        mainHandler.postDelayed({ release() }, delayMs)
    }

    /** The attack cue of the sword leaving its card. */
    fun playAttack() {
        playSfx(bank.directAttackCue())
    }

    /** Game select and title screens: their music loops, with no start chime. */
    fun onTitle() {
        startBgm(bank.titleTrack())
    }

    /** Tutorial menu: its own looping track, silent when the pack has none. */
    fun onTutorialMenu() {
        startBgm(bank.tutorialTrack())
    }

    fun onLanMenu() {
        startBgm(bank.lanTrack())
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
        if (value) stopSpeech()
        val player = bgm ?: return
        if (value) {
            if (player.isPlaying) player.pause()
        } else if (!paused) {
            player.start()
        }
    }

    private var paused = false

    /** The app left the foreground: silence music, jingle, speech and effects until [resume]. */
    fun pause() {
        paused = true
        for (player in listOf(bgm, jingle, speech)) player?.runCatching { if (isPlaying) pause() }
        pool?.autoPause()
    }

    /** Back in the foreground: continue what [pause] stopped (the music stays off when muted). */
    fun resume() {
        if (!paused) return
        paused = false
        pool?.autoResume()
        if (muted) return
        for (player in listOf(bgm, jingle, speech)) player?.runCatching { start() }
    }

    /** Frees every native player. Idempotent; call from the activity teardown. */
    fun release() {
        pendingPlays.clear()
        pool?.release()
        pool = null
        soundIds.clear()
        stopBgm()
        stopSpeech()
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
            val gain = bank.gain(track)
            player.setVolume(gain, gain)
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
            player.setVolume(bank.gain(file), bank.gain(file))
            player.prepare()
            player.start()
            jingle = player
        } catch (e: Exception) {
            player.release()
        }
    }

    // --------------------------------------------------------------- sfx

    private fun playSfx(file: File?) {
        if (file == null || muted) return
        if (bank.isSpeech(file)) {
            if (com.reaprojects.poc.data.PortSettings.quickPlay) return
            speechQueue.addLast(file)
            if (speech == null) nextLine()
            return
        }
        // shortcut: SoundPool steals the oldest voice when all are busy, the original drops the new one.
        val volume = bank.gain(file)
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

    private fun nextLine() {
        speech?.runCatching { release() }
        speech = null
        val file = speechQueue.removeFirstOrNull() ?: return
        val player = MediaPlayer()
        try {
            player.setDataSource(file.absolutePath)
            player.setOnCompletionListener { nextLine() }
            player.setVolume(bank.gain(file), bank.gain(file))
            player.prepare()
            player.start()
            speech = player
        } catch (e: Exception) {
            player.release()
            nextLine()
        }
    }

    private fun stopSpeech() {
        speechQueue.clear()
        speech?.runCatching { release() }
        speech = null
    }

    private fun newPool(): SoundPool {
        val built = SoundPool.Builder()
            .setMaxStreams(SFX_CHANNELS)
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
}

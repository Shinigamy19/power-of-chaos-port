// Reproductor de audio del port web. Único módulo con DOM/AudioContext; la
// selección de clips y duraciones vive pura en audio-clips.ts. Los wavs son los
// del original extraídos de Voice.dat (assets/<game>/audio/...), regenerables.
import { DUEL_MUSIC, jingleClip, rewardClip, selectClip, type SelectOpts } from './audio-clips.js';
import type { FxKind } from './fx.js';
import { isQueuedSpeech, nativeGain, SFX_CHANNELS } from './audio-mix.js';

type CtxFactory = () => AudioContext;

/** Reproductor con lazy-init: el AudioContext se crea en el primer gesto. */
export class AudioPlayer {
  private ctx: AudioContext | null = null;
  private buffers = new Map<string, AudioBuffer>();
  private readonly factory: CtxFactory;
  muted = false;
  /** Número de reproducciones iniciadas (para verificación/telemetría). */
  playedCount = 0;
  /** Último error de decodificación/carga (diagnóstico, no lanza). */
  lastError: string | null = null;

  private readonly musicFactory: (url: string) => HTMLAudioElement;
  /** Sound effect channels in use, and Kaiba's pending lines. */
  private sfxBusy = 0;
  private speaking = false;
  private speechQueue: Array<[string, string]> = [];

  constructor(factory?: CtxFactory, musicFactory?: (url: string) => HTMLAudioElement) {
    this.factory = factory ?? (() => new AudioContext());
    this.musicFactory = musicFactory ?? ((url) => new Audio(url));
  }

  /** Debe llamarse desde un gesto del usuario para desbloquear el audio. */
  unlock(): void {
    if (!this.ctx) {
      try { this.ctx = this.factory(); } catch (e) { this.lastError = String(e); }
    }
    if (this.ctx && this.ctx.state === 'suspended') void this.ctx.resume();
  }

  private async loadClip(key: string, name: string, folder = 'internal'): Promise<AudioBuffer | null> {
    const cacheKey = `${folder}/${key}/${name}`;
    const cached = this.buffers.get(cacheKey);
    if (cached) return cached;
    if (!this.ctx) return null;
    const url = `assets/${key}/audio/${key}/spanish/${folder}/${name}.wav`;
    try {
      const res = await fetch(url);
      if (!res.ok) { this.lastError = `fetch ${url}: ${res.status}`; return null; }
      const buf = await this.ctx.decodeAudioData(await res.arrayBuffer());
      this.buffers.set(cacheKey, buf);
      return buf;
    } catch (e) { this.lastError = String(e); return null; }
  }

  /** Clip del janken (carpeta stream/). loop para la música de fondo j_bm.
   *  Devuelve el BufferSource para poder detenerlo al salir del RPS. */
  playJanken(name: string, gameKey: string, loop = false): AudioBufferSourceNode | null {
    if (this.muted || !this.ctx) return null;
    // Un RPS nuevo no debe apilar loops: el j_bm anterior sigue sonando si
    // no se detiene antes (era la mezcla de canciones en el menú/RPS).
    if (loop) this.stopJankenLoop();
    const ctx = this.ctx;
    void this.loadClip(gameKey, name, 'stream').then((buf) => {
      if (!buf) return;
      if (loop && this.loopSource) return; // ya arrancó otro mientras cargaba
      const src = this.start(ctx, buf, nativeGain(gameKey, name), loop);
      if (loop) this.loopSource = src;
    });
    return null;
  }

  /** Detiene la música de fondo del janken (al entrar al duelo). */
  stopJankenLoop(): void {
    if (this.loopSource) { try { this.loopSource.stop(); } catch (e) {} this.loopSource = undefined; }
  }

  /**
   * Android AudioDirector.kt:93-102: silenciar detiene también el loop activo,
   * no solo bloquea reproducciones nuevas. Antes, la M durante el RPS dejaba
   * el j_bm sonando aunque `muted` ya fuera true.
   */
  setMuted(muted: boolean): void {
    this.muted = muted;
    if (muted) { this.stopJankenLoop(); this.stopMusic(); this.speechQueue = []; }
  }

  private loopSource?: AudioBufferSourceNode;
  private music: { pause(): void } | null = null;
  private duelActive = false;
  private duelEnded = false;

  /**
   * Duel soundtrack as the Android AudioDirector does it: start cue + random duel
   * music when a duel opens, a win/lose jingle when it ends, silence on leaving.
   * Called once per frame; `outcome` is 'ongoing' | 'win' | 'lose' | 'draw'.
   */
  syncDuel(inDuel: boolean, gameKey: string, outcome: string): void {
    if (!inDuel) {
      if (this.duelActive) { this.duelActive = false; this.stopMusic(); }
      return;
    }
    if (!this.duelActive) {
      this.duelActive = true;
      this.duelEnded = false;
      this.playStream(gameKey, 'start', 'internal');
      const tracks = DUEL_MUSIC[gameKey] ?? [];
      if (tracks.length) this.playMusic(gameKey, tracks[Math.floor(Math.random() * tracks.length)]);
    }
    if (outcome !== 'ongoing' && !this.duelEnded) {
      this.duelEnded = true;
      this.stopMusic();
      if (outcome !== 'draw') this.playStream(gameKey, jingleClip(gameKey, outcome === 'win'), 'stream');
    }
  }

  /** Reward dialog jingle (AudioDirector.onReward / SoundBank.rewardJingle). */
  playReward(gameKey: string): void {
    this.playStream(gameKey, rewardClip(gameKey), 'stream');
  }

  /** Streamed loop (HTMLAudioElement): the duel tracks are 5-28 MB wavs, not worth decoding. */
  playMusic(gameKey: string, name: string): void {
    this.stopMusic();
    if (this.muted) return;
    const el = this.musicFactory(`assets/${gameKey}/audio/${gameKey}/spanish/stream/${name}.wav`);
    el.loop = true;
    el.volume = nativeGain(gameKey, name);
    this.music = el;
    void el.play().catch((e: unknown) => { this.lastError = String(e); });
  }

  stopMusic(): void {
    if (this.music) { try { this.music.pause(); } catch (e) {} this.music = null; }
  }

  private playStream(gameKey: string, name: string, folder: string): void {
    if (this.muted || !this.ctx) return;
    const ctx = this.ctx;
    void this.loadClip(gameKey, name, folder).then((buf) => {
      if (buf) this.start(ctx, buf, nativeGain(gameKey, name));
    });
  }

  private start(ctx: AudioContext, buf: AudioBuffer, gain: number, loop = false): AudioBufferSourceNode {
    const src = ctx.createBufferSource();
    src.buffer = buf;
    src.loop = loop;
    const volume = ctx.createGain();
    volume.gain.value = gain;
    src.connect(volume);
    volume.connect(ctx.destination);
    src.start();
    this.playedCount++;
    return src;
  }

  /** Reproduce el clip correspondiente a un FxKind. No-op si mute/sin contexto. */
  play(kind: FxKind, gameKey: string, opts: SelectOpts = {}): void {
    const name = selectClip(kind, opts);
    if (name) this.playClip(name, gameKey);
  }

  /** Reproduce un clip por nombre (cues sin FxKind, p. ej. `coin`). No-op si mute/sin contexto. */
  playClip(name: string, gameKey: string): void {
    if (this.muted) return;
    if (!this.ctx) return; // aún no desbloqueado por un gesto
    if (isQueuedSpeech(gameKey, name)) {
      this.speechQueue.push([name, gameKey]);
      if (!this.speaking) this.nextLine();
      return;
    }
    if (this.sfxBusy >= SFX_CHANNELS) return; // the original drops it too
    this.sfxBusy++;
    const ctx = this.ctx;
    void this.loadClip(gameKey, name).then((buf) => {
      if (!buf) { this.sfxBusy--; return; }
      this.start(ctx, buf, nativeGain(gameKey, name)).onended = () => { this.sfxBusy--; };
    });
  }

  private nextLine(): void {
    const next = this.speechQueue.shift();
    this.speaking = next !== undefined;
    if (!next || !this.ctx) return;
    const ctx = this.ctx;
    const [name, gameKey] = next;
    void this.loadClip(gameKey, name).then((buf) => {
      if (!buf) { this.nextLine(); return; }
      this.start(ctx, buf, nativeGain(gameKey, name)).onended = () => this.nextLine();
    });
  }

  reset(): void {
    this.buffers.clear();
    this.lastError = null;
  }
}

// Reproductor de audio del port web. Único módulo con DOM/AudioContext; la
// selección de clips y duraciones vive pura en audio-clips.ts. Los wavs son los
// del original extraídos de Voice.dat (assets/<game>/audio/...), regenerables.
import { selectClip, type SelectOpts } from './audio-clips.js';
import type { FxKind } from './fx.js';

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

  constructor(factory?: CtxFactory) {
    this.factory = factory ?? (() => new AudioContext());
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
    const ctx = this.ctx;
    void this.loadClip(gameKey, name, 'stream').then((buf) => {
      if (!buf) return;
      const src = ctx.createBufferSource();
      src.buffer = buf;
      src.loop = loop;
      src.connect(ctx.destination);
      src.start();
      this.playedCount++;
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
    if (muted) this.stopJankenLoop();
  }

  private loopSource?: AudioBufferSourceNode;

  /** Reproduce el clip correspondiente a un FxKind. No-op si mute/sin contexto. */
  play(kind: FxKind, gameKey: string, opts: SelectOpts = {}): void {
    if (this.muted) return;
    const name = selectClip(kind, opts);
    if (!name) return;
    if (!this.ctx) return; // aún no desbloqueado por un gesto
    const ctx = this.ctx;
    void this.loadClip(gameKey, name).then((buf) => {
      if (!buf) return;
      const src = ctx.createBufferSource();
      src.buffer = buf;
      src.connect(ctx.destination);
      src.start();
      this.playedCount++;
    });
  }

  reset(): void {
    this.buffers.clear();
    this.lastError = null;
  }
}

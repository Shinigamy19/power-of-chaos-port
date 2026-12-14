import { describe, it, expect, vi, beforeEach } from 'vitest';
import { AudioPlayer } from '../src/audio';

// AudioContext falso: allow unlock/play sin DOM real.
class FakeCtx {
  state = 'suspended';
  buffers = 0;
  async resume() { this.state = 'running'; }
  async decodeAudioData(_buf: ArrayBuffer) { this.buffers++; return {} as AudioBuffer; }
  createBufferSource() { return { buffer: null, connect: () => {}, start: () => {} } as unknown as AudioBufferSourceNode; }
  createGain() { return { gain: { value: 1 }, connect: () => {} } as unknown as GainNode; }
  get destination() { return {} as AudioDestinationNode; }
}

describe('AudioPlayer (DOM-free with injected context)', () => {
  let ctx: FakeCtx;
  let player: AudioPlayer;

  beforeEach(() => {
    ctx = new FakeCtx();
    player = new AudioPlayer(() => ctx as unknown as AudioContext);
    // fetch falso que devuelve bytes cualquiera (el decode es fake).
    vi.stubGlobal('fetch', vi.fn(async () => ({ ok: true, status: 200, arrayBuffer: async () => new ArrayBuffer(8) })));
  });

  it('does not play before unlock and plays once after unlock', async () => {
    player.play('Battle', 'yugi');
    await new Promise((r) => setTimeout(r, 0));
    expect(player.playedCount).toBe(0);

    player.unlock();
    expect(ctx.state).toBe('running');
    player.play('Battle', 'yugi');
    await new Promise((r) => setTimeout(r, 0));
    expect(player.playedCount).toBe(1);
    expect(ctx.buffers).toBe(1);
  });

  it('a second j_bm loop stops the first instead of stacking music', async () => {
    player.unlock();
    const stopped: string[] = [];
    vi.spyOn(ctx, 'createBufferSource').mockImplementation(() => ({
      buffer: null, loop: false,
      connect: () => {}, start: () => {},
      stop: () => stopped.push('loop'),
    }) as unknown as AudioBufferSourceNode);
    player.playJanken('j_bm', 'yugi', true);
    await new Promise((r) => setTimeout(r, 0));
    player.playJanken('j_bm', 'yugi', true);
    await new Promise((r) => setTimeout(r, 0));
    expect(stopped).toEqual(['loop']); // el primer loop se detuvo
  });

  it('caches decoded clips (second play reuses the buffer)', async () => {
    player.unlock();
    player.play('Set', 'yugi');
    await new Promise((r) => setTimeout(r, 0));
    player.play('Set', 'yugi'); // mismo clip card_move (Shuffle ya no suena aquí: 4 cues en main.ts)
    await new Promise((r) => setTimeout(r, 0));
    expect(player.playedCount).toBe(2);
    expect(ctx.buffers).toBe(1);
  });

  it('skips silent kinds and respects mute', async () => {
    player.unlock();
    player.play('Grave', 'yugi'); // null clip
    await new Promise((r) => setTimeout(r, 0));
    expect(player.playedCount).toBe(0);
    player.muted = true;
    player.play('Battle', 'yugi');
    await new Promise((r) => setTimeout(r, 0));
    expect(player.playedCount).toBe(0);
  });

  it('phase and turn banners play the original cues (SoundBank.kt:25-26)', async () => {
    player.unlock();
    player.play('PhaseBanner', 'yugi'); // battle_turn
    await new Promise((r) => setTimeout(r, 0));
    player.play('TurnBanner', 'yugi'); // turn_change
    await new Promise((r) => setTimeout(r, 0));
    expect(player.playedCount).toBe(2);
  });

  it('setMuted stops an already-running janken loop', () => {
    const stop = vi.fn();
    (player as any).loopSource = { stop };
    player.setMuted(true);
    expect(player.muted).toBe(true);
    expect(stop).toHaveBeenCalledOnce();
    expect((player as any).loopSource).toBeUndefined();
  });
});

describe('AudioPlayer duel soundtrack', () => {
  function setup() {
    const urls: string[] = [];
    let paused = 0;
    const el = (url: string) => {
      urls.push(url);
      return { loop: false, play: async () => {}, pause: () => { paused++; } } as unknown as HTMLAudioElement;
    };
    const ctx = new FakeCtx();
    vi.stubGlobal('fetch', vi.fn(async () => ({ ok: true, status: 200, arrayBuffer: async () => new ArrayBuffer(8) })));
    const p = new AudioPlayer(() => ctx as unknown as AudioContext, el);
    p.unlock();
    return { p, urls, paused: () => paused };
  }
  const flush = () => new Promise((r) => setTimeout(r, 0));

  it('starts the start cue and a looping duel track once per duel', async () => {
    const { p, urls } = setup();
    p.syncDuel(true, 'yugi', 'ongoing');
    p.syncDuel(true, 'yugi', 'ongoing');
    await flush();
    expect(urls).toHaveLength(1);
    expect(urls[0]).toMatch(/assets\/yugi\/audio\/yugi\/spanish\/stream\/stage[12]\.wav$/);
    expect(p.playedCount).toBe(1); // internal/start
  });

  it('swaps the music for the win jingle at the end and stops on leaving', async () => {
    const { p, paused } = setup();
    p.syncDuel(true, 'kaiba', 'ongoing');
    await flush();
    p.syncDuel(true, 'kaiba', 'win');
    p.syncDuel(true, 'kaiba', 'win');
    await flush();
    expect(paused()).toBe(1);
    expect(p.playedCount).toBe(2); // start + m_win once
    p.syncDuel(false, 'kaiba', 'ongoing');
  });

  it('muting stops the music', () => {
    const { p, paused } = setup();
    p.syncDuel(true, 'joey', 'ongoing');
    p.setMuted(true);
    expect(paused()).toBe(1);
  });
});

describe('AudioPlayer channels (original mixer)', () => {
  it('drops a sound when the six effect channels are busy', async () => {
    const player = new AudioPlayer(() => new FakeCtx() as unknown as AudioContext);
    vi.stubGlobal('fetch', vi.fn(async () => ({ ok: true, status: 200, arrayBuffer: async () => new ArrayBuffer(8) })));
    player.unlock();
    for (let i = 0; i < 8; i++) player.playClip('damage', 'yugi');
    await new Promise((r) => setTimeout(r, 0));
    expect(player.playedCount).toBe(6);
  });
});

import { describe, it, expect, vi, beforeEach } from 'vitest';
import { AudioPlayer } from '../src/audio';

// AudioContext falso: allow unlock/play sin DOM real.
class FakeCtx {
  state = 'suspended';
  buffers = 0;
  async resume() { this.state = 'running'; }
  async decodeAudioData(_buf: ArrayBuffer) { this.buffers++; return {} as AudioBuffer; }
  createBufferSource() { return { buffer: null, connect: () => {}, start: () => {} } as unknown as AudioBufferSourceNode; }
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

  it('caches decoded clips (second play reuses the buffer)', async () => {
    player.unlock();
    player.play('Set', 'yugi');
    await new Promise((r) => setTimeout(r, 0));
    player.play('Shuffle', 'yugi'); // mismo clip card_move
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

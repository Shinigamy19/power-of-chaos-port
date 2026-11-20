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
    player.play('PhaseBanner', 'yugi'); // null clip
    await new Promise((r) => setTimeout(r, 0));
    expect(player.playedCount).toBe(0);
    player.muted = true;
    player.play('Battle', 'yugi');
    await new Promise((r) => setTimeout(r, 0));
    expect(player.playedCount).toBe(0);
  });
});

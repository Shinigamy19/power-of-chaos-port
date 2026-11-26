import { describe, it, expect, vi } from 'vitest';
import { SfxRateLimiter, SFX_MAX_PER_WINDOW, SFX_WINDOW_MS } from '../src/sfx-rate-limiter';
import { AudioPlayer } from '../src/audio';

// Android SfxRateLimiter.kt: sliding window, 4 short SFX per 1000 ms.
describe('SfxRateLimiter (Android SfxRateLimiter.kt)', () => {
  it('allows at most four short SFX inside a one-second window', () => {
    const limiter = new SfxRateLimiter();
    expect(SFX_MAX_PER_WINDOW).toBe(4);
    expect(SFX_WINDOW_MS).toBe(1000);
    for (let i = 0; i < 4; i++) expect(limiter.tryAcquire(500)).toBe(true);
    expect(limiter.tryAcquire(500)).toBe(false);
  });

  it('frees the window only once the oldest stamp is 1000 ms old', () => {
    const limiter = new SfxRateLimiter();
    for (let i = 0; i < 4; i++) expect(limiter.tryAcquire(1000)).toBe(true);
    expect(limiter.tryAcquire(1999)).toBe(false);
    expect(limiter.tryAcquire(2000)).toBe(true);
  });

  it('slides: a burst at a later time still obeys the same cap', () => {
    const limiter = new SfxRateLimiter();
    expect(limiter.tryAcquire(100)).toBe(true);
    expect(limiter.tryAcquire(200)).toBe(true);
    expect(limiter.tryAcquire(900)).toBe(true);
    expect(limiter.tryAcquire(1000)).toBe(true);
    expect(limiter.tryAcquire(1050)).toBe(false); // el stamp de 100 expira en 1100
    expect(limiter.tryAcquire(1100)).toBe(true);
  });
});

describe('AudioPlayer short-SFX cap', () => {
  it('drops a fifth cue in the same 1000 ms window', async () => {
    class FakeCtx {
      state = 'running';
      async decodeAudioData() { return {} as AudioBuffer; }
      createBufferSource() { return { buffer: null, connect: () => {}, start: () => {} } as unknown as AudioBufferSourceNode; }
      get destination() { return {} as AudioDestinationNode; }
    }
    let now = 1000;
    vi.stubGlobal('fetch', vi.fn(async () => ({ ok: true, status: 200, arrayBuffer: async () => new ArrayBuffer(8) })));
    const p = new AudioPlayer(() => new FakeCtx() as unknown as AudioContext, undefined, () => now);
    p.unlock();
    const flush = () => new Promise((r) => setTimeout(r, 0));
    for (let i = 0; i < 5; i++) { p.play('Battle', 'yugi'); await flush(); }
    expect(p.playedCount).toBe(4);
    now = 2000;
    p.play('Battle', 'yugi');
    await flush();
    expect(p.playedCount).toBe(5);
  });
});

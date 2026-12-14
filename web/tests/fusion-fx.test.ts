import { describe, it, expect } from 'vitest';
import { FusionFxTimeline as T, fusionFrame } from '../src/fusion-fx';

// Android FusionFxPresenter / footage 04-17-25 (60fps, native 800x600).
describe('fusion effect (vortex + ring)', () => {
  it('flights the materials to +-85px around the vortex centre', () => {
    const f = fusionFrame(0, 400, 300, [
      { id: 556, x: 100, y: 300, w: 50, h: 72 },
      { id: 560, x: 700, y: 300, w: 50, h: 72 },
    ]);
    expect(f!.cards.length).toBe(2);
    // al inicio siguen en su origen; al terminar el vuelo están a +-85.
    const end = fusionFrame(T.FLIGHT_MS, 400, 300, [
      { id: 556, x: 100, y: 300, w: 50, h: 72 },
      { id: 560, x: 700, y: 300, w: 50, h: 72 },
    ]);
    expect(end!.cards[0].cx).toBeCloseTo(400 - 85, 0);
    expect(end!.cards[1].cx).toBeCloseTo(400 + 85, 0);
    expect(end!.cards[0].w).toBeCloseTo(50, 0);
  });

  it('shows the violet spiral 3s then the white ring 600ms', () => {
    expect(fusionFrame(2000, 400, 300, [])!.uzuScale).toBeGreaterThan(0);
    expect(fusionFrame(4800, 400, 300, [])!.uzuScale).toBe(0);
    expect(fusionFrame(T.FLIGHT_MS + T.VORTEX_MS - 100, 400, 300, [])!.circleAlpha).toBeGreaterThan(0);
  });

  it('ends after flight + vortex + ring', () => {
    expect(T.TOTAL_MS).toBe(5300);
    expect(fusionFrame(5300, 400, 300, [])).toBeNull();
  });
});

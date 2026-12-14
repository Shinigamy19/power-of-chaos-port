import { describe, it, expect } from 'vitest';
import {
  SceneWipe, wipeRevealed, wipeKeptSpan, wipeRevealedMode,
  SCENE_WIPE_END, SCENE_WIPE_RELEASE,
} from '../src/scene-wipe';

describe('scene wipe driver', () => {
  it('advances 16 per native tick and releases the destination at 240', () => {
    const wipe = new SceneWipe();
    wipe.advance(0.034); // algo más de 1/30 s
    expect(wipe.progress).toBe(16);
    for (let i = 0; i < 14; i++) wipe.advance(0.034);
    expect(wipe.progress).toBe(SCENE_WIPE_RELEASE);
    expect(wipe.released).toBe(true);
    expect(wipe.done).toBe(false);
    wipe.advance(0.034);
    expect(wipe.progress).toBe(SCENE_WIPE_END);
    expect(wipe.done).toBe(true);
  });

  it('is time-based: one long delta runs several ticks', () => {
    const wipe = new SceneWipe();
    wipe.advance(3 / 30); // tres ticks de una vez
    expect(wipe.progress).toBe(48);
  });
});

describe('generic row reveal (0x13)', () => {
  it('reveals rows 0 and 2 from the left with progress', () => {
    expect(wipeRevealed(399, 0, 64)).toBe(true);
    expect(wipeRevealed(400, 0, 64)).toBe(false);
    expect(wipeRevealed(0, 1, 64)).toBe(false); // fila 1 va 128 atrás
  });

  it('reveals rows 2 and 3 from the right', () => {
    expect(wipeRevealed(399, 2, 64)).toBe(true);
    expect(wipeRevealed(398, 2, 64)).toBe(false);
    expect(wipeRevealed(799, 3, 129)).toBe(true); // fase 1: 6 px desde la derecha
    expect(wipeRevealed(793, 3, 129)).toBe(true);
    expect(wipeRevealed(792, 3, 129)).toBe(false);
  });

  it('is fully revealed at 256 and hidden at 0', () => {
    expect(wipeRevealed(799, 3, 256)).toBe(true);
    expect(wipeRevealed(0, 0, 0)).toBe(false);
  });
});

describe('effect modes', () => {
  it('0x1e ellipse grows from the left edge', () => {
    expect(wipeRevealedMode(426, 300, 128, 0x1e)).toBe(true);
    expect(wipeRevealedMode(427, 300, 128, 0x1e)).toBe(false);
    expect(wipeRevealedMode(0, 300 - 426, 128, 0x1e)).toBe(true);
    expect(wipeRevealedMode(0, 300 - 428, 128, 0x1e)).toBe(false); // dy < -half
    expect(wipeRevealedMode(0, 300 + 427, 128, 0x1e)).toBe(false); // dy >= half
  });

  it('0x20 doubles the radius around the horizontal center', () => {
    expect(wipeRevealedMode(50, 300, 128, 0x20)).toBe(true);
    expect(wipeRevealedMode(49, 300, 128, 0x20)).toBe(false);
    expect(wipeRevealedMode(749, 300, 128, 0x20)).toBe(true);
    expect(wipeRevealedMode(750, 300, 128, 0x20)).toBe(false);
  });

  it('0x2a reveals rows mod 16 inclusively', () => {
    expect(wipeRevealedMode(0, 1, 16, 0x2a)).toBe(true);
    expect(wipeRevealedMode(0, 2, 16, 0x2a)).toBe(false);
  });

  it('0x4b reveals 16-px bands with decreasing length and clamps to 599', () => {
    expect(wipeRevealedMode(0, 589, 240, 0x4b)).toBe(true);
    expect(wipeRevealedMode(0, 591, 240, 0x4b)).toBe(false); // banda 36: bottom 590
    expect(wipeRevealedMode(0, 598, 240, 0x4b)).toBe(true); // banda 37 recortada a 599
    expect(wipeRevealedMode(0, 599, 240, 0x4b)).toBe(false);
  });

  it('falls back to the row reveal for other ids and short-circuits at 0/256', () => {
    expect(wipeRevealedMode(100, 0, 64, 0x13)).toBe(true);
    expect(wipeRevealedMode(799, 599, 256, 0x1e)).toBe(true);
    expect(wipeRevealedMode(799, 599, 0, 0x4b)).toBe(false);
  });
});

describe('SceneWipe.revealedAt', () => {
  it('exposes the mode math for the current progress', () => {
    const wipe = new SceneWipe(0x2a);
    wipe.advance(0.034); // progress 16 -> p >> 4 = 1
    expect(wipe.revealedAt(0, 1)).toBe(true);
    expect(wipe.revealedAt(0, 2)).toBe(false);
  });
});

describe('wipeKeptSpan', () => {
  it('es el complemento de wipeRevealed en cada fila', () => {
    for (const progress of [0, 16, 128, 144, 240, 256]) {
      for (let y = 0; y < 4; y++) {
        const [x, w] = wipeKeptSpan(y, progress);
        for (const px of [0, 1, 399, 400, 798, 799]) {
          expect(px >= x && px < x + w).toBe(!wipeRevealed(px, y, progress));
        }
      }
    }
  });
});

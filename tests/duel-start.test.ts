import { describe, it, expect } from 'vitest';
import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { DuelStartTimeline as T, duelStartDim, duelStartAlpha, duelStartScale } from '../src/duel-start';

// Android DuelStartTimeline / footage 2026-11-12_01-06-20.mp4 (REA-measured).
describe('duel start beat (COMENZAR DUELO)', () => {
  it('dims in at 0.75-0.95s and out at 2.15-2.65s', () => {
    expect(duelStartDim(700)).toBe(0);
    expect(duelStartDim(950)).toBeCloseTo(T.MAX_DIM, 2);
    expect(duelStartDim(1500)).toBeCloseTo(T.MAX_DIM, 2);
    expect(duelStartDim(2650)).toBeCloseTo(0, 2);
  });

  it('lettering pops in at 0.95s, holds, gone by 2.35s', () => {
    expect(duelStartAlpha(900)).toBe(0);
    expect(duelStartAlpha(1150)).toBeCloseTo(1, 2);
    expect(duelStartAlpha(1800)).toBeCloseTo(1, 2);
    expect(duelStartAlpha(2350)).toBeCloseTo(0, 2);
  });

  it('is drawn by the duel renderer from blindsAt with the native lettering', () => {
    const ui = readFileSync(join(process.cwd(), 'src', 'ui.ts'), 'utf8');
    expect(ui).toMatch(/duelStartDim\(blindsMs\)/);
    expect(ui).toMatch(/duelStartAlpha\(blindsMs\)/);
    expect(ui).toMatch(/duelStartScale\(blindsMs\)/);
    expect(ui).toMatch(/duel_start_s\.png/);
  });

  it('lettering zooms 1.4 -> 1.0 over the first 200ms', () => {
    expect(duelStartScale(950)).toBeCloseTo(1.4, 2);
    expect(duelStartScale(1150)).toBeCloseTo(1, 2);
    expect(T.TOTAL_MS).toBe(2650);
  });
});

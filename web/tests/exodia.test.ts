import { describe, it, expect } from 'vitest';
import { readFileSync, existsSync } from 'node:fs';
import { join } from 'node:path';
import { hasRealContent } from './fixtures/real-content';
import {
  ExodiaTimeline as T, cuesBetween, dim, popped, reveal, cardsAlpha,
  artAlpha, armsOpen, ballScale, whiteAlpha, whiteBand,
} from '../src/exodia';

// Port of Android ExodiaScene/ExodiaTimeline (Yugi_Pc.exe Exodia callback 0x43bff0).
describe('Exodia timeline (original REA thresholds)', () => {
  it('cue letters fire on the first frame of each phase', () => {
    expect(cuesBetween(-1, 0)).toEqual(['a']);
    expect(cuesBetween(0, 3159)).toEqual([]);
    expect(cuesBetween(3159, 3160)).toEqual(['b']);
    expect(cuesBetween(5079, 5080)).toEqual(['c']);
    expect(cuesBetween(5719, 5720)).toEqual(['d']);
    expect(cuesBetween(8359, 8360)).toEqual(['e']);
  });

  it('the five pieces pop in head-first, then one every 0.5s', () => {
    expect(T.POP_AT).toEqual([400, 1860, 2360, 2860, 3360]);
    expect(popped(399, 0)).toBe(false);
    expect(popped(400, 0)).toBe(true);
    expect(popped(1859, 1)).toBe(false);
  });

  it('reveal, card fade, art fade and white slit follow the measured windows', () => {
    expect(reveal(4440)).toBe(0);
    expect(reveal(4700)).toBeCloseTo(0.5, 2);
    expect(reveal(4960)).toBe(1);
    expect(cardsAlpha(5900)).toBe(0);
    expect(artAlpha(5800)).toBe(0);
    expect(artAlpha(6600)).toBe(1);
    expect(whiteAlpha(8860)).toBe(1);
    expect(whiteBand(9400)).toBe(1);
    expect(whiteBand(10280)).toBe(0);
  });

  // The exodia WAVs live in the extracted asset bundles: needs npm run extract.
  it.skipIf(!hasRealContent)('is emitted on an Exodia win and the five cues exist in every bundle [needs extracted assets]', () => {
    const duel = readFileSync(join(process.cwd(), 'src', 'duel.ts'), 'utf8');
    expect(duel).toMatch(/kind: 'Exodia'/);
    for (const game of ['yugi', 'kaiba', 'joey']) {
      for (const c of 'abcde') {
        const p = join(process.cwd(), 'assets', game, 'audio', game, 'spanish', 'internal', `exodia_${c}.wav`);
        expect(existsSync(p), `${game}/exodia_${c}`).toBe(true);
      }
    }
  });

  it('the board dims to 0.45 and the orb swells to 14x with an eased ramp', () => {
    expect(dim(600)).toBeCloseTo(0.45, 2);
    expect(armsOpen(8360)).toBe(true);
    expect(ballScale(8360)).toBeCloseTo(1, 2);
    expect(ballScale(8860)).toBeCloseTo(14, 2);
    expect(T.TOTAL_MS).toBe(10280);
  });
});

import { describe, it, expect } from 'vitest';
import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { twoProngedChoice, decodeTwoPronged } from '../src/two-pronged';

describe('two-pronged encoding (PickPresenter.twoProngedChoice)', () => {
  it('encodes own a, own b and rival c as 1 + a + 5b + 25c', () => {
    expect(twoProngedChoice(0, 1, 0)).toBe(6);  // 1 + 0 + 5
    expect(twoProngedChoice(2, 4, 3)).toBe(98); // 1 + 2 + 20 + 75
  });

  it('round-trips through the engine decoder', () => {
    for (const [a, b, c] of [[0, 1, 0], [2, 4, 3], [4, 0, 2], [1, 3, 4]]) {
      expect(decodeTwoPronged(twoProngedChoice(a, b, c))).toEqual({ a, b, c });
    }
    expect(decodeTwoPronged(0)).toBeNull();
  });
});

describe('two-pronged picker wiring (DuelActivity.activateTrapFromWindow)', () => {
  const ui = () => readFileSync(join(process.cwd(), 'src', 'ui.ts'), 'utf8');

  it('the engine decodes and validates the three zones', () => {
    const src = readFileSync(join(process.cwd(), 'src', 'duel.ts'), 'utf8');
    expect(src).toMatch(/const a = code % 5;/);
    expect(src).toMatch(/const b = Math\.floor\(code \/ 5\) % 5;/);
    expect(src).toMatch(/const c = Math\.floor\(code \/ 25\)/);
  });

  it('clicking the trap in the window opens the three-step picker', () => {
    const src = ui();
    expect(src).toMatch(/chooseTwoPronged:\$\{card\.id\}/);
    expect(src).toMatch(/decision\.startsWith\('chooseTwoPronged:'\)/);
  });

  it('the picker asks for own, own (skipping a), then rival', () => {
    const src = ui();
    expect(src).toMatch(/function handleTwoProngedPickClick\(/);
    expect(src).toMatch(/tp\.step === 0/);
    expect(src).toMatch(/tp\.step === 1/);
    expect(src).toMatch(/tp\.step === 2/);
    expect(src).toMatch(/twoProngedChoice\(/);
  });

  it('the picker is checked before the window handlers', () => {
    expect(ui()).toMatch(/if \(ui\.twoProngedPick && handleTwoProngedPickClick\(ui, x, y\)\) return;/);
  });
});

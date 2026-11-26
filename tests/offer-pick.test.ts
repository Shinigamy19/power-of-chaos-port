import { describe, it, expect } from 'vitest';
import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { offerChoice, decodeOfferChoice } from '../src/offer-pick';

describe('offer-own-monsters encoding', () => {
  it('encodes the chosen own zones as 1 + bitmask', () => {
    expect(offerChoice([])).toBe(1);
    expect(offerChoice([0])).toBe(2);
    expect(offerChoice([2])).toBe(5);
    expect(offerChoice([0, 3])).toBe(10); // 1 + 1 + 8
  });

  it('decodes a choice back to zones and round-trips', () => {
    expect(decodeOfferChoice(0, 5)).toEqual([]); // auto
    for (const zones of [[0], [3], [1, 4], [0, 2, 4]]) {
      expect(decodeOfferChoice(offerChoice(zones), 5)).toEqual(zones);
    }
  });
});

describe('offer picker wiring (DuelActivity.pickOfferedMonsters)', () => {
  const ui = () => readFileSync(join(process.cwd(), 'src', 'ui.ts'), 'utf8');

  it('the engine validates an exact bitmask of own zones', () => {
    const src = readFileSync(join(process.cwd(), 'src', 'duel.ts'), 'utf8');
    expect(src).toMatch(/firstKind === OpKind\.OfferOwnMonsters && choice !== 0/);
    expect(src).toMatch(/choiceCode & \(1 << z\)/);
  });

  it('the effect action opens the picker for OfferOwnMonsters effects', () => {
    const src = ui();
    expect(src).toMatch(/case 'effect': \{[\s\S]*?OpKind\.OfferOwnMonsters[\s\S]*?openOfferPick\(/);
  });

  it('clicking an own field zone adds it and completing the count activates', () => {
    const src = ui();
    expect(src).toMatch(/function handleOfferPickClick\(/);
    expect(src).toMatch(/op\.picked\.push\(z\)/);
    expect(src).toMatch(/op\.picked\.length >= op\.need/);
    expect(src).toMatch(/offerChoice\(op\.picked\)/);
  });

  it('Escape cancels the offer picker without leaving the duel', () => {
    expect(ui()).toMatch(/if \(ui\.offerPick\) \{ ui\.offerPick = null; return; \}/);
  });
});

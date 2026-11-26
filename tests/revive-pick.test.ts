import { describe, it, expect } from 'vitest';
import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { reviveCode, decodeReviveChoice } from '../src/revive-pick';

// Android RevivePresenter.code: 1 + (gy_index shl 2) + (side shl 1) + defense.
describe('revive pick encoding', () => {
  it('encodes own/rival graveyard index and attack/defense', () => {
    expect(reviveCode(0, 0, false)).toBe(1);   // propio índice 0, ataque
    expect(reviveCode(0, 0, true)).toBe(2);    // propio índice 0, defensa
    expect(reviveCode(0, 1, false)).toBe(3);   // rival índice 0, ataque
    expect(reviveCode(2, 0, false)).toBe(9);   // propio índice 2, ataque
    expect(reviveCode(3, 1, true)).toBe(16);   // rival índice 3, defensa
  });

  it('round-trips every encoding through the decoder', () => {
    for (let index = 0; index < 8; index++) {
      for (const side of [0, 1]) {
        for (const defense of [false, true]) {
          expect(decodeReviveChoice(reviveCode(index, side, defense)))
            .toEqual({ index, side, defense });
        }
      }
    }
    expect(decodeReviveChoice(0)).toBeNull(); // choice 0 = auto
  });
});

describe('revive picker wiring (DuelActivity RevivePresenter)', () => {
  const ui = () => readFileSync(join(process.cwd(), 'src', 'ui.ts'), 'utf8');

  it('the Activar action opens the picker for Monster Reborn', () => {
    expect(ui()).toMatch(/case 'activate': \{[\s\S]*?if \(action\.cardId === kMonsterRebornId\) \{ openRevivePick\(/);
  });

  it('targets come from both graveyards, own first', () => {
    const src = ui();
    expect(src).toMatch(/function openRevivePick\(/);
    expect(src).toMatch(/for \(const side of \[0, 1\]\)/);
    expect(src).toMatch(/side === 0 \? 'tuyo' : 'rival'/);
  });

  it('picking a target then a position activates with the encoded choice', () => {
    const src = ui();
    expect(src).toMatch(/reviveCode\(/);
    expect(src).toMatch(/activateHandSpell\(duel, human, cardId, choice\)/);
    expect(src).toMatch(/Posición de ataque/);
    expect(src).toMatch(/Posición de defensa/);
  });

  it('Escape cancels the picker without leaving the duel', () => {
    expect(ui()).toMatch(/if \(ui\.revivePick\) \{ ui\.revivePick = null; return; \}/);
  });
});

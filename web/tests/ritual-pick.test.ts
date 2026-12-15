import { describe, it, expect } from 'vitest';
import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { ritualPickChoice, ritualPickKey, ritualPickTotal, RitualCandidate } from '../src/ritual-pick';

// Android RitualPickPresenter (exe Duel::activate_hand_spell): choice = 1 + mask,
// bit z = zona de campo z, bit 5+i = carta de mano i.
const C = (field: boolean, index: number, level: number): RitualCandidate =>
  ({ field, index, level, name: `c${index}` });

describe('ritual tribute picker', () => {
  it('builds the engine choice as 1 + bitmask', () => {
    expect(ritualPickChoice([])).toBe(1);
    expect(ritualPickChoice([C(true, 0, 4)])).toBe(2);       // 1 + bit0
    expect(ritualPickChoice([C(true, 2, 3)])).toBe(5);       // 1 + bit2
    expect(ritualPickChoice([C(false, 0, 2)])).toBe(33);     // 1 + bit5
    expect(ritualPickChoice([C(true, 0, 4), C(false, 1, 2)])).toBe(1 + 1 + (1 << 6));
  });

  it('keys candidates by (fromField, index) so field/hand index 0 differ', () => {
    expect(ritualPickKey(C(true, 0, 1))).toEqual([true, 0]);
    expect(ritualPickKey(C(false, 0, 1))).toEqual([false, 0]);
  });

  it('totals the levels of the picked tributes', () => {
    expect(ritualPickTotal([C(true, 0, 4), C(true, 1, 3), C(false, 2, 2)],
      [[true, 0], [false, 2]])).toBe(6);
  });
});

describe('ritual tribute picker wiring (DuelActivity.startRitualPick)', () => {
  const ui = () => readFileSync(join(process.cwd(), 'src', 'ui.ts'), 'utf8');

  it('the Activar action opens the picker for a ritual spell', () => {
    expect(ui()).toMatch(/case 'activate': \{\s*\/\/ Ritual[^\n]*\n\s*if \(findRitual\(action\.cardId\)\) \{[\s\S]{0,200}?openRitualPick\(/);
  });

  it('candidates come from the field and the hand, skipping the spell and ritual monster', () => {
    const src = ui();
    expect(src).toMatch(/function openRitualPick\(/);
    expect(src).toMatch(/i === monsterIndex \|\| i === spellIndex\) continue/);
    expect(src).toMatch(/!def\.isSpell && !def\.isTrap/);
  });

  it('a row adds a tribute and activates when the level is reached', () => {
    const src = ui();
    expect(src).toMatch(/rp\.picked\.push\(\[c\.field, c\.index\]\)/);
    expect(src).toMatch(/ritualPickTotal\(rp\.candidates, rp\.picked\) >= rp\.level\) confirmRitualPick\(ui\)/);
  });

  it('the picker shows the gathered/level progress and campo/mano labels', () => {
    const src = ui();
    expect(src).toMatch(/\(Nivel \$\{gathered\}\/\$\{rp\.level\}\)/);
    expect(src).toMatch(/c\.field \? 'campo' : 'mano'/);
  });

  it('Escape cancels the picker without leaving the duel', () => {
    expect(ui()).toMatch(/if \(ui\.ritualPick\) \{ ui\.ritualPick = null; return; \}/);
  });
});

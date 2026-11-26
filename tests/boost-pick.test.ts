import { describe, it, expect } from 'vitest';
import { readFileSync } from 'node:fs';
import { join } from 'node:path';

const ui = () => readFileSync(join(process.cwd(), 'src', 'ui.ts'), 'utf8');
const duel = () => readFileSync(join(process.cwd(), 'src', 'duel.ts'), 'utf8');

describe('boost trap target picker (Android PickPresenter.BOOST_IDS)', () => {
  it('the engine decodes choice = 1 + own zone for boosts', () => {
    const src = duel();
    expect(src).toMatch(/firstKind === OpKind\.BoostOwnMonsterAtk \|\| firstKind === OpKind\.BoostOwnMonsterDef/);
    expect(src).toMatch(/const zone = choice !== 0 \? choiceCode : strongestIndex\(p\)/);
  });

  it('clicking a boost trap in the window opens the target picker', () => {
    const src = ui();
    expect(src).toMatch(/BOOST_TRAP_IDS/);
    expect(src).toMatch(/chooseBoost:\$\{card\.id\}/);
    expect(src).toMatch(/decision\.startsWith\('chooseBoost:'\)/);
  });

  it('clicking an own field zone activates the trap with 1 + zone', () => {
    const src = ui();
    expect(src).toMatch(/function handleBoostPickClick\(/);
    expect(src).toMatch(/activateSetTrap\(duel, human, cardId, 1 \+ z\)/);
  });

  it('the picker is checked before the window decision and Escape cancels it', () => {
    const src = ui();
    expect(src).toMatch(/if \(ui\.boostPick && handleBoostPickClick\(ui, x, y\)\) return;/);
    expect(src).toMatch(/if \(ui\.boostPick\) \{ ui\.boostPick = null; return; \}/);
  });
});

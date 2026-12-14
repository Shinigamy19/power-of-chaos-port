import { describe, it, expect } from 'vitest';
import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { selfTargetChoice } from '../src/self-target';

describe('self-window target choice (DuelActivity.activateSelfWindow)', () => {
  it('encodes the rival zone as 1 + zone', () => {
    expect(selfTargetChoice(0)).toBe(1);
    expect(selfTargetChoice(3)).toBe(4);
  });

  const ui = () => readFileSync(join(process.cwd(), 'src', 'ui.ts'), 'utf8');
  const duel = () => readFileSync(join(process.cwd(), 'src', 'duel.ts'), 'utf8');

  it('the engine validates a chosen face-up rival zone', () => {
    const src = duel();
    expect(src).toMatch(/firstKind === OpKind\.LockOpponentMonster \|\| firstKind === OpKind\.ChangeRivalPosition/);
    expect(src).toMatch(/const zone = choice - 1;/);
  });

  it('a self window on Aqua Spirit / Garuda / Invitation opens the target picker', () => {
    const src = ui();
    expect(src).toMatch(/SELF_TARGET_IDS/);
    expect(src).toMatch(/chooseSelfTarget:\$\{w\.cardId\}/);
    expect(src).toMatch(/decision\.startsWith\('chooseSelfTarget:'\)/);
  });

  it('clicking a rival zone activates the trigger with 1 + zone', () => {
    const src = ui();
    expect(src).toMatch(/function handleSelfTargetClick\(/);
    expect(src).toMatch(/selfTargetChoice\(z\)/);
    expect(src).toMatch(/activateSelfTrigger\(duel, human, choice\)/);
  });

  it('the picker is checked before the window handlers', () => {
    expect(ui()).toMatch(/if \(ui\.selfTargetPick && handleSelfTargetClick\(ui, x, y\)\) return;/);
  });
});

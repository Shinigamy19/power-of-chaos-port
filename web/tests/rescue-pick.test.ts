import { describe, it, expect } from 'vitest';
import { readFileSync } from 'node:fs';
import { join } from 'node:path';

const ui = () => readFileSync(join(process.cwd(), 'src', 'ui.ts'), 'utf8');
const duel = () => readFileSync(join(process.cwd(), 'src', 'duel.ts'), 'utf8');

describe('rescue chooser (Android RescuePickPresenter)', () => {
  it('the engine exposes the battle-dead pool and decodes choice = 1 + index', () => {
    expect(duel()).toMatch(/export function rescueCandidates\(/);
    expect(duel()).toMatch(/firstKind === OpKind\.RescueBattleDead && choice !== 0/);
    expect(duel()).toMatch(/choice > rescueCandidates\(state, game\)\.length/);
  });

  it('the ui imports rescueCandidates from the engine', () => {
    expect(ui()).toMatch(/import \{[\s\S]*?rescueCandidates[\s\S]*?\} from '\.\/duel\.js'/);
  });

  it('the field effect branch offers one Activar row per rescue candidate', () => {
    const src = ui();
    expect(src).toMatch(/rescueCandidates\(duel, human\)/);
    expect(src).toMatch(/OpKind\.RescueBattleDead/);
    expect(src).toMatch(/type: 'effectAt', cardId: card\.id, choice: 1 \+ i/);
    expect(src).toMatch(/Activar: \$\{getCardName\(id\)\}/);
  });

  it('the existing effectAt action dispatches the chosen rescue to the engine', () => {
    expect(ui()).toMatch(/case 'effectAt':[\s\S]{0,400}?activateMonsterEffect\(duel, human, action\.cardId, action\.choice\)/);
  });
});

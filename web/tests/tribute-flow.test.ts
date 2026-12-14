import { describe, it, expect } from 'vitest';
import { readFileSync } from 'node:fs';
import { join } from 'node:path';

const ui = () => readFileSync(join(process.cwd(), 'src', 'ui.ts'), 'utf8');

describe('tribute flow (DuelActivity.onSummonClicked / onSetMonsterClicked)', () => {
  it('only summon asks SI/NO; set goes straight to tribute selection', () => {
    const src = ui();
    expect(src).toMatch(/case 'summon': \{[\s\S]*?tributeConfirm/);
    const start = src.indexOf("case 'setMonster': {");
    const end = src.indexOf("case 'activate': {", start);
    const block = src.slice(start, end);
    expect(block).toMatch(/openTributePick/);
    expect(block).not.toMatch(/tributeConfirm/);
  });

  it('the confirmation uses the game string and plays ikenie', () => {
    const src = ui();
    expect(src).toMatch(/tributePrompt\(/);
    expect(src).toMatch(/playClip\('ikenie'/);
  });

  it('chosen field zones are passed to the engine as tributeZones', () => {
    const src = ui();
    expect(src).toMatch(/normalSummon\(duel, human, cardId, 'attack', picked\)/);
    expect(src).toMatch(/setMonster\(duel, human, cardId, picked\)/);
  });

  it('the flow is checked before the card popup and cancels with Escape', () => {
    const src = ui();
    expect(src).toMatch(/if \(ui\.tributeConfirm/);
    expect(src).toMatch(/if \(ui\.tributePick/);
    expect(src).toMatch(/ui\.tributeConfirm = null; return;/);
  });
});

import { describe, it, expect } from 'vitest';
import { readFileSync } from 'node:fs';
import { join } from 'node:path';

const ui = () => readFileSync(join(process.cwd(), 'src', 'ui.ts'), 'utf8');

describe('summon response confirmation (DuelActivity.showWindowPopup)', () => {
  it('tracks the current summon window so the confirm is asked once', () => {
    const src = ui();
    expect(src).toMatch(/summonPromptFor/);
    expect(src).toMatch(/w\.kind === 'summon' && ui\.duelGame !== null && ui\.summonPromptFor !== duel\.window/);
    expect(src).toMatch(/ui\.summonPromptDoneFor !== duel\.window/);
    expect(src).toMatch(/ui\.summonPromptDoneFor = duel\.window; \/\/ SÍ/);
  });

  it('shows SI/NO with the verbatim prompt before the trap rows', () => {
    const src = ui();
    const start = src.indexOf('function drawWindowPrompt');
    const end = src.indexOf('\n}', start);
    const block = src.slice(start, end);
    expect(block).toMatch(/DIALOG\.summonTrapPrompt/);
    expect(block).toMatch(/summonPromptFor === w/);
    expect(block).toMatch(/centerText\(ctx, 'SÍ'/);
    expect(block).toMatch(/centerText\(ctx, 'NO'/);
  });

  it('SI opens the trap list; NO resolves (declines) the window', () => {
    const src = ui();
    expect(src).toMatch(/ui\.summonPromptFor && handleSummonPromptClick\(ui, x, y\)/);
    expect(src).toMatch(/runHumanAction\(ui, \{ kind: 'resolveWindow' \}, \(\) => resolveTriggerWindow\(duel\)\); \/\/ NO/);
  });
});

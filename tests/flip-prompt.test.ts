import { describe, it, expect } from 'vitest';
import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { flipPrompt, DESIGNATE_TARGET, DESIGNATE_TO_DESTROY } from '../src/flip-prompt';

describe('flip prompt strings (DialogText.kt / DuelActivity.showWindowPopup)', () => {
  it('Man-Eater Bug asks to destroy; other flips ask to designate', () => {
    expect(DESIGNATE_TARGET).toBe('Designa la carta que deseas como objetivo.');
    expect(DESIGNATE_TO_DESTROY).toBe('Designa al monstruo que deseas destruir.');
    expect(flipPrompt(500)).toBe('Designa al monstruo que deseas destruir.');
    expect(flipPrompt(540)).toBe('Designa la carta que deseas como objetivo.');
    expect(flipPrompt(119)).toBe('Designa la carta que deseas como objetivo.');
  });

  it('the flip picker uses the game strings, not an invented label', () => {
    const ui = readFileSync(join(process.cwd(), 'src', 'ui.ts'), 'utf8');
    expect(ui).toMatch(/flipPrompt\(fp\.cardId\)/);
    expect(ui).not.toMatch(/Designa el objetivo de/);
  });
});

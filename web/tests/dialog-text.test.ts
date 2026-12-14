import { describe, it, expect } from 'vitest';
import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { DIALOG, twoProngedPrompt, tributePrompt } from '../src/dialog-text';

describe('framed prompt strings (DialogText.kt, verbatim footage)', () => {
  it('uses the exact Spanish strings', () => {
    expect(DIALOG.reviveTarget).toBe('Selecciona en la lista la carta que deseas designar como objetivo.');
    expect(DIALOG.position).toBe('Selecciona la posición de visualización de la carta.');
    expect(DIALOG.firstOwn).toBe('Designa al primero de tus monstruos.');
    expect(DIALOG.secondOwn).toBe('Designa al segundo de tus monstruos.');
    expect(DIALOG.rivalToDestroy).toBe('Designa al monstruo del adversario que deseas destruir.');
    expect(DIALOG.summonTrapPrompt).toBe('¡Tu adversario realizado una Llamada a un monstruo con éxito! ¿Deseas activar una carta de Juego Rápido, Mágica o de Trampa?');
  });

  it('tribute confirmation keeps the original singular and plural forms', () => {
    expect(tributePrompt(1)).toBe('Para Llamar a este monstruo se requiere 1 Tributo. ¿Deseas Llamar?');
    expect(tributePrompt(2)).toBe('Para Llamar a este monstruo se requieren 2 Tributos. ¿Deseas Llamar?');
  });

  it('the summon response window uses the verbatim prompt', () => {
    const ui = readFileSync(join(process.cwd(), 'src', 'ui.ts'), 'utf8');
    expect(ui).toMatch(/DIALOG\.summonTrapPrompt/);
    expect(ui).not.toMatch(/¿Responder a la invocación de/);
  });

  it('Two-Pronged asks own, own then rival', () => {
    expect(twoProngedPrompt(0)).toBe(DIALOG.firstOwn);
    expect(twoProngedPrompt(1)).toBe(DIALOG.secondOwn);
    expect(twoProngedPrompt(2)).toBe(DIALOG.rivalToDestroy);
  });

  it('the web pickers use the game strings, not paraphrases', () => {
    const ui = readFileSync(join(process.cwd(), 'src', 'ui.ts'), 'utf8');
    expect(ui).toMatch(/DIALOG\.reviveTarget/);
    expect(ui).toMatch(/DIALOG\.position/);
    expect(ui).toMatch(/twoProngedPrompt\(tp\.step\)/);
    expect(ui).not.toMatch(/Elige un monstruo para revivir/);
    expect(ui).not.toMatch(/¿En qué posición\?/);
    expect(ui).not.toMatch(/Designa el primer monstruo propio/);
  });
});

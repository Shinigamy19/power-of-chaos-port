import { describe, it, expect } from 'vitest';
import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { collectionFooter, deckMagnifierFooter, GAME_LABELS } from '../src/collection-card';

describe('collection magnifier footer (CollectionActivity.showBigCard)', () => {
  it('lists owned copies and the games a card can be used in', () => {
    expect(collectionFooter(2, 0b011, 0)).toBe('Poseídas: 2 · Disponible en: Yugi, Kaiba');
    expect(collectionFooter(0, 0b100, 0)).toBe('Poseídas: 0 · No disponible en Yugi · Disponible en: Joey');
    expect(collectionFooter(1, 0, 1)).toBe('Poseídas: 1 · No disponible en Kaiba · Disponible en: Ningún juego conocido');
  });

  it('the deck editor magnifier footer counts copies and deck slots', () => {
    expect(deckMagnifierFooter(3, 2)).toBe('Poseídas: 3 · En el mazo: 2');
  });

  it('the web collection opens a big card with that footer', () => {
    const ui = readFileSync(join(process.cwd(), 'src', 'ui.ts'), 'utf8');
    expect(ui).toMatch(/collectionFooter\(/);
    expect(ui).toMatch(/collBig/);
    expect(ui).toMatch(/getCardDescription\(/);
    expect(ui).toMatch(/deckBig/);
    expect(ui).toMatch(/deckMagnifierFooter\(/);
    expect(GAME_LABELS).toHaveLength(3);
  });
});

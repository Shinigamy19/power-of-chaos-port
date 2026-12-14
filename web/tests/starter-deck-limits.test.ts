// Regression guard: the original per-card deck limits (card-limits.ts) must
// not invalidate the game's own starter decks. If a starter deck carried 3
// copies of a card the EXE limits to 1, the DeckValidator would reject it.
import { describe, it, expect } from 'vitest';
import { Game } from '../src/catalog.js';
import { starterDeck } from '../src/content.js';
import { maxCopies } from '../src/card-limits.js';

describe('starter decks respect the original per-card limits', () => {
  for (const [name, game] of [['yugi', Game.Yugi], ['kaiba', Game.Kaiba], ['joey', Game.Joey]] as const) {
    it(`${name} starter deck has no over-limit card`, () => {
      const deck = starterDeck(game);
      const counts = new Map<number, number>();
      for (const id of deck.main) counts.set(id, (counts.get(id) ?? 0) + 1);
      const violations = [...counts]
        .filter(([id, n]) => n > maxCopies(id))
        .map(([id, n]) => `#${id}: ${n} > ${maxCopies(id)}`);
      expect(violations).toEqual([]);
    });
  }
});

import { describe, it, expect } from 'vitest';
import { Game } from '../src/catalog';
import { newDuel, newDuelFromDecks, type DuelRng } from '../src/duel';
import { getDeck } from '../src/content';

// A start from two explicit decks: the online handshake carries both decks,
// so the engine must not read the first one from local storage.
describe('newDuelFromDecks', () => {
  const hostDeck = { main: Array.from({ length: 20 }, (_, i) => 9001 + i), fusion: [408, 612] };
  const guestDeck = { main: Array.from({ length: 20 }, (_, i) => 9101 + i), fusion: [612] };

  it('is deterministic for the same seats, opening player and seed', () => {
    const a = newDuelFromDecks([{ game: Game.Yugi, deck: hostDeck }, { game: Game.Kaiba, deck: guestDeck }], Game.Yugi, 4242);
    const b = newDuelFromDecks([{ game: Game.Yugi, deck: hostDeck }, { game: Game.Kaiba, deck: guestDeck }], Game.Yugi, 4242);
    for (const game of [Game.Yugi, Game.Kaiba]) {
      expect(a.players.get(game)!.hand.map((c) => c.id)).toEqual(b.players.get(game)!.hand.map((c) => c.id));
      expect(a.players.get(game)!.deck).toEqual(b.players.get(game)!.deck);
    }
    expect((a.rng as DuelRng).state).toBe((b.rng as DuelRng).state);
  });

  it('deals each seat exactly the deck it was given', () => {
    const duel = newDuelFromDecks([{ game: Game.Yugi, deck: hostDeck }, { game: Game.Kaiba, deck: guestDeck }], Game.Kaiba, 7);
    for (const [game, deck] of [[Game.Yugi, hostDeck], [Game.Kaiba, guestDeck]] as const) {
      const player = duel.players.get(game)!;
      const dealt = [...player.hand.map((c) => c.id), ...player.deck].sort((x, y) => x - y);
      expect(dealt).toEqual([...deck.main].sort((x, y) => x - y));
      expect(player.fusionDeck).toEqual(deck.fusion);
    }
  });

  it('honours the opening seat', () => {
    expect(newDuelFromDecks([{ game: Game.Yugi, deck: hostDeck }, { game: Game.Kaiba, deck: guestDeck }], Game.Kaiba, 1).turnPlayer)
      .toBe(Game.Kaiba);
    expect(newDuelFromDecks([{ game: Game.Yugi, deck: hostDeck }, { game: Game.Kaiba, deck: guestDeck }], undefined, 1).turnPlayer)
      .toBe(Game.Yugi);
  });

  it('keeps newDuel as the same start with the decks resolved locally', () => {
    const fromStorage = newDuel(Game.Yugi, Game.Kaiba, Game.Yugi, getDeck(Game.Kaiba), 99);
    const explicit = newDuelFromDecks(
      [{ game: Game.Yugi, deck: getDeck(Game.Yugi) }, { game: Game.Kaiba, deck: getDeck(Game.Kaiba) }],
      Game.Yugi,
      99,
    );
    for (const game of [Game.Yugi, Game.Kaiba]) {
      expect(explicit.players.get(game)!.hand.map((c) => c.id)).toEqual(fromStorage.players.get(game)!.hand.map((c) => c.id));
      expect(explicit.players.get(game)!.deck).toEqual(fromStorage.players.get(game)!.deck);
    }
  });

  it('keeps Math.random when no seed is given', () => {
    const duel = newDuelFromDecks([{ game: Game.Yugi, deck: hostDeck }, { game: Game.Kaiba, deck: guestDeck }]);
    expect(duel.rng).toBeUndefined();
  });
});

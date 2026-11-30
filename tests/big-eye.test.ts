// Card 170 "Ojo grande" (Big Eye, Kaiba tutorial 2).
// odd/tasks/battle-phase-parity.md L52: EXE handler 0x555d30 shows the
// controller's top <=5 deck cards and puts the chosen one on TOP. The flip
// trigger itself was not independently located (the one documented
// uncertainty), so the port models the human as always the activator and
// reuses the existing 5-card chooser/changePos route. In the web deck array
// the TOP is the END (drawCards uses pop), so index 0 = p.deck[length-1].
import { describe, it, expect } from 'vitest';
import { newDuel, changeBattlePosition, drawCards, targetChoices, type CardInstance } from '../src/duel';
import { Game } from '../src/catalog';

const BIG_EYE = 170;

function faceDown170(): CardInstance {
  return {
    id: BIG_EYE, owner: Game.Yugi, zone: 'field', position: 'defense',
    faceUp: false, summoningSick: false, attacked: false,
    setThisTurn: false, positionChanged: false,
  };
}

function armed(deck: number[]) {
  const d = newDuel(Game.Yugi, Game.Kaiba);
  d.phase = 'Main1';
  d.turnPlayer = Game.Yugi;
  const p = d.players.get(Game.Yugi)!;
  p.field.push(faceDown170());
  p.deck = [...deck];
  return { d, p };
}

describe('card 170 Ojo grande (deck-top reorder on flip)', () => {
  it('offers anonymous choices 1..min(5, deck.length) for the top deck cards', () => {
    const { d } = armed([100, 101, 102, 103, 104, 105]);
    // Deck has 6 cards -> at most the top 5 are offered, no card names revealed.
    expect(targetChoices(d, Game.Yugi, BIG_EYE).map((t) => t.choice)).toEqual([1, 2, 3, 4, 5]);
    expect(targetChoices(d, Game.Yugi, BIG_EYE).every((t) => !t.label.includes('100'))).toBe(true);
  });

  it('puts the chosen top-deck card on top (end) and keeps the others in order', () => {
    const { d, p } = armed([100, 101, 102, 103, 104, 105]);
    // Top (end) = 105; index 2 = 103; moving 103 to the end leaves the rest ordered.
    expect(changeBattlePosition(d, Game.Yugi, BIG_EYE, 1 + 2)).toBe(true);
    expect(p.deck).toEqual([100, 101, 102, 104, 105, 103]);
    expect(p.deck[p.deck.length - 1]).toBe(103);
  });

  it('keeps the draw invariant: the next draw takes the just-placed card', () => {
    const { d, p } = armed([100, 101, 102, 103, 104, 105]);
    changeBattlePosition(d, Game.Yugi, BIG_EYE, 1 + 3); // index 3 = 102
    expect(p.deck[p.deck.length - 1]).toBe(102);
    const handBefore = p.hand.length;
    drawCards(d, Game.Yugi, 1);
    expect(p.hand.length).toBe(handBefore + 1);
    expect(p.hand[p.hand.length - 1].id).toBe(102);
  });

  it('an out-of-range choice is a no-op (nothing reordered)', () => {
    const { d, p } = armed([100, 101, 102, 103, 104, 105]);
    changeBattlePosition(d, Game.Yugi, BIG_EYE, 1 + 5); // index 5 >= min(5, 6)
    expect(p.deck).toEqual([100, 101, 102, 103, 104, 105]);
  });

  it('choice 0 and a short deck behave sanely', () => {
    const zero = armed([100, 101, 102, 103, 104, 105]);
    changeBattlePosition(zero.d, Game.Yugi, BIG_EYE, 0);
    expect(zero.p.deck).toEqual([100, 101, 102, 103, 104, 105]);

    const short = armed([100, 101]); // only 2 cards -> choices 1..2
    expect(targetChoices(short.d, Game.Yugi, BIG_EYE).map((t) => t.choice)).toEqual([1, 2]);
    changeBattlePosition(short.d, Game.Yugi, BIG_EYE, 1 + 1); // index 1 = 100
    expect(short.p.deck).toEqual([101, 100]);
  });
});

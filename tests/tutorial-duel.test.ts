import { describe, it, expect } from 'vitest';
import { newDuel } from '../src/duel';
import { applyTutorialDuelRecord, undoOpeningDeal, type TutorialDuelStats } from '../src/tutorial-duel';
import { Game } from '../src/catalog';
import type { TutorialRecord } from '../src/tutorial';

const rec = (code: number, over: Partial<TutorialRecord> = {}): TutorialRecord =>
  ({ code, side: 0, ref: 0, param: 0, extra: 0, ...over });

function duelWithHand(ids: number[]) {
  const d = newDuel(Game.Yugi, Game.Kaiba, Game.Yugi, null, 7);
  const p = d.players.get(Game.Yugi)!;
  p.hand = ids.map((id) => ({ id, owner: Game.Yugi, zone: 'hand', position: 'attack', faceUp: true, summoningSick: true, attacked: false }));
  p.field = [];
  d.phase = 'Main1';
  return d;
}

describe('tutorial duel re-drive', () => {
  it('maps the phase records', () => {
    const d = duelWithHand([]);
    const pairs = [[0x50, 'Draw'], [0x51, 'Standby'], [0x52, 'Main1'], [0x53, 'Battle'], [0x54, 'Main2'], [0x55, 'End']] as const;
    for (const [code, phase] of pairs) {
      expect(applyTutorialDuelRecord(d, rec(code), Game.Yugi)).toBe(true);
      expect(d.phase).toBe(phase);
    }
  });

  it('summons the card id from hand to the first free zone', () => {
    const d = duelWithHand([311, 21]);
    expect(applyTutorialDuelRecord(d, rec(0x6f, { ref: 21 }), Game.Yugi)).toBe(true);
    const p = d.players.get(Game.Yugi)!;
    expect(p.hand.map((c) => c.id)).toEqual([311]);
    expect(p.field[0]).toMatchObject({ id: 21, zone: 'field', position: 'attack', faceUp: true });
    expect(applyTutorialDuelRecord(d, rec(0x6f, { ref: 311 }), Game.Yugi)).toBe(true);
    expect(p.field[1]).toMatchObject({ id: 311 });
  });

  it('sets a monster face down in defence', () => {
    const d = duelWithHand([311]);
    expect(applyTutorialDuelRecord(d, rec(0xc4, { ref: 311 }), Game.Yugi)).toBe(true);
    expect(d.players.get(Game.Yugi)!.field[0]).toMatchObject({ id: 311, faceUp: false, position: 'defense' });
  });

  it('targets the opponent seat with the side bit and counts skipped verbs', () => {
    const d = duelWithHand([]);
    const opp = d.players.get(Game.Kaiba)!;
    opp.hand = [{ id: 44, owner: Game.Kaiba, zone: 'hand', position: 'attack', faceUp: true, summoningSick: true, attacked: false }];
    opp.field = [];
    const stats: TutorialDuelStats = { applied: 0, skipped: 0 };
    expect(applyTutorialDuelRecord(d, rec(0x6f, { ref: 44, side: 1 }), Game.Yugi, stats)).toBe(true);
    expect(opp.field[0]).toMatchObject({ id: 44 });
    expect(applyTutorialDuelRecord(d, rec(0xf8, { ref: 2000 }), Game.Yugi, stats)).toBe(false);
    expect(applyTutorialDuelRecord(d, rec(0x6f, { ref: 9999 }), Game.Yugi, stats)).toBe(false); // no está en la mano
    expect(stats).toEqual({ applied: 1, skipped: 2 });
  });

  it('deals from the script hand refresh (0x61) and can undo the opening deal', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba, Game.Yugi, null, 7);
    const p = d.players.get(Game.Yugi)!;
    const originalHand = p.hand.map((c) => c.id);
    const deckBefore = p.deck.length;
    undoOpeningDeal(d);
    expect(p.hand).toHaveLength(0);
    expect(p.deck).toHaveLength(deckBefore + originalHand.length);
    // El re-reparto del guion devuelve exactamente la misma mano y orden.
    expect(applyTutorialDuelRecord(d, rec(0x61, { param: originalHand.length }), Game.Yugi)).toBe(true);
    expect(p.hand.map((c) => c.id)).toEqual(originalHand);
    // El bit de lado reparte al rival.
    const opp = d.players.get(Game.Kaiba)!;
    const oppBefore = opp.hand.length;
    applyTutorialDuelRecord(d, rec(0x61, { param: 2, side: 1 }), Game.Yugi);
    expect(opp.hand).toHaveLength(oppBefore + 2);
    expect(applyTutorialDuelRecord(d, rec(0x61, { param: 0 }), Game.Yugi)).toBe(false);
  });
});

import { describe, it, expect } from 'vitest';
import { newDuel, activateContinuousTrap, requirementMet, type CardInstance } from '../src/duel';
import { effectTable, EffectTiming, OpKind } from '../src/effects';
import { Game } from '../src/catalog';

function setST(id: number, game: Game): CardInstance {
  return { id, owner: game, zone: 'field', position: 'defense', faceUp: false, summoningSick: false, attacked: false, setThisTurn: false };
}
function field(id: number, game: Game): CardInstance {
  return { id, owner: game, zone: 'field', position: 'attack', faceUp: true, summoningSick: false, attacked: false };
}

// Android core duel.cpp:723-765 / 810-829: a set normal trap with OnMainPhaseTrap
// timing (Call of the Haunted 1095, Jar of Greed 1447) is activated manually in
// the owner's Main Phase, resolves once and leaves the field.
describe('main-phase traps (1095 / 1447)', () => {
  it('both effects are OnMainPhaseTrap entries', () => {
    const haunted = effectTable.find(1095);
    const jar = effectTable.find(1447);
    expect(haunted).not.toBeNull();
    expect(haunted!.timing).toBe(EffectTiming.OnMainPhaseTrap);
    expect(haunted!.ops[0].kind).toBe(OpKind.SpecialSummonFromGraveyard);
    expect(jar).not.toBeNull();
    expect(jar!.timing).toBe(EffectTiming.OnMainPhaseTrap);
    expect(jar!.ops[0].kind).toBe(OpKind.Draw);
  });

  it('Jar of Greed draws 1, leaves the field and goes to the graveyard', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    d.turnPlayer = Game.Yugi;
    const p1 = d.players.get(Game.Yugi)!;
    p1.hand = [];
    p1.st = [setST(1447, Game.Yugi)];
    const deckBefore = p1.deck.length;
    expect(activateContinuousTrap(d, Game.Yugi, 1447)).toBe(true);
    expect(p1.hand.length).toBe(1);
    expect(p1.deck.length).toBe(deckBefore - 1);
    expect(p1.st).toHaveLength(0);
    expect(p1.grave).toContain(1447);
  });

  it('Call of the Haunted revives an own graveyard monster and is spent', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    d.turnPlayer = Game.Yugi;
    const p1 = d.players.get(Game.Yugi)!;
    p1.st = [setST(1095, Game.Yugi)];
    p1.grave = [61];
    expect(requirementMet(d, Game.Yugi, effectTable.find(1095)!.requirement)).toBe(true);
    expect(activateContinuousTrap(d, Game.Yugi, 1095)).toBe(true);
    expect(p1.field.some((c) => c.id === 61)).toBe(true);
    expect(p1.grave).not.toContain(61);
    expect(p1.st).toHaveLength(0);
    expect(p1.grave).toContain(1095);
  });

  it('refuses a main-phase trap without the requirement or on the wrong phase', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    d.turnPlayer = Game.Yugi;
    const p1 = d.players.get(Game.Yugi)!;
    p1.st = [setST(1095, Game.Yugi)]; // no monster in the graveyard
    expect(requirementMet(d, Game.Yugi, effectTable.find(1095)!.requirement)).toBe(false);
    expect(activateContinuousTrap(d, Game.Yugi, 1095)).toBe(false);
    expect(p1.st.some((c) => c.id === 1095)).toBe(true);
    // With the requirement met, wrong phase still refuses.
    p1.grave = [61];
    d.phase = 'Battle';
    expect(activateContinuousTrap(d, Game.Yugi, 1095)).toBe(false);
    expect(p1.st.some((c) => c.id === 1095)).toBe(true);
    // And a set-this-turn trap is not activatable (TrapJustSet).
    d.phase = 'Main1';
    p1.st = [setST(1447, Game.Yugi)];
    p1.st[0].setThisTurn = true;
    expect(activateContinuousTrap(d, Game.Yugi, 1447)).toBe(false);
  });
});

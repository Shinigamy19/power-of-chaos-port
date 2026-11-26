import { describe, it, expect } from 'vitest';
import { newDuel, activateHandSpell } from '../src/duel';
import { effectTable, EffectTiming, OpKind, EffectTarget } from '../src/effects';
import { Game } from '../src/catalog';

function handCard(id: number, game: Game) {
  return { id, owner: game, zone: 'hand' as const, position: 'attack' as const, faceUp: true, summoningSick: true, attacked: false };
}

// Android core effects.cpp:244-246 (handler 0x55bcb0): draw 1 for the
// activator, then the RIVAL gains 1000 LP.
describe('Upstart Goblin 1065', () => {
  it('is an ignition spell: draw 1 self, opponent +1000 LP', () => {
    const fx = effectTable.find(1065);
    expect(fx).not.toBeNull();
    expect(fx!.timing).toBe(EffectTiming.Ignition);
    expect(fx!.ops[0].kind).toBe(OpKind.Draw);
    expect(fx!.ops[0].param).toBe(1);
    expect(fx!.ops[0].target).toBe(EffectTarget.Self);
    expect(fx!.ops[1].kind).toBe(OpKind.GainLife);
    expect(fx!.ops[1].param).toBe(1000);
    expect(fx!.ops[1].target).toBe(EffectTarget.Opponent);
  });

  it('resolves from the hand in Main1 with the mirrored LP effect', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.hand = [handCard(1065, Game.Yugi)];
    const deckBefore = p1.deck.length;
    const lp2Before = p2.lp;
    const lp1Before = p1.lp;
    expect(activateHandSpell(d, Game.Yugi, 1065)).toBe(true);
    expect(p1.hand.length).toBe(1); // spell left, one drawn
    expect(p1.grave).toContain(1065);
    expect(p1.deck.length).toBe(deckBefore - 1);
    expect(p2.lp).toBe(lp2Before + 1000);
    expect(p1.lp).toBe(lp1Before);
  });
});

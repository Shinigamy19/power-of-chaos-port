import { describe, it, expect } from 'vitest';
import { newDuel, activateHandSpell, requirementMet } from '../src/duel';
import { effectTable, EffectTiming, OpKind } from '../src/effects';
import { Game } from '../src/catalog';

function handCard(id: number, game: Game) {
  return { id, owner: game, zone: 'hand' as const, position: 'attack' as const, faceUp: true, summoningSick: true, attacked: false };
}

// Android core effects.cpp:212-221 (Premature Burial): pay 800 LP, revive the
// first own graveyard monster; precondition needs a monster, a free zone and
// at least 801 LP (so the cost can be paid).
describe('Premature Burial 1160', () => {
  it('is an ignition spell: pay 800 LP then revive from the graveyard', () => {
    const fx = effectTable.find(1160);
    expect(fx).not.toBeNull();
    expect(fx!.timing).toBe(EffectTiming.Ignition);
    expect(fx!.ops[0].kind).toBe(OpKind.PayLife);
    expect(fx!.ops[0].param).toBe(800);
    expect(fx!.ops[1].kind).toBe(OpKind.SpecialSummonFromGraveyard);
  });

  it('refuses at exactly 800 LP and revives when the cost is payable', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    p1.hand = [handCard(1160, Game.Yugi)];
    p1.grave = [61];
    const fx = effectTable.find(1160)!;
    p1.lp = 800;
    expect(requirementMet(d, Game.Yugi, fx.requirement)).toBe(false);
    expect(activateHandSpell(d, Game.Yugi, 1160)).toBe(false);
    expect(p1.hand.some((c) => c.id === 1160)).toBe(true);
    p1.lp = 8000;
    expect(requirementMet(d, Game.Yugi, fx.requirement)).toBe(true);
    expect(activateHandSpell(d, Game.Yugi, 1160)).toBe(true);
    expect(p1.lp).toBe(7200);
    expect(p1.field.some((c) => c.id === 61)).toBe(true);
    expect(p1.grave).not.toContain(61);
    expect(p1.grave).toContain(1160);
  });
});

import { describe, it, expect } from 'vitest';
import { newDuel, activateHandSpell, requirementMet } from '../src/duel';
import { effectTable, EffectTiming, OpKind } from '../src/effects';
import { Game } from '../src/catalog';

function handCard(id: number, game: Game) {
  return { id, owner: game, zone: 'hand' as const, position: 'attack' as const, faceUp: true, summoningSick: true, attacked: false };
}

// Android core effects.cpp:419-430 (Scapegoat): 4 Sheep Tokens (1922, 0/0,
// Defense) into the first 4 free zones + 1-turn attack lock; needs 4 zones.
// D11: updated to use SpecialSummonSheepTokens op (param=4) + AttackLock.
describe('Scapegoat 1902', () => {
  it('is an ignition spell with 4 token summons and an attack lock', () => {
    const fx = effectTable.find(1902);
    expect(fx).not.toBeNull();
    expect(fx!.timing).toBe(EffectTiming.Ignition);
    // D11: now uses SpecialSummonSheepTokens (param=4) + AttackLock
    expect(fx!.ops.filter((o) => o.kind === OpKind.SpecialSummonSheepTokens)).toHaveLength(1);
    expect(fx!.ops[0].kind).toBe(OpKind.SpecialSummonSheepTokens);
    expect(fx!.ops[0].param).toBe(4);
    expect(fx!.ops[1].kind).toBe(OpKind.AttackLock);
    expect(fx!.ops[1].param).toBe(1);
    expect(fx!.requirement?.ownFreeMonsterZones).toBe(4);
  });

  it('needs 4 free zones and places 4 Sheep Tokens in Defense with an attack lock', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    p1.hand = [handCard(1902, Game.Yugi)];
    const fx = effectTable.find(1902)!;
    // Three occupied zones: precondition fails, card stays in hand.
    p1.field = [61, 62, 63].map((id) => ({ id, owner: Game.Yugi, zone: 'field' as const, position: 'attack' as const, faceUp: true, summoningSick: false, attacked: false }));
    expect(requirementMet(d, Game.Yugi, fx.requirement)).toBe(false);
    expect(activateHandSpell(d, Game.Yugi, 1902)).toBe(false);
    // Empty field: four tokens, locked out of attacking this turn.
    p1.field = [];
    expect(requirementMet(d, Game.Yugi, fx.requirement)).toBe(true);
    expect(activateHandSpell(d, Game.Yugi, 1902)).toBe(true);
    const tokens = p1.field.filter((c) => c !== undefined);
    expect(tokens).toHaveLength(4);
    expect(tokens.every((c) => c.id === 1922 && c.position === 'defense' && c.faceUp)).toBe(true);
    expect(d.attackLocks[Game.Yugi]).toBe(1);
    expect(p1.grave).toContain(1902);
  });
});

import { describe, it, expect } from 'vitest';
import { newDuel, attack, activateSetTrap, type CardInstance } from '../src/duel';
import { effectTable, EffectTiming, OpKind } from '../src/effects';
import { Game } from '../src/catalog';

function field(id: number, game: Game): CardInstance {
  return { id, owner: game, zone: 'field', position: 'attack', faceUp: true, summoningSick: false, attacked: false };
}
function setST(id: number, game: Game): CardInstance {
  return { id, owner: game, zone: 'field', position: 'defense', faceUp: false, summoningSick: false, attacked: false, setThisTurn: false };
}

// Android core effects.cpp:252-253 (handler 0x5595f0): only animations,
// no state change beyond cancelling the pending attack.
describe('Negate Attack 960', () => {
  it('is an OnAttackDeclared trap that cancels the pending attack', () => {
    const fx = effectTable.find(960);
    expect(fx).not.toBeNull();
    expect(fx!.timing).toBe(EffectTiming.OnAttackDeclared);
    expect(fx!.ops[0].kind).toBe(OpKind.CancelPendingAttack);
  });

  it('cancels the attack: attacker survives but spent its attack, no damage', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Battle';
    d.openingTurn = false;
    d.turnPlayer = Game.Kaiba;
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.hand = [];
    p1.field = [field(61, Game.Yugi)];
    p1.st = [setST(960, Game.Yugi)];
    p2.hand = [];
    p2.field = [field(77, Game.Kaiba)];
    expect(attack(d, 77, 61)).toBe(true);
    expect(d.window).toBeDefined();
    expect(activateSetTrap(d, Game.Yugi, 960, 0)).toBe(true);
    expect(p2.field.some((c) => c.id === 77)).toBe(true); // atacante intacto
    expect(p2.field.find((c) => c.id === 77)!.attacked).toBe(true); // gastó su ataque
    expect(p1.lp).toBe(8000); // sin daño de batalla
    expect(p1.grave).toContain(960);
    expect(d.window).toBeUndefined();
  });
});

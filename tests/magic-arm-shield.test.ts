import { describe, it, expect } from 'vitest';
import { newDuel, attack, activateSetTrap, pendingTriggers, endTurn, type CardInstance } from '../src/duel';
import { effectTable, EffectTiming, OpKind } from '../src/effects';
import { Game } from '../src/catalog';

function monster(id: number, game: Game, atk: number, faceUp = true): CardInstance {
  return {
    id, owner: game, zone: 'field', position: faceUp ? 'attack' : 'defense',
    faceUp, summoningSick: false, attacked: false, tempAtk: atk,
  };
}
function setST(id: number, game: Game): CardInstance {
  return { id, owner: game, zone: 'field', position: 'defense', faceUp: false, summoningSick: false, attacked: false, setThisTurn: false };
}

/**
 * REA (odd/analysis/duel-effects-re.md:507-513): 990 shares Negate Attack's
 * attack precondition, takes a FACE-UP rival monster other than the attacker
 * into the controller's first empty zone, and relies on the existing
 * end-of-turn return. The port auto-picks the strongest (no chooser yet).
 */
function scenario(ownExtra = 0, rivalsFaceDown = false) {
  const d = newDuel(Game.Yugi, Game.Kaiba);
  d.phase = 'Battle';
  d.openingTurn = false;
  d.turnPlayer = Game.Kaiba;
  const p1 = d.players.get(Game.Yugi)!;   // trap controller / defender
  const p2 = d.players.get(Game.Kaiba)!;  // attacker
  p1.hand = [];
  p1.field = [monster(61, Game.Yugi, 0, true)];
  p1.field[0].position = 'defense';
  p1.field[0].tempDef = 9999; // the attack target survives, so zone indexes stay put
  p1.st = [setST(990, Game.Yugi)];
  for (let i = 0; i < ownExtra; i++) p1.field.push(monster(1922 + i, Game.Yugi, 0));
  p2.hand = [];
  // The attacker is the strongest face-up rival; filter 0x550970 excludes it.
  p2.field = [
    monster(77, Game.Kaiba, 4000),
    monster(195, Game.Kaiba, 3000, !rivalsFaceDown),
    monster(837, Game.Kaiba, 5000, false),
  ];
  expect(attack(d, 77, 61)).toBe(true);
  expect(d.window).toBeDefined();
  return { d, p1, p2 };
}

describe('Magic-Arm Shield 990', () => {
  it('is an OnAttackDeclared trap offered in the attack window', () => {
    const fx = effectTable.find(990);
    expect(fx).not.toBeNull();
    expect(fx!.timing).toBe(EffectTiming.OnAttackDeclared);
    expect(fx!.ops[0].kind).toBe(OpKind.TakeControlOtherOpponentMonster);
    expect(fx!.requirement?.ownMonsters).toBe(1);
    const { d, p1 } = scenario();
    expect(pendingTriggers(d)).toContain(990);
    expect(activateSetTrap(d, Game.Yugi, 990, 0)).toBe(true);
    expect(d.window).toBeUndefined();
    expect(p1.st).toHaveLength(0);
    expect(p1.grave).toContain(990);
    const attacker = d.players.get(Game.Kaiba)!.field.find((c) => c.id === 77);
    expect(attacker?.attacked).toBe(true);
  });

  it('takes the strongest face-up rival except the attacker', () => {
    const { d, p1, p2 } = scenario();
    expect(activateSetTrap(d, Game.Yugi, 990, 0)).toBe(true);
    expect(p2.field.some((c) => c.id === 195)).toBe(false);
    expect(p2.field.some((c) => c.id === 77)).toBe(true);
    expect(p2.field.find((c) => c.id === 77)!.originalOwner).toBeUndefined();
    expect(p2.field.some((c) => c.id === 837 && !c.faceUp)).toBe(true);
    const taken = p1.field.find((c) => c.id === 195);
    expect(taken).toBeDefined();
    expect(taken!.originalOwner).toBe(Game.Kaiba);
    expect(taken!.owner).toBe(Game.Yugi);
    expect(taken!.attacked).toBe(false);
    expect(taken!.summoningSick).toBe(false);
  });

  it('places the stolen monster in the first free own zone', () => {
    const { d, p1 } = scenario(1); // zones 0 and 1 are occupied
    expect(p1.field[2]).toBeUndefined();
    expect(activateSetTrap(d, Game.Yugi, 990, 0)).toBe(true);
    expect(p1.field[2]?.id).toBe(195);
    expect(p1.field[3]).toBeUndefined();
  });

  it('returns the borrowed monster at the end of the controller turn', () => {
    const { d, p1, p2 } = scenario();
    expect(activateSetTrap(d, Game.Yugi, 990, 0)).toBe(true);
    expect(endTurn(d)).toBe(true); // attacker's turn ends
    // The trap controller is the DEFENDER (Yugi); the shared return hook runs
    // for the player whose turn ends, so the monster comes home at the end of
    // Yugi's next turn (documented port simplification).
    expect(endTurn(d)).toBe(true); // Yugi's turn ends: Kaiba regains control
    expect(p1.field.some((c) => c.id === 195)).toBe(false);
    const back = p2.field.find((c) => c.id === 195);
    expect(back).toBeDefined();
    expect(back!.originalOwner).toBeUndefined();
    expect(back!.owner).toBe(Game.Kaiba);
  });

  it('does nothing when no own monster zone is free', () => {
    const { d, p1, p2 } = scenario(4); // all five zones occupied
    expect(p1.field).toHaveLength(5);
    expect(activateSetTrap(d, Game.Yugi, 990, 0)).toBe(true);
    expect(p1.field).toHaveLength(5);
    expect(p2.field.some((c) => c.id === 195)).toBe(true);
  });

  it('does nothing when only the attacker is face-up', () => {
    const { d, p1, p2 } = scenario(0, true);
    expect(activateSetTrap(d, Game.Yugi, 990, 0)).toBe(true);
    expect(p1.field.some((c) => c.id === 195)).toBe(false);
    expect(p2.field.find((c) => c.id === 195)!.faceUp).toBe(false);
    expect(p2.field.some((c) => c.id === 837 && !c.faceUp)).toBe(true);
  });
});

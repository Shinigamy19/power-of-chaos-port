import { describe, it, expect } from 'vitest';
import { newDuel, attack, chooseFlipTarget, applyAIAction, type CardInstance } from '../src/duel';
import { Game } from '../src/catalog';

const field = (id: number, owner: Game, extra: Partial<CardInstance> = {}): CardInstance => ({
  id, owner, zone: 'field', position: 'attack', faceUp: true, summoningSick: false, attacked: false, ...extra,
});

/** Ataque a un Man-Eater Bug seteado: el flip abre la ventana del core. */
function armed() {
  const d = newDuel(Game.Yugi, Game.Kaiba);
  d.openingTurn = false;
  d.phase = 'Battle';
  d.turnPlayer = Game.Yugi;
  const p1 = d.players.get(Game.Yugi)!;
  const p2 = d.players.get(Game.Kaiba)!;
  p1.field.push(field(61, Game.Yugi)); // atacante
  p2.field.push(field(500, Game.Kaiba, { faceUp: false, position: 'defense' }));
  return { d, p1, p2 };
}

describe('flip window on attack (core choose_flip_target)', () => {
  it('opens a flip window owned by the flipped monster controller, before damage', () => {
    const { d } = armed();
    expect(attack(d, 61, 500)).toBe(true);
    expect(d.window?.kind).toBe('flip');
    expect(d.window?.owner).toBe(Game.Kaiba);
    expect(d.pendingFlip).toMatchObject({ attackerPlayer: Game.Yugi, attackerId: 61, targetId: 500, attackerAtk: 1300 });
    expect(d.players.get(Game.Yugi)!.lp).toBe(8000); // sin daño todavía
  });

  it('an invalid pick keeps the window open', () => {
    const { d } = armed();
    attack(d, 61, 500);
    expect(chooseFlipTarget(d, 30)).toBe(false); // zona fuera de rango
    expect(d.window?.kind).toBe('flip');
  });

  it('choosing the attacker destroys it AND the flipped monster still takes the hit', () => {
    const { d, p1, p2 } = armed();
    attack(d, 61, 500);
    // code 5 + zona 0 del lado rival del flippeado (Yugi) = choice 6.
    expect(chooseFlipTarget(d, 6)).toBe(true);
    expect(d.window).toBeUndefined();
    expect(d.pendingFlip).toBeUndefined();
    expect(p1.field.some((c) => c.id === 61)).toBe(false);
    expect(p1.grave).toContain(61);
    // attacker_gone (duel.cpp:3699): el BugVOLTEADO muere igual (DEF 600 < 1300).
    expect(p2.field.some((c) => c.id === 500)).toBe(false);
    expect(p2.grave).toContain(500);
  });

  it('Dark-Eyes Illusionist (LockOpponentMonster) also opens the flip window', () => {
    // flip_needs_choice (core duel.cpp:3761-3764) includes LockOpponentMonster;
    // the web previously only opened the window for two of the five op kinds.
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.openingTurn = false;
    d.phase = 'Battle';
    d.turnPlayer = Game.Yugi;
    d.players.get(Game.Yugi)!.field.push(field(61, Game.Yugi));
    d.players.get(Game.Kaiba)!.field.push(field(729, Game.Kaiba, { faceUp: false, position: 'defense' }));
    expect(attack(d, 61, 729)).toBe(true);
    expect(d.window?.kind).toBe('flip');
    expect(d.window?.owner).toBe(Game.Kaiba);
  });

  it('Armed Ninja (DestroyFirstOpponentSpell) also opens the flip window', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.openingTurn = false;
    d.phase = 'Battle';
    d.turnPlayer = Game.Yugi;
    d.players.get(Game.Yugi)!.field.push(field(61, Game.Yugi));
    d.players.get(Game.Kaiba)!.field.push(field(468, Game.Kaiba, { faceUp: false, position: 'defense' }));
    expect(attack(d, 61, 468)).toBe(true);
    expect(d.window?.kind).toBe('flip');
    expect(d.window?.owner).toBe(Game.Kaiba);
  });

  it('the AI answers the flip window with the default target', () => {
    const { d } = armed();
    attack(d, 61, 500);
    applyAIAction(d, Game.Kaiba);
    expect(d.window).toBeUndefined();
    expect(d.pendingFlip).toBeUndefined();
  });
});

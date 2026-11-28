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

  // D12 Rigras Leever: the flip controller picks a card from the OTHER hand
  // (code = 1 + hand index); the other side still discards at random.
  function rigrasArmed() {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.openingTurn = false;
    d.phase = 'Battle';
    d.turnPlayer = Game.Kaiba;
    const yugi = d.players.get(Game.Yugi)!;
    const kaiba = d.players.get(Game.Kaiba)!;
    kaiba.field.push(field(61, Game.Kaiba));
    yugi.field.push(field(1256, Game.Yugi, { faceUp: false, position: 'defense' }));
    yugi.hand.length = 0;
    kaiba.hand.length = 0;
    yugi.hand.push({ id: 9100, owner: Game.Yugi, zone: 'hand', position: 'attack', faceUp: true, summoningSick: true, attacked: false });
    for (const id of [9200, 9201, 9202]) {
      kaiba.hand.push({ id, owner: Game.Kaiba, zone: 'hand', position: 'attack', faceUp: true, summoningSick: true, attacked: false });
    }
    expect(attack(d, 61, 1256)).toBe(true);
    return { d, yugi, kaiba };
  }

  it('Rigras Leever opens a flip window owned by the flipped monster controller', () => {
    const { d } = rigrasArmed();
    expect(d.window?.kind).toBe('flip');
    expect(d.window?.cardId).toBe(1256);
    expect(d.window?.owner).toBe(Game.Yugi);
  });

  it('Rigras Leever discards the chosen other-hand card and keeps the other side random', () => {
    const { d, yugi, kaiba } = rigrasArmed();
    // Choice 1 + index 2 in Kaiba's (the OTHER) hand -> 9202.
    expect(chooseFlipTarget(d, 3)).toBe(true);
    expect(d.window).toBeUndefined();
    expect(d.pendingFlip).toBeUndefined();
    expect(kaiba.hand.some((c) => c.id === 9202)).toBe(false);
    expect(kaiba.grave).toContain(9202);
    expect(kaiba.hand).toHaveLength(2);
    // Kaiba, as the other chooser, discarded a random card from Yugi's hand.
    expect(yugi.hand).toHaveLength(0);
  });

  it('Rigras Leever refuses an out-of-range hand pick without consuming the window', () => {
    const { d, yugi, kaiba } = rigrasArmed();
    expect(chooseFlipTarget(d, 4)).toBe(false); // Kaiba holds 3 cards: index 3 is past the end
    expect(chooseFlipTarget(d, 99)).toBe(false);
    expect(d.window?.kind).toBe('flip');
    expect(kaiba.hand).toHaveLength(3);
    expect(yugi.hand).toHaveLength(1);
    expect(kaiba.grave).not.toContain(9200);
    expect(kaiba.grave).not.toContain(9201);
    expect(kaiba.grave).not.toContain(9202);
    // A valid pick still resolves the same window.
    expect(chooseFlipTarget(d, 1)).toBe(true);
    expect(d.window).toBeUndefined();
    expect(kaiba.grave).toContain(9200);
  });

  it('Rigras Leever default answer keeps both discards automatic', () => {
    const { d, yugi, kaiba } = rigrasArmed();
    expect(chooseFlipTarget(d, 0)).toBe(true);
    expect(d.window).toBeUndefined();
    expect(kaiba.hand).toHaveLength(2);
    expect(yugi.hand).toHaveLength(0);
  });
});

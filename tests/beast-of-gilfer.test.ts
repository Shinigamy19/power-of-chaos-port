import { describe, it, expect } from 'vitest';
import { cardActions } from '../src/ui';
import {
  newDuel,
  activateHandSpell,
  activateMonsterEffect,
  attack,
  destroyMonster,
  atkOf,
  heldMonster,
  type CardInstance,
} from '../src/duel';
import { effectTable, EffectTiming, OpKind } from '../src/effects';
import { Game } from '../src/catalog';

/**
 * D11 / L81 — Beast of Gilfer 1242, DOCUMENTED APPROXIMATION.
 *
 * The original's table row 0x5ac6a0 -> handler state machine 0x560150 moves
 * the CARD ITSELF from the controller's Graveyard into a free S/T zone as an
 * equip on a face-up monster of EITHER side. Stat copy, damage reflection and
 * destruction redirection are UNDECODED; chooser internals are only partial.
 * Card text is NOT evidence. The ports have no Graveyard-activation primitive,
 * so this approximation activates the card from the HAND through the existing
 * activateHandSpell path. It stores the card in `held` (Relinquished-style
 * storage) with NO stat copy / reflection / redirection, and requires a free
 * S/T zone as a precondition without occupying it.
 */
const GILFER = 1242;

function monster(id: number, game: Game, tempAtk = 0, faceUp = true): CardInstance {
  return {
    id, owner: game, zone: 'field', position: faceUp ? 'attack' : 'defense',
    faceUp, summoningSick: false, attacked: false, tempAtk,
  };
}
function inHand(id: number, game: Game): CardInstance {
  return { id, owner: game, zone: 'hand', position: 'attack', faceUp: true, summoningSick: false, attacked: false };
}
function inSt(id: number, game: Game): CardInstance {
  return { id, owner: game, zone: 'field', position: 'defense', faceUp: false, summoningSick: false, attacked: false };
}

function scenario() {
  const d = newDuel(Game.Yugi, Game.Kaiba);
  d.phase = 'Main1';
  d.turnPlayer = Game.Yugi;
  d.window = undefined;
  const p1 = d.players.get(Game.Yugi)!;
  const p2 = d.players.get(Game.Kaiba)!;
  p1.hand = [inHand(GILFER, Game.Yugi)];
  p1.field = [monster(9900, Game.Yugi, 1500)];
  p2.hand = [];
  p2.field = [monster(9901, Game.Kaiba, 2000)];
  return { d, p1, p2 };
}

describe('Beast of Gilfer 1242 hand popup', () => {
  it('offers an Activar row for the hand monster when the engine allows it', () => {
    const { d } = scenario();
    const labels = cardActions(d, Game.Yugi, { kind: 'hand', cardId: GILFER }).map((r) => r.label);
    expect(labels).toContain('Activar');
  });
});

describe('Beast of Gilfer 1242 (documented approximation)', () => {
  it('is an Ignition hand effect needing a face-up monster and a free S/T zone', () => {
    const fx = effectTable.find(GILFER);
    expect(fx).not.toBeNull();
    expect(fx!.timing).toBe(EffectTiming.Ignition);
    expect(fx!.ops[0].kind).toBe(OpKind.EquipSelfAsHeldMonster);
    expect(fx!.requirement?.anyFaceUpMonsters).toBe(1);
    expect(fx!.requirement?.ownFreeSpellTrapZones).toBe(1);
  });

  it('becomes a held equip on the strongest face-up monster of either side, with no stat copy', () => {
    const { d, p1, p2 } = scenario();
    const hostAtk = atkOf(p1.field[0]); // printed ATK tie (both 1000 default) → own field first (parity)
    expect(activateHandSpell(d, Game.Yugi, GILFER, 0)).toBe(true);
    expect(p1.hand.some((c) => c.id === GILFER)).toBe(false);
    expect(p1.grave).not.toContain(GILFER); // held, not in the graveyard
    expect(d.held).toHaveLength(1);
    expect(d.held[0].card.id).toBe(GILFER);
    expect(d.held[0].source).toBe(p1.field[0]);
    expect(d.held[0].owner).toBe(Game.Yugi);
    expect(heldMonster(d, p1.field[0])?.id).toBe(GILFER);
    expect(heldMonster(d, p2.field[0])).toBeNull();
    expect(p1.field[0].zone).toBe('field'); // the host is untouched
    expect(atkOf(p1.field[0])).toBe(hostAtk); // NO stat copy
    expect(p1.field[0].equipAtk ?? 0).toBe(0);
    expect(p1.st).toHaveLength(0); // approximation: the free S/T zone is not occupied
  });

  it('refuses the activation with no face-up monster or no free S/T zone, spending nothing', () => {
    const empty = newDuel(Game.Yugi, Game.Kaiba);
    empty.phase = 'Main1';
    const p0 = empty.players.get(Game.Yugi)!;
    p0.hand = [inHand(GILFER, Game.Yugi)];
    p0.field = [];
    p0.grave = [];
    expect(activateHandSpell(empty, Game.Yugi, GILFER)).toBe(false);
    expect(p0.hand.some((c) => c.id === GILFER)).toBe(true);
    expect(empty.held).toHaveLength(0);
    expect(empty.log.some((line) => line.includes('Bestia de Gilfer'))).toBe(false);

    const down = newDuel(Game.Yugi, Game.Kaiba);
    down.phase = 'Main1';
    const q0 = down.players.get(Game.Yugi)!;
    const q1 = down.players.get(Game.Kaiba)!;
    q0.hand = [inHand(GILFER, Game.Yugi)];
    q0.field = [];
    q1.field = [monster(9901, Game.Kaiba, 2000, false)];
    expect(activateHandSpell(down, Game.Yugi, GILFER)).toBe(false);

    const { d, p1 } = scenario();
    for (let i = 0; i < 5; i++) p1.st.push(inSt(9990, Game.Yugi));
    expect(activateHandSpell(d, Game.Yugi, GILFER)).toBe(false);
    expect(p1.hand.some((c) => c.id === GILFER)).toBe(true);
    expect(d.held).toHaveLength(0);
  });

  it('picks the own monster when it is strongest and sends the held card to the activator GY when the host leaves', () => {
    const { d, p1 } = scenario();
    p1.field[0].tempAtk = 3000; // own 3000 > rival 2000
    expect(activateHandSpell(d, Game.Yugi, GILFER)).toBe(true);
    expect(d.held[0].source).toBe(p1.field[0]);
    expect(heldMonster(d, p1.field[0])?.id).toBe(GILFER);
    expect(destroyMonster(d, Game.Yugi, 0)).toBe(true);
    expect(d.held).toHaveLength(0);
    expect(p1.grave).toContain(GILFER);
  });

  it('does not give Relinquished its destruction guard or damage reflection for a Gilfer hold', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1'; // hand activation needs a Main Phase
    d.openingTurn = false;
    d.turnPlayer = Game.Yugi;
    d.window = undefined;
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.hand = [];
    p2.hand = [];
    p2.field = [monster(730, Game.Kaiba)]; // the only face-up monster
    p1.field = [];
    // Activate while only Relinquished is face-up, then summon the attacker.
    const held = inHand(GILFER, Game.Yugi);
    p1.hand.push(held);
    expect(activateHandSpell(d, Game.Yugi, GILFER)).toBe(true);
    expect(d.held[0].source).toBe(p2.field[0]);
    expect(d.held[0].relinquishedStyle).toBe(false);
    p1.field.push(monster(9907, Game.Yugi, 2000)); // catalog base 1000 + 2000 = 3000 ATK
    d.phase = 'Battle';
    expect(attack(d, 9907, 730)).toBe(true);
    expect(p2.field).toHaveLength(0); // the HOST died, not the held card
    expect(p1.field.some((c) => c.id === 9907)).toBe(true);
    expect(p1.lp).toBe(8000); // NO reflection
    expect(p2.lp).toBe(5000);
    expect(p1.grave).toContain(GILFER);
  });

  // PRESERVE: both touched shared paths (hand activation and held storage)
  // still behave exactly as before for the cards that already used them.
  it('preserves Premature Burial hand activation and Relinquished stat copying', () => {
    const revive = newDuel(Game.Yugi, Game.Kaiba);
    revive.phase = 'Main1';
    const r1 = revive.players.get(Game.Yugi)!;
    r1.hand = [inHand(1160, Game.Yugi)];
    r1.grave = [61]; // a real catalog monster (synthetic ids are not isMonsterId)
    r1.field = [];
    expect(activateHandSpell(revive, Game.Yugi, 1160)).toBe(true);
    expect(r1.field.some((c) => c.id === 61)).toBe(true);
    expect(r1.grave).not.toContain(61);

    const rel = newDuel(Game.Yugi, Game.Kaiba);
    rel.phase = 'Main1';
    const a = rel.players.get(Game.Yugi)!;
    const b = rel.players.get(Game.Kaiba)!;
    a.field = [monster(730, Game.Yugi)];
    b.field = [monster(61, Game.Kaiba, 300)];
    expect(atkOf(a.field[0])).toBe(0);
    expect(activateMonsterEffect(rel, Game.Yugi, 730)).toBe(true);
    expect(heldMonster(rel, a.field[0])?.id).toBe(61);
    expect(atkOf(a.field[0])).toBe(1300); // Relinquished still copies stats
  });
});

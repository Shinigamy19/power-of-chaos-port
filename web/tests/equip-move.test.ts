// Card 1074 "Sastre del inconstante" (Kaiba tutorial 4, odd/tasks/battle-phase-parity.md L44).
// EXE row 0x5abed8 -> handler FUN_0055c080 at 0x55c080-0x55c17e, filter
// FUN_00550b10: rebind one own equip from its face-up host to a DIFFERENT
// valid host on either field, then recompute stats. The exact EXE response
// window is undecoded; the ports approximate it as a hand Ignition whose
// chooser uses the shared 1 + side*5 + zone code.
//
// The web's EQUIP_RULES does not contain Axe of Despair 303 (equips.test.ts
// pins findEquip(303) === null), so the 24-rule web port mirrors the +1000
// case with Legendary Sword 300 (+300/+300 on a Warrior). The move behavior,
// not the amount, is what this file covers.
import { describe, it, expect } from 'vitest';
import {
  newDuel, activateHandSpell, equipTargets, targetChoices, atkOf, defOf,
} from '../src/duel';
import { Game } from '../src/catalog';

function handCard(id: number, game: Game) {
  return { id, owner: game, zone: 'hand' as const, position: 'attack' as const, faceUp: true, summoningSick: true, attacked: false };
}

function fieldCard(id: number, game: Game) {
  return { id, owner: game, zone: 'field' as const, position: 'attack' as const, faceUp: true, summoningSick: false, attacked: false };
}

function setup() {
  const d = newDuel(Game.Yugi, Game.Kaiba);
  d.phase = 'Main1';
  const p1 = d.players.get(Game.Yugi)!;
  // Armaill 171 is a Warrior (700/1300) so equip 300 qualifies for both hosts.
  p1.field.push(fieldCard(171, Game.Yugi));
  p1.field.push(fieldCard(171, Game.Yugi));
  p1.hand.push(handCard(300, Game.Yugi));
  p1.hand.push(handCard(1074, Game.Yugi));
  expect(activateHandSpell(d, Game.Yugi, 300, 1)).toBe(true);
  expect(atkOf(p1.field[0])).toBe(1000);
  return { d, p1 };
}

describe('card 1074 Sastre del inconstante (equip move)', () => {
  it('moves the equip bonus from the old host to a different one', () => {
    const { d, p1 } = setup();
    // The current host (code 1) is excluded; only own zone 1 (code 2) remains.
    expect(equipTargets(d, Game.Yugi, 1074)).toEqual([2]);
    expect(targetChoices(d, Game.Yugi, 1074).map((t) => t.choice)).toEqual([2]);
    expect(activateHandSpell(d, Game.Yugi, 1074, 2)).toBe(true);
    expect(atkOf(p1.field[0])).toBe(700);   // old host lost the +300
    expect(defOf(p1.field[0])).toBe(1300);
    expect(atkOf(p1.field[1])).toBe(1000);  // new host gained it
    expect(defOf(p1.field[1])).toBe(1600);
    expect(p1.st[0].boundHost).toBe(p1.field[1]);
    expect(p1.hand.some((c) => c.id === 1074)).toBe(false);
    expect(p1.grave).toContain(1074);
  });

  it('refuses the current host, an empty zone and an out-of-range choice without spending', () => {
    const { d, p1 } = setup();
    const logBefore = d.log.length;
    expect(activateHandSpell(d, Game.Yugi, 1074, 1)).toBe(false); // same host
    expect(activateHandSpell(d, Game.Yugi, 1074, 3)).toBe(false); // empty own zone 2
    expect(activateHandSpell(d, Game.Yugi, 1074, 11)).toBe(false); // out of range
    expect(p1.hand.some((c) => c.id === 1074)).toBe(true);
    expect(p1.st.length).toBe(1);
    expect(d.log.length).toBe(logBefore);
    expect(atkOf(p1.field[0])).toBe(1000);
    expect(atkOf(p1.field[1])).toBe(700);
    expect(p1.st[0].boundHost).toBe(p1.field[0]);
  });

  it('choosing a rival host is legal and moves the equip across sides', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.field.push(fieldCard(171, Game.Yugi));
    p1.hand.push(handCard(300, Game.Yugi));
    p1.hand.push(handCard(1074, Game.Yugi));
    p2.field.push(fieldCard(171, Game.Kaiba));
    expect(activateHandSpell(d, Game.Yugi, 300, 1)).toBe(true);
    expect(equipTargets(d, Game.Yugi, 1074)).toEqual([6]); // 1 + rival side * 5 + zone 0
    expect(activateHandSpell(d, Game.Yugi, 1074, 6)).toBe(true);
    expect(atkOf(p1.field[0])).toBe(700);
    expect(atkOf(p2.field[0])).toBe(1000);
    expect(p1.st[0].boundHost).toBe(p2.field[0]);
  });
});

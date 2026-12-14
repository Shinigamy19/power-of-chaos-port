// D11 (L91): the shared board-wipe family decoded from the live Yugi_Pc.exe.
// Main handler 0x557f60 sweeps side 0..1 x zone 0..4 and destroys every cell
// its filter 0x550660 accepts. The filter needs the cell occupied and FACE-UP
// (byte[+0xa11962] & 2), a legal target per 0x54f910 (a face-up Dragon is
// protected while a face-up Lord of D. 740 is on the field) and not
// spell-immune per 0x54f9f0 (1326 / 1329 while Umi 333 is the active field).
// Every member is a Normal Spell with NO precondition (row "+c" slot is 0).
// Race constants come from the handler jump table at 0x550808 plus the
// sub-chain at 0x55081c. Eternal Rest 655 is the one member whose filter
// branch (0x550760) asks for an attached Equip Card (0x545510 > 0) instead.
import { describe, it, expect } from 'vitest';
import { newDuel, activateHandSpell, type CardInstance } from '../src/duel';
import { effectTable, EffectTiming, OpKind, EffectTarget } from '../src/effects';
import { Game } from '../src/catalog';

const WARRIOR_ELIMINATION = 652;
const ETERNAL_REST = 655;
const LEGENDARY_SWORD = 300;

// Real catalog ids by race (typeCode), so the filter compares real data.
const WARRIOR = 11; // Swamp Battleguard, typeCode 15 (Warrior)
const MACHINE = 411; // Giga-Tech Wolf, typeCode 7 (Machine)
const FACE_DOWN_WARRIOR = 11;

function hand(id: number, owner: Game): CardInstance {
  return { id, owner, zone: 'hand', position: 'attack', faceUp: true, summoningSick: false, attacked: false };
}

function monster(id: number, owner: Game, extra: Partial<CardInstance> = {}): CardInstance {
  return {
    id, owner, zone: 'field', position: 'attack', faceUp: true,
    summoningSick: false, attacked: false, ...extra,
  };
}

function setup() {
  const d = newDuel(Game.Yugi, Game.Kaiba);
  d.phase = 'Main1';
  d.turnPlayer = Game.Yugi;
  const me = d.players.get(Game.Yugi)!;
  const opp = d.players.get(Game.Kaiba)!;
  return { d, me, opp };
}

describe('board-wipe family effect table', () => {
  it('registers the race wipes as Ignition ops against BOTH fields', () => {
    const cases: Array<[number, number]> = [
      [652, 15], [659, 7], [661, 10], [662, 6], [663, 8], [1036, 18], [1037, 3],
    ];
    for (const [id, race] of cases) {
      const fx = effectTable.find(id);
      expect(fx, `card ${id}`).not.toBeNull();
      expect(fx!.timing).toBe(EffectTiming.Ignition);
      expect(fx!.ops[0].kind).toBe(OpKind.DestroyAllFaceUpOfRace);
      expect(fx!.ops[0].param).toBe(race);
      expect(fx!.ops[0].target).toBe(EffectTarget.Both);
    }
  });

  it('registers Eternal Rest as the equip-only variant', () => {
    const fx = effectTable.find(ETERNAL_REST)!;
    expect(fx.timing).toBe(EffectTiming.Ignition);
    expect(fx.ops[0].kind).toBe(OpKind.DestroyAllEquippedMonsters);
    expect(fx.ops[0].target).toBe(EffectTarget.Both);
  });
});

describe('card 652 Warrior Elimination', () => {
  it('destroys face-up Warriors on BOTH fields and spares other races', () => {
    const { d, me, opp } = setup();
    me.hand.push(hand(WARRIOR_ELIMINATION, Game.Yugi));
    me.field.push(monster(WARRIOR, Game.Yugi));   // own Warrior: dies
    me.field.push(monster(MACHINE, Game.Yugi));   // own Machine: spared
    opp.field.push(monster(WARRIOR, Game.Kaiba)); // rival Warrior: dies
    expect(activateHandSpell(d, Game.Yugi, WARRIOR_ELIMINATION)).toBe(true);
    expect(me.field.map((c) => c.id)).toEqual([MACHINE]);
    expect(opp.field.map((c) => c.id)).toEqual([]);
    expect(me.grave).toContain(WARRIOR);
    expect(opp.grave).toContain(WARRIOR);
  });

  it('is playable with no legal target and never touches a face-down monster', () => {
    const { d, me } = setup();
    me.hand.push(hand(WARRIOR_ELIMINATION, Game.Yugi));
    me.field.push(monster(FACE_DOWN_WARRIOR, Game.Yugi, { faceUp: false, position: 'defense' }));
    expect(activateHandSpell(d, Game.Yugi, WARRIOR_ELIMINATION)).toBe(true);
    expect(me.field.map((c) => `${c.id}:${c.faceUp}`)).toEqual([`${FACE_DOWN_WARRIOR}:false`]);
  });
});

describe('card 655 Eternal Rest', () => {
  it('destroys only the monster that carries an Equip Card', () => {
    const { d, me } = setup();
    me.hand.push(hand(ETERNAL_REST, Game.Yugi));
    const equippedHost = monster(WARRIOR, Game.Yugi);
    const bare = monster(MACHINE, Game.Yugi);
    me.field.push(equippedHost, bare);
    const equip = hand(LEGENDARY_SWORD, Game.Yugi);
    equip.zone = 'field'; // S/T row cards use zone 'field' (see setSpellTrap)
    equip.boundHost = equippedHost; // bind_kind == 2
    me.st.push(equip);
    expect(activateHandSpell(d, Game.Yugi, ETERNAL_REST)).toBe(true);
    expect(me.field.map((c) => c.id)).toEqual([MACHINE]);
    expect(me.grave).toContain(WARRIOR);
    expect(me.st).toHaveLength(0); // the equip left with its host
  });

  it('is a no-op when nobody has an equip attached', () => {
    const { d, me, opp } = setup();
    me.hand.push(hand(ETERNAL_REST, Game.Yugi));
    me.field.push(monster(WARRIOR, Game.Yugi));
    opp.field.push(monster(WARRIOR, Game.Kaiba));
    expect(activateHandSpell(d, Game.Yugi, ETERNAL_REST)).toBe(true);
    expect(me.field).toHaveLength(1);
    expect(opp.field).toHaveLength(1);
  });
});

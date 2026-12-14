// D11 (L101): Paralyzing Potion 1047 / Mask of the Accursed 1419 /
// Ekibyo Drakmord 1548 stop their host from attacking. The original checks
// them inside FUN_00571810, right next to the Spellbinding Circle and Shadow
// Spell binds:
//   0x545620(side, zone, 0x58b) -> Mask of the Accursed 1419, any host
//   0x545730(side, zone, 0x60c) -> Ekibyo Drakmord 1548, any host
//   0x545730(side, zone, 0x417) -> Paralyzing Potion 1047, refused only when
//                                   the host race != 7 (Machine)
import { describe, it, expect } from 'vitest';
import {
  newDuel, activateHandSpell, equipTargets, attack, findEquip,
  type CardInstance,
} from '../src/duel';
import { Game } from '../src/catalog';

const PARALYZING_POTION = 1047;
const MASK_OF_THE_ACCURSED = 1419;
const EKIBYO_DRAKMOD = 1548;

function fieldCard(id: number, game: Game): CardInstance {
  return { id, owner: game, zone: 'field', position: 'attack', faceUp: true, summoningSick: false, attacked: false };
}

function handCard(id: number, game: Game): CardInstance {
  return { id, owner: game, zone: 'hand', position: 'attack', faceUp: true, summoningSick: true, attacked: false };
}

function setup() {
  const d = newDuel(Game.Yugi, Game.Kaiba);
  d.phase = 'Main1';
  d.turnPlayer = Game.Yugi;
  d.openingTurn = false;
  const me = d.players.get(Game.Yugi)!;
  const opp = d.players.get(Game.Kaiba)!;
  return { d, me, opp };
}

describe('attack-lock equips (D11 L101)', () => {
  it('are registered as equips that change no stats', () => {
    for (const id of [PARALYZING_POTION, MASK_OF_THE_ACCURSED, EKIBYO_DRAKMOD]) {
      const rule = findEquip(id);
      expect(rule).not.toBeNull();
      expect(rule!.atk).toBe(0);
      expect(rule!.def).toBe(0);
    }
    expect(findEquip(PARALYZING_POTION)!.excludeRace).toBe(7); // non-Machine
    expect(findEquip(MASK_OF_THE_ACCURSED)!.excludeRace).toBeUndefined();
    expect(findEquip(EKIBYO_DRAKMOD)!.excludeRace).toBeUndefined();
  });

  it.each([PARALYZING_POTION, MASK_OF_THE_ACCURSED, EKIBYO_DRAKMOD])(
    'equip %i stops its host from attacking',
    (equipId) => {
      const { d, me } = setup();
      // Armaill 171: Warrior (non-Machine) 700/1300
      me.field.push(fieldCard(171, Game.Yugi));
      me.hand.push(handCard(equipId, Game.Yugi));
      expect(activateHandSpell(d, Game.Yugi, equipId, 1)).toBe(true);
      expect(me.st).toHaveLength(1);
      expect(me.st[0].boundHost).toBe(me.field[0]);

      d.phase = 'Battle';
      expect(attack(d, 171)).toBe(false);
      // The lock is the equip's, not the monster's.
      expect(me.field[0].attackLocked).toBeFalsy();
      expect(me.field[0].circleLocked).toBeFalsy();
      expect(me.field[0].shadowLocked).toBeFalsy();
    });

  it('control: the same host attacks with no equip bound', () => {
    const { d, me } = setup();
    me.field.push(fieldCard(171, Game.Yugi));
    d.phase = 'Battle';
    expect(attack(d, 171)).toBe(true);
  });

  it('Paralyzing Potion 1047 is refused on a Machine host', () => {
    const { d, me } = setup();
    // Jinzo 751: Machine (typeCode 7), so the 0x54fffb filter rejects it.
    const jinzo = fieldCard(751, Game.Yugi);
    me.field.push(jinzo);
    expect(equipTargets(d, Game.Yugi, PARALYZING_POTION)).toEqual([]);
    me.hand.push(handCard(PARALYZING_POTION, Game.Yugi));
    expect(activateHandSpell(d, Game.Yugi, PARALYZING_POTION, 1)).toBe(false);
    expect(me.st).toHaveLength(0);
    expect(me.hand.some((c) => c.id === PARALYZING_POTION)).toBe(true);

    d.phase = 'Battle';
    expect(attack(d, 751)).toBe(true); // unlocked, the equip never bound
  });
});

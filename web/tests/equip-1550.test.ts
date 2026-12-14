// D11 (L100): Dragonic Attack 1550. The original's FUN_00546e57 requires a
// Warrior host (type code 0xf), rewrites the host race to Dragon
// (`and word[host+2], 0xffe1; or 1`) and adds 500 to BOTH ATK and DEF.
// The race rewrite is modelled as raceOverride, read by every race gate via
// raceOf() — exactly like the original's in-place record rewrite.
import { describe, it, expect } from 'vitest';
import {
  newDuel, activateHandSpell, equipTargets, atkOf, defOf, raceOf, findEquip,
  type CardInstance,
} from '../src/duel';
import { Game } from '../src/catalog';

const DRAGONIC_ATTACK = 1550;
const DRAGON_TREASURE = 314; // Dragon-only equip (+300/+300)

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
  return { d, me };
}

describe('card 1550 Dragonic Attack (D11 L100)', () => {
  it('is registered as a Warrior-only +500/+500 equip', () => {
    const rule = findEquip(DRAGONIC_ATTACK);
    expect(rule).not.toBeNull();
    expect(rule!.race).toBe(15); // Warrior
    expect(rule!.atk).toBe(500);
    expect(rule!.def).toBe(500);
  });

  it('adds +500/+500 and treats the Warrior host as Dragon', () => {
    const { d, me } = setup();
    // Armaill 171: Warrior 700/1300
    const warrior = fieldCard(171, Game.Yugi);
    me.field.push(warrior);
    expect(atkOf(warrior)).toBe(700);
    expect(defOf(warrior)).toBe(1300);
    // Dragon Treasure 314 is Dragon-only: a printed Warrior does not qualify.
    expect(equipTargets(d, Game.Yugi, DRAGON_TREASURE)).toEqual([]);
    expect(equipTargets(d, Game.Yugi, DRAGONIC_ATTACK)).toEqual([1]); // zone 0

    me.hand.push(handCard(DRAGONIC_ATTACK, Game.Yugi));
    expect(activateHandSpell(d, Game.Yugi, DRAGONIC_ATTACK, 1)).toBe(true);
    expect(atkOf(warrior)).toBe(1200); // +500
    expect(defOf(warrior)).toBe(1800); // +500
    // The host is now TREATED AS Dragon.
    expect(raceOf(warrior)).toBe(1);
    expect(warrior.raceOverride).toBe(1);
    expect(equipTargets(d, Game.Yugi, DRAGON_TREASURE)).toEqual([1]);
  });

  it('is refused on a non-Warrior host and changes nothing', () => {
    const { d, me } = setup();
    // Harpie Lady 61: Winged-Beast 1300/1400 (not a Warrior)
    const harpie = fieldCard(61, Game.Yugi);
    me.field.push(harpie);
    expect(equipTargets(d, Game.Yugi, DRAGONIC_ATTACK)).toEqual([]);
    me.hand.push(handCard(DRAGONIC_ATTACK, Game.Yugi));
    expect(activateHandSpell(d, Game.Yugi, DRAGONIC_ATTACK, 1)).toBe(false);
    expect(atkOf(harpie)).toBe(1300);
    expect(defOf(harpie)).toBe(1400);
    expect(raceOf(harpie)).toBe(16); // Winged-Beast, untouched
    expect(harpie.raceOverride).toBeUndefined();
  });
});

// D11 (L96): Shadow Spell 1244. A Continuous Trap that BINDS to a face-up
// rival monster on activation (0x545620(side, zone, 0x4dc)): the bound monster
// cannot attack (FUN_00544100) and is 700 weaker (0x546a83). The lock uses
// shadowLocked (not the monster-sourced attackLocked) and does NOT block
// position changes like Spellbinding Circle's circleLocked does.
import { describe, it, expect } from 'vitest';
import {
  newDuel, activateContinuousTrap, activateHandSpell, attack,
  continuousKind, isContinuousTrap, atkOf, defOf, type CardInstance,
} from '../src/duel';
import { Game } from '../src/catalog';

const SHADOW_SPELL = 1244;
const DARK_HOLE = 335;
const STRONG = 11; // Swamp Battleguard 1800/1500 (the auto-target: highest ATK)
const WEAK = 2;    // Hitotsu-Me Giant 1200/1000

function fieldCard(id: number, game: Game): CardInstance {
  return { id, owner: game, zone: 'field', position: 'attack', faceUp: true, summoningSick: false, attacked: false };
}

function stSetCard(id: number, game: Game): CardInstance {
  return { id, owner: game, zone: 'field', position: 'defense', faceUp: false, summoningSick: false, attacked: false, setThisTurn: false };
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

describe('card 1244 Shadow Spell (D11 L96)', () => {
  it('is registered as a continuous trap', () => {
    expect(continuousKind(SHADOW_SPELL)).toBe('ShadowSpell');
    expect(isContinuousTrap(SHADOW_SPELL)).toBe(true);
  });

  it('binds the strongest rival monster: -700 ATK/DEF and it cannot attack', () => {
    const { d, me, opp } = setup();
    me.st.push(stSetCard(SHADOW_SPELL, Game.Yugi));
    const strong = fieldCard(STRONG, Game.Kaiba);
    const weak = fieldCard(WEAK, Game.Kaiba);
    opp.field.push(strong, weak);
    const atk0 = atkOf(strong);
    const def0 = defOf(strong);
    expect(activateContinuousTrap(d, Game.Yugi, SHADOW_SPELL)).toBe(true);
    // Bound to the strongest monster only.
    expect(strong.shadowLocked).toBe(true);
    expect(weak.shadowLocked).toBeFalsy();
    expect(strong.circleLocked).toBeFalsy(); // position change still allowed
    expect(atkOf(strong)).toBe(atk0 - 700);
    expect(defOf(strong)).toBe(def0 - 700);
    expect(me.st[0].faceUp).toBe(true);
    expect(me.st[0].shadowBound).toBe(strong);
    // The bound monster cannot attack; the unbound one can (direct attack).
    d.turnPlayer = Game.Kaiba;
    d.phase = 'Battle';
    expect(attack(d, STRONG)).toBe(false);
    expect(attack(d, WEAK)).toBe(true);
  });

  it('is refused with no face-up rival monster', () => {
    const { d, me } = setup();
    me.st.push(stSetCard(SHADOW_SPELL, Game.Yugi));
    expect(activateContinuousTrap(d, Game.Yugi, SHADOW_SPELL)).toBe(false);
    expect(me.st[0].faceUp).toBe(false);
  });

  it('goes to the graveyard when the bound monster leaves the field', () => {
    const { d, me, opp } = setup();
    me.st.push(stSetCard(SHADOW_SPELL, Game.Yugi));
    const strong = fieldCard(STRONG, Game.Kaiba);
    opp.field.push(strong);
    me.hand.push(handCard(DARK_HOLE, Game.Yugi));
    expect(activateContinuousTrap(d, Game.Yugi, SHADOW_SPELL)).toBe(true);
    expect(activateHandSpell(d, Game.Yugi, DARK_HOLE)).toBe(true);
    expect(opp.field).toHaveLength(0);
    expect(me.st).toHaveLength(0);        // Shadow Spell followed its target
    expect(me.grave).toContain(SHADOW_SPELL);
  });
});

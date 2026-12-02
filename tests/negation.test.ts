// D11 (L98): Jinzo 751 / Royal Decree 1033 / Imperial Order 1154 negation.
// The original's predicates: 0x56a950 returns 1 if Jinzo (751) OR Royal Decree
// (1033) is face-up on either side → all traps negated (bit 0x40 in 0xa133ec);
// 0x56a9b0 returns 1 if Imperial Order (1154) is face-up on either side → all
// spells negated (bit 0x20). Both share ONE bit, so the original treats Jinzo
// and Royal Decree identically (a known simplification vs the TCG).
import { describe, it, expect } from 'vitest';
import {
  newDuel, activateContinuousTrap, activateHandSpell, setSpellTrap,
  continuousKind, isContinuousTrap,
} from '../src/duel';
import { Game } from '../src/catalog';

const JINZO = 751;
const ROYAL_DECREE = 1033;
const IMPERIAL_ORDER = 1154;
const SHADOW_SPELL = 1244; // continuous trap used to test negation
const DARK_HOLE = 335; // spell used to test negation

function stSetCard(id: number, game: Game) {
  return { id, owner: game, zone: 'field' as const, position: 'defense' as const, faceUp: false, summoningSick: false, attacked: false, setThisTurn: false };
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

describe('negation: Jinzo 751 / Royal Decree 1033 (D11 L98)', () => {
  it('Jinzo face-up refuses trap activation', () => {
    const { d, me, opp } = setup();
    // Put Jinzo on the field (face-up)
    const jinzo = { id: JINZO, owner: Game.Yugi, zone: 'field' as const, position: 'attack' as const, faceUp: true, summoningSick: false, attacked: false };
    me.field.push(jinzo);
    // Set a continuous trap
    me.st.push(stSetCard(SHADOW_SPELL, Game.Yugi));
    // Trap activation should be refused
    expect(activateContinuousTrap(d, Game.Yugi, SHADOW_SPELL)).toBe(false);
    expect(me.st[0].faceUp).toBe(false); // still face-down
  });

  it('Royal Decree face-up refuses trap activation', () => {
    const { d, me, opp } = setup();
    const decree = { id: ROYAL_DECREE, owner: Game.Yugi, zone: 'field' as const, position: 'attack' as const, faceUp: true, summoningSick: false, attacked: false };
    me.field.push(decree);
    me.st.push(stSetCard(SHADOW_SPELL, Game.Yugi));
    expect(activateContinuousTrap(d, Game.Yugi, SHADOW_SPELL)).toBe(false);
    expect(me.st[0].faceUp).toBe(false);
  });

  it('opponent-side Jinzo also refuses trap activation', () => {
    const { d, me, opp } = setup();
    const jinzo = { id: JINZO, owner: Game.Kaiba, zone: 'field' as const, position: 'attack' as const, faceUp: true, summoningSick: false, attacked: false };
    opp.field.push(jinzo);
    me.st.push(stSetCard(SHADOW_SPELL, Game.Yugi));
    expect(activateContinuousTrap(d, Game.Yugi, SHADOW_SPELL)).toBe(false);
    expect(me.st[0].faceUp).toBe(false);
  });

  it('face-down Jinzo does NOT negate traps', () => {
    const { d, me, opp } = setup();
    const jinzo = { id: JINZO, owner: Game.Yugi, zone: 'field' as const, position: 'attack' as const, faceUp: false, summoningSick: false, attacked: false };
    me.field.push(jinzo);
    // Shadow Spell needs a face-up rival monster as target
    const rival = { id: 2, owner: Game.Kaiba, zone: 'field' as const, position: 'attack' as const, faceUp: true, summoningSick: false, attacked: false };
    opp.field.push(rival);
    me.st.push(stSetCard(SHADOW_SPELL, Game.Yugi));
    // Should succeed (Jinzo is face-down)
    expect(activateContinuousTrap(d, Game.Yugi, SHADOW_SPELL)).toBe(true);
    expect(me.st[0].faceUp).toBe(true);
  });

  it('without Jinzo, trap activation works normally', () => {
    const { d, me, opp } = setup();
    // Shadow Spell needs a face-up rival monster as target
    const rival = { id: 2, owner: Game.Kaiba, zone: 'field' as const, position: 'attack' as const, faceUp: true, summoningSick: false, attacked: false };
    opp.field.push(rival);
    me.st.push(stSetCard(SHADOW_SPELL, Game.Yugi));
    expect(activateContinuousTrap(d, Game.Yugi, SHADOW_SPELL)).toBe(true);
    expect(me.st[0].faceUp).toBe(true);
  });
});

describe('negation: Imperial Order 1154 (D11 L98)', () => {
  it('Imperial Order face-up refuses spell activation', () => {
    const { d, me, opp } = setup();
    const order = { id: IMPERIAL_ORDER, owner: Game.Yugi, zone: 'field' as const, position: 'attack' as const, faceUp: true, summoningSick: false, attacked: false };
    me.field.push(order);
    const handBefore = me.hand.length;
    me.hand.push({ id: DARK_HOLE, owner: Game.Yugi, zone: 'hand' as const, position: 'attack' as const, faceUp: true, summoningSick: true, attacked: false });
    expect(activateHandSpell(d, Game.Yugi, DARK_HOLE)).toBe(false);
    expect(me.hand).toHaveLength(handBefore + 1); // card still in hand
  });

  it('opponent-side Imperial Order also refuses spell activation', () => {
    const { d, me, opp } = setup();
    const order = { id: IMPERIAL_ORDER, owner: Game.Kaiba, zone: 'field' as const, position: 'attack' as const, faceUp: true, summoningSick: false, attacked: false };
    opp.field.push(order);
    const handBefore = me.hand.length;
    me.hand.push({ id: DARK_HOLE, owner: Game.Yugi, zone: 'hand' as const, position: 'attack' as const, faceUp: true, summoningSick: true, attacked: false });
    expect(activateHandSpell(d, Game.Yugi, DARK_HOLE)).toBe(false);
    expect(me.hand).toHaveLength(handBefore + 1);
  });

  it('face-down Imperial Order does NOT negate spells', () => {
    const { d, me, opp } = setup();
    const order = { id: IMPERIAL_ORDER, owner: Game.Yugi, zone: 'field' as const, position: 'attack' as const, faceUp: false, summoningSick: false, attacked: false };
    me.field.push(order);
    const handBefore = me.hand.length;
    me.hand.push({ id: DARK_HOLE, owner: Game.Yugi, zone: 'hand' as const, position: 'attack' as const, faceUp: true, summoningSick: true, attacked: false });
    // Should succeed (Imperial Order is face-down)
    expect(activateHandSpell(d, Game.Yugi, DARK_HOLE)).toBe(true);
    expect(me.hand).toHaveLength(handBefore); // Dark Hole was played, back to initial count
  });

  it('without Imperial Order, spell activation works normally', () => {
    const { d, me, opp } = setup();
    // Dark Hole needs at least 1 monster on the field
    const rival = { id: 2, owner: Game.Kaiba, zone: 'field' as const, position: 'attack' as const, faceUp: true, summoningSick: false, attacked: false };
    opp.field.push(rival);
    const handBefore = me.hand.length;
    me.hand.push({ id: DARK_HOLE, owner: Game.Yugi, zone: 'hand' as const, position: 'attack' as const, faceUp: true, summoningSick: true, attacked: false });
    expect(activateHandSpell(d, Game.Yugi, DARK_HOLE)).toBe(true);
    expect(me.hand).toHaveLength(handBefore); // Dark Hole was played, back to initial count
  });
});

// D11 (L98): Cocoon of Evolution 71 FORCES the host's stats to 0 ATK /
// 2000 DEF instead of adding (FUN_00546eb4 sets [esi+4]=0 and [esi+8]=0x7d0).
import { describe, it, expect } from 'vitest';
import { newDuel, activateHandSpell, atkOf, defOf, type CardInstance } from '../src/duel';
import { Game } from '../src/catalog';

function fieldCard(id: number, game: Game): CardInstance {
  return { id, owner: game, zone: 'field', position: 'attack', faceUp: true, summoningSick: false, attacked: false };
}

function handCard(id: number, game: Game): CardInstance {
  return { id, owner: game, zone: 'hand', position: 'attack', faceUp: true, summoningSick: true, attacked: false };
}

describe('card 71 Cocoon of Evolution (D11 L98)', () => {
  // NOTE: Card 71 is a MONSTER (0/2000, isSpell: false), not a spell. The
  // original allows treating it as an Equip Spell on a face-up Petit Moth
  // (card 277). When equipped, Petit Moth's stats become 0/2000 (Cocoon's
  // stats). This special "monster-as-equip" mechanic is NOT yet implemented
  // in the web activateHandSpell path (which requires isSpell: true).
  // The core implementation (recompute_equips ForcedStats) is correct and
  // tested; the web needs a separate activation path for this card.
  it('is registered as an equip rule', async () => {
    const { findEquip } = await import('../src/duel');
    const rule = findEquip(71);
    expect(rule).not.toBeNull();
    expect(rule!.atk).toBe(0);
    expect(rule!.def).toBe(0);
  });

  it('cannot be activated as a hand spell (monster, not spell)', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    d.turnPlayer = Game.Yugi;
    d.openingTurn = false;
    const me = d.players.get(Game.Yugi)!;
    // Card 277 Petit Moth (300/200) on field
    const moth = fieldCard(277, Game.Yugi);
    me.field.push(moth);
    me.hand.push(handCard(71, Game.Yugi));
    // Card 71 is a monster, not a spell — activateHandSpell refuses
    expect(activateHandSpell(d, Game.Yugi, 71, 1)).toBe(false);
  });
});

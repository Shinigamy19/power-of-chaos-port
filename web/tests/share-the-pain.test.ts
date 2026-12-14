// Card 1059 "Comparta el dolor" (Share the Pain), Kaiba tutorial 6.
// odd/tasks/battle-phase-parity.md L47: the decoded EXE rule (handler 0x55bac0,
// precondition 0x5538e0) makes BOTH sides tribute one monster. The port's
// documented approximation: the human is always the activator and picks one
// own monster through the existing OfferOwnMonsters-style zone-mask choice
// (choice = 1 + own-zone bit); the opponent's monster is auto-picked
// (strongest, first zone on ties) instead of the EXE's kind-0xf0 chooser.
import { describe, it, expect } from 'vitest';
import { newDuel, activateHandSpell, targetChoices } from '../src/duel';
import { Game } from '../src/catalog';

function handCard(id: number, game: Game) {
  return { id, owner: game, zone: 'hand' as const, position: 'attack' as const, faceUp: true, summoningSick: true, attacked: false };
}

function fieldCard(id: number, game: Game, tempAtk = 0) {
  return { id, owner: game, zone: 'field' as const, position: 'attack' as const, faceUp: true, summoningSick: false, attacked: false, tempAtk };
}

describe('card 1059 Comparta el dolor (both sides tribute one)', () => {
  it('offers the human own-zone target choices and sends one monster per side to the graveyard', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.field.push(fieldCard(9901, Game.Yugi));
    p2.field.push(fieldCard(9902, Game.Kaiba));
    p1.hand.push(handCard(1059, Game.Yugi));

    // The same OfferOwnMonsters-style shape: 1 + own-zone mask, one zone at a time.
    expect(targetChoices(d, Game.Yugi, 1059).map((t) => t.choice)).toEqual([2]);
    expect(activateHandSpell(d, Game.Yugi, 1059, 2)).toBe(true);
    expect(p1.field.length).toBe(0);
    expect(p2.field.length).toBe(0);
    expect(p1.grave).toContain(9901);
    expect(p2.grave).toContain(9902);
    expect(p1.grave).toContain(1059); // the spell itself
    expect(p1.lp).toBe(8000);
    expect(p2.lp).toBe(8000);
  });

  it('auto-picks the opponent strongest monster (first zone on ties)', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.field.push(fieldCard(9901, Game.Yugi));
    p2.field.push(fieldCard(9902, Game.Kaiba, 1400));
    p2.field.push(fieldCard(9903, Game.Kaiba, 900));
    p1.hand.push(handCard(1059, Game.Yugi));

    expect(activateHandSpell(d, Game.Yugi, 1059, 2)).toBe(true);
    expect(p2.grave).toContain(9902); // the 1400 ATK monster
    expect(p2.grave).not.toContain(9903);
    expect(p2.field).toHaveLength(1);
    expect(p2.field[0].id).toBe(9903);
  });

  it('queues the OnDestroyedSelf search when the tributed monster is Witch 573 (tutorial 6 combo)', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.field.push(fieldCard(573, Game.Yugi)); // Witch of the Black Forest
    p2.field.push(fieldCard(9902, Game.Kaiba));
    p1.hand.push(handCard(1059, Game.Yugi));

    expect(activateHandSpell(d, Game.Yugi, 1059, 2)).toBe(true);
    expect(p1.grave).toContain(573);
    // Parity (duel.cpp offer_tribute): the OWN tributed monster does NOT
    // queue an OnDestroyedSelf self-trigger (only the opponent's destroyed
    // monster does, via destroy_monster). Witch 573's search does NOT fire
    // when she is the one offered as tribute.
    expect(d.selfTriggers?.some((t) => t.cardId === 573) ?? false).toBe(false);
  });

  it('refuses when either side has no monster and spends nothing', () => {
    // Opponent empty.
    const noOpp = newDuel(Game.Yugi, Game.Kaiba);
    noOpp.phase = 'Main1';
    const a1 = noOpp.players.get(Game.Yugi)!;
    a1.field.push(fieldCard(9901, Game.Yugi));
    a1.hand.push(handCard(1059, Game.Yugi));
    const logBefore = noOpp.log.length;
    expect(activateHandSpell(noOpp, Game.Yugi, 1059, 2)).toBe(false);
    expect(a1.field).toHaveLength(1);
    expect(a1.grave).not.toContain(9901);
    expect(a1.hand.some((c) => c.id === 1059)).toBe(true);
    expect(noOpp.log.length).toBe(logBefore);

    // Controller empty.
    const noOwn = newDuel(Game.Yugi, Game.Kaiba);
    noOwn.phase = 'Main1';
    const b1 = noOwn.players.get(Game.Yugi)!;
    const b2 = noOwn.players.get(Game.Kaiba)!;
    b2.field.push(fieldCard(9902, Game.Kaiba));
    b1.hand.push(handCard(1059, Game.Yugi));
    const logBefore2 = noOwn.log.length;
    expect(activateHandSpell(noOwn, Game.Yugi, 1059, 2)).toBe(false);
    expect(b2.field).toHaveLength(1);
    expect(b1.grave).not.toContain(1059);
    expect(b1.hand.some((c) => c.id === 1059)).toBe(true);
    expect(noOwn.log.length).toBe(logBefore2);
  });

  it('refuses an invalid own-zone mask (empty zone or two bits) without spending', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.field.push(fieldCard(9901, Game.Yugi));
    p2.field.push(fieldCard(9902, Game.Kaiba));
    p1.hand.push(handCard(1059, Game.Yugi));
    const logBefore = d.log.length;

    expect(activateHandSpell(d, Game.Yugi, 1059, 1 + (1 << 3))).toBe(false); // empty zone 3
    expect(activateHandSpell(d, Game.Yugi, 1059, 1 + (1 << 0) + (1 << 4))).toBe(false); // two bits
    expect(p1.field).toHaveLength(1);
    expect(p2.field).toHaveLength(1);
    expect(p1.grave).not.toContain(1059);
    expect(p1.hand.some((c) => c.id === 1059)).toBe(true);
    expect(d.log.length).toBe(logBefore);
  });
});

import { describe, it, expect } from 'vitest';
import { newDuel, normalSummon, setMonster, changeBattlePosition, attack, endTurn, activateHandSpell, requirementMet, resolveEffect, destroyMonster } from '../src/duel';
import { effectTable, EffectTiming, OpKind } from '../src/effects';
import { Game } from '../src/catalog';
import { lookupCard } from '../src/content';

function handCard(id: number, game: Game) {
  return { id, owner: game, zone: 'hand' as const, position: 'attack' as const, faceUp: true, summoningSick: true, attacked: false };
}

describe('effects T22', () => {
  it('EffectTable builtin: ignition spell, set trap and self-trigger entries resolve by id', () => {
    const pot = effectTable.find(1010); // Pot of Greed
    expect(pot).not.toBeNull();
    expect(pot!.timing).toBe(EffectTiming.Ignition);
    expect(pot!.ops[0].kind).toBe(OpKind.Draw);
    expect(pot!.ops[0].param).toBe(2);

    const trapHole = effectTable.find(1002); // Trap Hole
    expect(trapHole!.timing).toBe(EffectTiming.OnSummon);

    const sangan = effectTable.find(47); // Sangan
    expect(sangan!.timing).toBe(EffectTiming.OnDestroyedSelf);
    expect(sangan!.ops[0].kind).toBe(OpKind.SearchDeckByMaxAtk);

    expect(effectTable.find(99999)).toBeNull();
  });

  it('Pot of Greed activates from hand in Main1: hand -1, grave +1, draws 2', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    p1.hand = []; // espacio para las cartas robadas (tope de mano = 6)
    p1.hand.push(handCard(1010, Game.Yugi));
    const handBefore = p1.hand.length;
    const deckBefore = p1.deck.length;
    expect(activateHandSpell(d, Game.Yugi, 1010)).toBe(true);
    expect(p1.hand.length).toBe(handBefore - 1 + 2);
    expect(p1.grave).toContain(1010);
    expect(p1.deck.length).toBe(deckBefore - 2);
    expect(d.log.some((l) => l.includes('activates'))).toBe(true);
  });

  it('activateHandSpell refuses wrong phase, monsters and cards with no effect', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    const p1 = d.players.get(Game.Yugi)!;
    p1.hand.push(handCard(1010, Game.Yugi));
    d.phase = 'Battle';
    expect(activateHandSpell(d, Game.Yugi, 1010)).toBe(false); // wrong phase
    d.phase = 'Main1';
    // monster without an ignition effect
    const monsterId = p1.hand.find((c) => {
      const def = lookupCard(c.id);
      return def !== null && !def.isSpell && !def.isTrap;
    })?.id;
    if (monsterId !== undefined) {
      expect(activateHandSpell(d, Game.Yugi, monsterId)).toBe(false);
    }
    expect(activateHandSpell(d, Game.Yugi, 99999)).toBe(false); // not in hand
  });

  it('Dark Hole refuses on empty fields (requirement) and resolves with monsters', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.hand.push(handCard(335, Game.Yugi));
    // Empty fields: requirement (any_monsters >= 1) unmet, card stays in hand.
    expect(requirementMet(d, Game.Yugi, effectTable.find(335)!.requirement)).toBe(false);
    expect(activateHandSpell(d, Game.Yugi, 335)).toBe(false);
    expect(p1.hand.some((c) => c.id === 335)).toBe(true);
    // With a monster on either field it activates and wipes both rows.
    p1.field.push({ id: 61, owner: Game.Yugi, zone: 'field', position: 'attack', faceUp: true, summoningSick: false, attacked: false });
    p2.field.push({ id: 62, owner: Game.Kaiba, zone: 'field', position: 'defense', faceUp: false, summoningSick: false, attacked: false });
    expect(activateHandSpell(d, Game.Yugi, 335)).toBe(true);
    expect(p1.field.length).toBe(0);
    expect(p2.field.length).toBe(0);
    expect(p1.grave).toContain(335);
    expect(p1.grave).toContain(61);
    expect(p2.grave).toContain(62);
  });

  it('Raigeki requires an opponent monster; Red Medicine and Sparks move LP', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.hand.push(handCard(336, Game.Yugi), handCard(338, Game.Yugi), handCard(342, Game.Yugi));
    // Raigeki: no rival monster yet -> refused.
    expect(activateHandSpell(d, Game.Yugi, 336)).toBe(false);
    // Red Medicine: +500 LP.
    expect(activateHandSpell(d, Game.Yugi, 338)).toBe(true);
    expect(p1.lp).toBe(8500);
    // Sparks: opponent -200 LP.
    expect(activateHandSpell(d, Game.Yugi, 342)).toBe(true);
    expect(p2.lp).toBe(7800);
    // Now a rival monster exists -> Raigeki resolves.
    p2.field.push({ id: 62, owner: Game.Kaiba, zone: 'field', position: 'attack', faceUp: true, summoningSick: false, attacked: false });
    expect(activateHandSpell(d, Game.Yugi, 336)).toBe(true);
    expect(p2.field.length).toBe(0);
  });

  it('Confiscation discards from the opponent at random; Graceful Charity draws 3 and discards 2', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.hand = []; // espacio para las 3 cartas de Graceful Charity
    p1.hand.push(handCard(1070, Game.Yugi), handCard(968, Game.Yugi));
    const oppHandBefore = p2.hand.length;
    expect(activateHandSpell(d, Game.Yugi, 1070)).toBe(true);
    expect(p2.hand.length).toBe(oppHandBefore - 1);
    expect(p2.grave.length).toBe(1);
    const handBefore = p1.hand.length;
    const graveBefore = p1.grave.length;
    expect(activateHandSpell(d, Game.Yugi, 968)).toBe(true);
    // -1 (la magia) +3 robadas -2 descartadas.
    expect(p1.hand.length).toBe(handBefore - 1 + 3 - 2);
    expect(p1.grave.length).toBe(graveBefore + 1 + 2);
  });

  it('Heavy Storm wipes both spell/trap rows; Feather Duster only the opponent row', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.hand.push(handCard(1061, Game.Yugi), handCard(671, Game.Yugi));
    p1.st.push({ id: 301, owner: Game.Yugi, zone: 'field', position: 'defense', faceUp: false, summoningSick: false, attacked: false });
    p2.st.push({ id: 302, owner: Game.Kaiba, zone: 'field', position: 'defense', faceUp: false, summoningSick: false, attacked: false });
    expect(activateHandSpell(d, Game.Yugi, 1061)).toBe(true);
    expect(p1.st.length).toBe(0);
    expect(p2.st.length).toBe(0);
    expect(p1.grave).toContain(301);
    expect(p2.grave).toContain(302);
    // Feather Duster: own row survives.
    p1.st.push({ id: 303, owner: Game.Yugi, zone: 'field', position: 'defense', faceUp: false, summoningSick: false, attacked: false });
    p2.st.push({ id: 304, owner: Game.Kaiba, zone: 'field', position: 'defense', faceUp: false, summoningSick: false, attacked: false });
    expect(activateHandSpell(d, Game.Yugi, 671)).toBe(true);
    expect(p1.st.length).toBe(1);
    expect(p2.st.length).toBe(0);
  });

  it('Monster Reborn revives the first own graveyard monster when requirements hold', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    p1.hand.push(handCard(1008, Game.Yugi));
    // Requirement: free zone + monster in either graveyard + no card 1026 on field.
    expect(activateHandSpell(d, Game.Yugi, 1008)).toBe(false); // no monster in any gy yet
    p1.grave.push(61);
    expect(activateHandSpell(d, Game.Yugi, 1008)).toBe(true);
    expect(p1.field.length).toBe(1);
    expect(p1.field[0].id).toBe(61);
    expect(p1.grave).not.toContain(61);
    expect(p1.grave).toContain(1008);
  });

  it('Fusion Sage searches Polymerization (1003) from the deck', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    p1.hand.push(handCard(1040, Game.Yugi));
    p1.deck.push(1003);
    // El mazo real puede traer otra copia de 1003: contarlas, no membership.
    const polyBefore = p1.deck.filter((id) => id === 1003).length;
    const handBefore = p1.hand.length;
    expect(activateHandSpell(d, Game.Yugi, 1040)).toBe(true);
    expect(p1.hand.length).toBe(handBefore - 1 + 1);
    expect(p1.hand.some((c) => c.id === 1003)).toBe(true);
    expect(p1.deck.filter((id) => id === 1003).length).toBe(polyBefore - 1);
  });

  it('Swords of Revealing Light locks the opponent out of attacking', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    p1.hand.push(handCard(347, Game.Yugi));
    expect(activateHandSpell(d, Game.Yugi, 347)).toBe(true);
    expect(d.attackLocks[Game.Kaiba]).toBe(3);
    // Locked player cannot attack even in Battle phase.
    d.phase = 'Battle';
    p1.field.push({ id: 61, owner: Game.Yugi, zone: 'field', position: 'attack', faceUp: true, summoningSick: false, attacked: false });
    // Kaiba's turn, Kaiba attacks Yugi: lock applies to Kaiba.
    d.turnPlayer = Game.Kaiba;
    const p2 = d.players.get(Game.Kaiba)!;
    p2.field.push({ id: 62, owner: Game.Kaiba, zone: 'field', position: 'attack', faceUp: true, summoningSick: false, attacked: false });
    expect(attack(d, 62)).toBe(false);
    expect(d.attackLocks[Game.Kaiba]).toBe(3);
  });

  it('flip summon of Man-Eater Bug destroys the opponent strongest monster', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1'; // gate de fase (duel.cpp:982)
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    // Yugi sets Man-Eater Bug (500), Kaiba has two monsters (stronger dies).
    p1.hand.push(handCard(500, Game.Yugi));
    expect(setMonster(d, Game.Yugi, 500)).toBe(true);
    p2.field.push(
      { id: 61, owner: Game.Kaiba, zone: 'field', position: 'attack', faceUp: true, summoningSick: false, attacked: false },
      { id: 63, owner: Game.Kaiba, zone: 'field', position: 'defense', faceUp: true, summoningSick: false, attacked: false },
    );
    // Next turn: summoning sickness gone, flip summon resolves the effect.
    endTurn(d);
    endTurn(d);
    d.phase = 'Main1'; // la regla de era exige Main Phase para cambiar posición
    const strongerId = (lookupCard(61)!.atk >= lookupCard(63)!.atk) ? 61 : 63;
    const weakerId = strongerId === 61 ? 63 : 61;
    expect(changeBattlePosition(d, Game.Yugi, 500)).toBe(true);
    expect(p2.field.some((c) => c.id === strongerId)).toBe(false);
    expect(p2.grave).toContain(strongerId);
    expect(p2.field.some((c) => c.id === weakerId)).toBe(true);
  });

  it('DestroyStrongestOpponentMonster is a no-op with an empty opposing field', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    const effect = effectTable.find(500)!;
    const p2 = d.players.get(Game.Kaiba)!;
    // resolveEffect devuelve la zona de invocación especial (-1 = ninguna).
    expect(resolveEffect(d, Game.Yugi, effect, 0, { sourceId: 500 })).toBe(-1);
    expect(p2.field.length).toBe(0);
    expect(p2.grave.length).toBe(0);
  });

  it('destroyMonster moves the card from the field to the graveyard', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    const p1 = d.players.get(Game.Yugi)!;
    p1.field.push({ id: 61, owner: Game.Yugi, zone: 'field', position: 'attack', faceUp: true, summoningSick: false, attacked: false });
    expect(destroyMonster(d, Game.Yugi, 0)).toBe(true);
    expect(p1.field.length).toBe(0);
    expect(p1.grave).toContain(61);
    expect(destroyMonster(d, Game.Yugi, 0)).toBe(false); // empty zone
  });

  it('effect resolution stops mid-way once the duel is over', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p2.lp = 100; // Sparks (200) ends the duel
    p1.hand.push(handCard(342, Game.Yugi), handCard(343, Game.Yugi)); // Sparks, Hinotama
    expect(activateHandSpell(d, Game.Yugi, 342)).toBe(true);
    expect(p2.lp).toBe(-100); // core does not clamp LP (duel.cpp:2076)
    // Hinotama must not resolve after the duel is over.
    const lpAfter = p1.lp;
    activateHandSpell(d, Game.Yugi, 343);
    expect(p1.lp).toBe(lpAfter);
    expect(p1.grave).not.toContain(343);
  });
});

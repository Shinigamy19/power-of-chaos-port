import { describe, it, expect } from 'vitest';
import { newDuel, normalSummon, setSpellTrap, tributesFor, drawCards, attack, endTurn, nextPhase, duelResult, PHASES, applyAIAction } from '../src/duel';
import { Game } from '../src/catalog';
import { lookupCard } from '../src/content';

describe('duel T3', () => {
  it('starts both players at 8000 LP like the original (FUN_0054c570 writes 8000 to both LP globals)', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    expect(p1.lp).toBe(8000);
    expect(p2.lp).toBe(8000);
  });

  it('starts in Main1 (Draw/Standby are automatic) with 5 cards per hand', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    expect(d.phase).toBe('Main1');
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    expect(p1.hand.length).toBe(5);
    expect(p2.hand.length).toBe(5);
    expect(p1.lp).toBe(8000);
    expect(d.turnPlayer).toBe(Game.Yugi);
  });

  it('normal summon moves card from hand to field', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1'; // gate de fase: jugar solo en Main1/Main2 (duel.cpp:982)
    const p1 = d.players.get(Game.Yugi)!;
    const handSizeBefore = p1.hand.length;
    const cardId = p1.hand.find(c => {
      const def = lookupCard(c.id);
      return def !== null && !def.isSpell && !def.isTrap && tributesFor(def.level) === 0;
    })?.id;
    expect(cardId).toBeDefined();
    expect(normalSummon(d, Game.Yugi, cardId!)).toBe(true);
    expect(p1.hand.length).toBe(handSizeBefore - 1);
    expect(p1.field.find(c => c.id === cardId)).toBeDefined();
    expect(p1.field[0].summoningSick).toBe(true);
  });

  it('tribute summon: level 5+ eats monsters, insufficient tributes fail', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1'; // gate de fase: jugar solo en Main1/Main2 (duel.cpp:982)
    const p1 = d.players.get(Game.Yugi)!;
    // Blue-Eyes Ultimate Dragon (379, nivel 12) requiere 2 tributos.
    p1.hand.push({ id: 379, owner: Game.Yugi, zone: 'hand', position: 'attack', faceUp: true, summoningSick: true, attacked: false });
    expect(normalSummon(d, Game.Yugi, 379)).toBe(false); // campo vacío
    // Un tributo no basta para nivel 7+.
    p1.field.push({ id: 34, owner: Game.Yugi, zone: 'field', position: 'attack', faceUp: true, summoningSick: false, attacked: false });
    expect(normalSummon(d, Game.Yugi, 379)).toBe(false);
    // Con 2 monstruos sí.
    p1.field.push({ id: 60, owner: Game.Yugi, zone: 'field', position: 'attack', faceUp: true, summoningSick: false, attacked: false });
    const graveBefore = p1.grave.length;
    expect(normalSummon(d, Game.Yugi, 379)).toBe(true);
    expect(p1.grave.length).toBe(graveBefore + 2);
    expect(p1.field.some(c => c.id === 379)).toBe(true);
  });

  it('deck-out: failing to draw loses', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    const p2 = d.players.get(Game.Kaiba)!;
    p2.deck = [];
    drawCards(d, Game.Kaiba, 1);
    expect(d.deckOut).toBe(Game.Kaiba);
    expect(duelResult(d)).toBe(Game.Yugi);
  });

  it('set Spell/Trap places spell in ST row, summon rejects spell', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1'; // gate de fase (duel.cpp:982/1073)
    const p1 = d.players.get(Game.Yugi)!;
    // Inyectar una magia conocida (Sword of Dark Destruction, id 301).
    p1.hand.push({ id: 301, owner: Game.Yugi, zone: 'hand', position: 'attack', faceUp: true, summoningSick: true, attacked: false });
    expect(normalSummon(d, Game.Yugi, 301)).toBe(false);
    expect(setSpellTrap(d, Game.Yugi, 301)).toBe(true);
    expect(p1.st.find(c => c.id === 301)).toBeDefined();
    expect(p1.st[0].faceUp).toBe(false);
  });

  it('attack reduces opponent LP when target is direct', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1'; // gate de fase: la invocación es de Main1 (duel.cpp:982)
    d.openingTurn = false; // fixture de ataque: el opener no ataca en el turno 1 (duel.cpp:3387)
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    // Elegir el monstruo con mayor ATK invocable con el campo vacío
    // (la mano real puede traer nivel 5+ que exige tributos).
    let bestId = -1;
    let bestAtk = -1;
    for (const card of p1.hand) {
      const atk = lookupCard(card.id)?.atk ?? 0;
      const def = lookupCard(card.id);
      if (def !== null && !def.isSpell && !def.isTrap && tributesFor(def.level) === 0 && atk > bestAtk) { bestAtk = atk; bestId = card.id; }
    }
    if (bestAtk <= 0) {
      // Mano sin monstruos invocables: inyectar un monstruo conocido para
      // verificar la mecánica de ataque, no la composición del mazo.
      bestId = 61; // Celtic Guardian (ATK 1400, nivel 4) del catálogo real
      p1.hand.push({ id: bestId, owner: Game.Yugi, zone: 'hand', position: 'attack', faceUp: true, summoningSick: true, attacked: false });
      bestAtk = lookupCard(bestId)?.atk ?? 0;
    }
    expect(bestAtk).toBeGreaterThan(0);
    expect(normalSummon(d, Game.Yugi, bestId)).toBe(true);
    const summoned = bestId;
    d.phase = 'Battle';
    const attacker = p1.field.find(c => c.id === summoned)!;
    attacker.summoningSick = false;
    expect(attack(d, attacker.id)).toBe(true);
    expect(p2.lp).toBeLessThan(8000);
    expect(attacker.attacked).toBe(true);
  });

  it('endTurn switches turn player and draws', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    const p2Before = d.players.get(Game.Kaiba)!.hand.length;
    endTurn(d);
    expect(d.turnPlayer).toBe(Game.Kaiba);
    expect(d.players.get(Game.Kaiba)!.hand.length).toBe(p2Before + 1);
    expect(d.phase).toBe('Main1');
  });

  it('duel ends when LP reaches 0', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    const p2 = d.players.get(Game.Kaiba)!;
    p2.lp = 0;
    expect(duelResult(d)).toBe(Game.Yugi);
  });

  it('AI applies a valid action without crashing', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    applyAIAction(d, Game.Yugi);
    expect(d.log.length).toBeGreaterThan(1);
    expect(duelResult(d)).toBe('ongoing');
  });

  it('PHASES order is Draw..End', () => {
    expect(PHASES).toEqual(['Draw', 'Standby', 'Main1', 'Battle', 'Main2', 'End']);
  });
});

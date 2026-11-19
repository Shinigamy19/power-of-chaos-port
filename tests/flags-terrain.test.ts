import { describe, it, expect, vi, afterEach } from 'vitest';
import {
  newDuel, normalSummon, setMonster, setSpellTrap, activateHandSpell, activateContinuousTrap,
  attack, endTurn, resolveEffect, drawCards, forceCoinResults, destroyMonster,
  atkOf, defOf, isFieldSpell, terrainDelta, terrainEffect,
  applyAIAction, setAiLevelProvider,
  type CardInstance,
} from '../src/duel';
import { effectTable } from '../src/effects';
import { Game } from '../src/catalog';
import { lookupCard } from '../src/content';

function handCard(id: number, game: Game): CardInstance {
  return { id, owner: game, zone: 'hand', position: 'attack', faceUp: true, summoningSick: true, attacked: false };
}

function fieldCard(id: number, game: Game): CardInstance {
  return { id, owner: game, zone: 'field', position: 'attack', faceUp: true, summoningSick: false, attacked: false };
}

/** Carta en la fila S/T boca arriba (continuous activa). */
function stFaceUpCard(id: number, game: Game): CardInstance {
  return { id, owner: game, zone: 'field', position: 'defense', faceUp: true, summoningSick: false, attacked: false, setThisTurn: false };
}

/** Carta en la fila S/T boca abajo, seteada en un turno anterior. */
function stSetCard(id: number, game: Game): CardInstance {
  return { id, owner: game, zone: 'field', position: 'defense', faceUp: false, summoningSick: false, attacked: false, setThisTurn: false };
}

afterEach(() => {
  vi.restoreAllMocks();
});

// ------------------------------------------------------------------ T36

describe('T36 flags de turno', () => {
  it('the second Normal Summon of the same turn is refused without touching any state (duel.cpp:923,980)', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    p1.hand.push(handCard(47, Game.Yugi), handCard(171, Game.Yugi));
    expect(normalSummon(d, Game.Yugi, 47)).toBe(true);
    const hand = p1.hand.length;
    const field = p1.field.length;
    const lp = p1.lp;
    // T36: una invocación normal por turno — el segundo intento es rechazado
    // y NO muta mano, campo ni Life Points.
    expect(normalSummon(d, Game.Yugi, 171)).toBe(false);
    expect(p1.hand.length).toBe(hand);
    expect(p1.field.length).toBe(field);
    expect(p1.lp).toBe(lp);
  });

  it('setMonster shares the per-turn summon flag (duel.cpp:1002-1005 → tribute_summon:923,980)', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    p1.hand.push(handCard(47, Game.Yugi), handCard(171, Game.Yugi));
    expect(setMonster(d, Game.Yugi, 47)).toBe(true);
    expect(normalSummon(d, Game.Yugi, 171)).toBe(false);
    expect(setMonster(d, Game.Yugi, 171)).toBe(false);
    expect(p1.hand.length).toBe(6); // 5 iniciales + 2 empujadas - 1 seteado = 6; un set/invocación rechazado no consume nada (duel.cpp:981 retorna antes del erase de mano)

    // Al revés: primero invocación normal → el set del mismo turno se rechaza.
    const d2 = newDuel(Game.Yugi, Game.Kaiba);
    d2.phase = 'Main1';
    const q1 = d2.players.get(Game.Yugi)!;
    q1.hand.push(handCard(61, Game.Yugi), handCard(47, Game.Yugi));
    expect(normalSummon(d2, Game.Yugi, 61)).toBe(true);
    expect(setMonster(d2, Game.Yugi, 47)).toBe(false);
    expect(q1.field.length).toBe(1);
  });

  it('the flag clears when the turn passes (clear_turn_flags, duel.cpp:127-128)', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    p1.hand.push(handCard(47, Game.Yugi));
    expect(normalSummon(d, Game.Yugi, 47)).toBe(true);
    expect(endTurn(d)).toBe(true); // turno de Kaiba
    expect(endTurn(d)).toBe(true); // vuelve el de Yugi
    d.phase = 'Main1';
    p1.hand.push(handCard(171, Game.Yugi));
    expect(normalSummon(d, Game.Yugi, 171)).toBe(true);
    expect(p1.field.length).toBe(2);
  });

  it('opening_turn is set at the duel start and cleared on the first end turn (duel.cpp:87,840)', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    expect(d.openingTurn).toBe(true);
    expect(endTurn(d)).toBe(true);
    expect(d.openingTurn).toBe(false);
    expect(endTurn(d)).toBe(true);
    expect(d.openingTurn).toBe(false);
  });
});

// ------------------------------------------------- T37 field spells / terrain

describe('T37 terrain: tables (terrain.cpp:14-86)', () => {
  it('is_field_spell recognizes every field card and nothing else (terrain.cpp:42-50)', () => {
    for (const id of [329, 330, 331, 332, 333, 334, 1125, 1126, 1127, 1128, 1129, 1130, 1069]) {
      expect(isFieldSpell(id)).toBe(true);
    }
    expect(isFieldSpell(335)).toBe(false); // Dark Hole
    expect(isFieldSpell(1066)).toBe(false); // Toll
    expect(isFieldSpell(47)).toBe(false); // Sangan
  });

  it('terrain_delta matches the card texts (terrain.cpp:14-23, effects_test.cpp:2205-2222)', () => {
    for (const race of [10, 11, 12, 13]) expect(terrainDelta(329, race)).toBe(200); // Forest
    expect(terrainDelta(329, 1)).toBe(0);
    for (const race of [5, 8, 14, 19]) expect(terrainDelta(333, race)).toBe(200); // Umi
    for (const race of [4, 7]) expect(terrainDelta(333, race)).toBe(-200);
    expect(terrainDelta(334, 3)).toBe(200); // Yami
    expect(terrainDelta(334, 18)).toBe(200);
    expect(terrainDelta(334, 17)).toBe(-200);
    expect(terrainDelta(331, 16)).toBe(200); // Mountain
    expect(terrainDelta(330, 9)).toBe(200); // Wasteland
    expect(terrainDelta(332, 15)).toBe(200); // Sogen
  });

  it('attribute terrains and Chorus of Sanctuary match terrain.cpp:52-67 (effects_test.cpp:2254-2270)', () => {
    const terrains: Array<[number, number]> = [
      [1125, 5], [1126, 3], [1127, 4], [1128, 6], [1129, 1], [1130, 2],
    ];
    for (const [id, attribute] of terrains) {
      expect(isFieldSpell(id)).toBe(true);
      const hit = terrainEffect(id, 10, attribute, false);
      expect(hit.atk).toBe(500);
      expect(hit.def).toBe(-400);
      const miss = terrainEffect(id, 10, attribute === 5 ? 3 : 5, false);
      expect(miss.atk).toBe(0);
      expect(miss.def).toBe(0);
    }
    expect(isFieldSpell(1069)).toBe(true);
    expect(terrainEffect(1069, 10, 5, true).def).toBe(500); // solo DEF en defensa
    expect(terrainEffect(1069, 10, 5, true).atk).toBe(0);
    expect(terrainEffect(1069, 10, 5, false).def).toBe(0); // posición de ataque: nada
  });
});

describe('T37 field spell activation (duel.cpp:2322-2337)', () => {
  it('activates from hand into the field zone and pays Chain Energy (duel.cpp:2326)', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    // Sin Chain Energy: gratis.
    p1.hand.push(handCard(334, Game.Yugi));
    expect(activateHandSpell(d, Game.Yugi, 334)).toBe(true);
    expect(p1.hand.some((c) => c.id === 334)).toBe(false);
    expect(p1.fieldZone?.id).toBe(334);
    expect(d.fieldCard).toBe(334);
    expect(p1.lp).toBe(8000);
    // Con Chain Energy activa cuesta 500 (uno de los 8 pay sites).
    p1.st.push(stFaceUpCard(1078, Game.Yugi));
    p1.hand.push(handCard(329, Game.Yugi));
    expect(activateHandSpell(d, Game.Yugi, 329)).toBe(true);
    expect(p1.lp).toBe(7500);
    expect(p1.fieldZone?.id).toBe(329);
    // lp <= 500: rechazo sin gastar nada.
    p1.lp = 500;
    p1.hand.push(handCard(333, Game.Yugi));
    const hand = p1.hand.length;
    expect(activateHandSpell(d, Game.Yugi, 333)).toBe(false);
    expect(p1.lp).toBe(500);
    expect(p1.hand.length).toBe(hand);
    expect(p1.fieldZone?.id).toBe(329);
  });

  it('the previous field card is sent to the Graveyard when replaced (duel.cpp:2329)', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    p1.hand.push(handCard(334, Game.Yugi));
    expect(activateHandSpell(d, Game.Yugi, 334)).toBe(true);
    p1.hand.push(handCard(333, Game.Yugi));
    expect(activateHandSpell(d, Game.Yugi, 333)).toBe(true);
    expect(p1.grave).toContain(334);
    expect(p1.fieldZone?.id).toBe(333);
    expect(d.fieldCard).toBe(333);
  });
});

describe('T37 terrain stats (recompute_terrain, duel.cpp:442-485)', () => {
  it('Yami raises Fiends and lowers Fairies on both sides; face-down is untouched (duel.cpp:467-472)', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    const fiend = fieldCard(1504, Game.Yugi); // Espíritu terrestre, Fiend 500/2000
    const fairy = fieldCard(228, Game.Yugi); // Hourglass of Life, Fairy 700/600
    const rivalFiend = fieldCard(1504, Game.Kaiba);
    const hidden = { ...fieldCard(1504, Game.Yugi), faceUp: false, position: 'defense' as const };
    p1.field.push(fiend, fairy, hidden);
    p2.field.push(rivalFiend);
    expect(lookupCard(1504)!.type).toBe('Fiend');
    expect(lookupCard(228)!.type).toBe('Fairy');
    // Sin campo activo: stats base.
    expect(atkOf(fiend)).toBe(500);
    p1.hand.push(handCard(334, Game.Yugi));
    expect(activateHandSpell(d, Game.Yugi, 334)).toBe(true);
    expect(atkOf(fiend)).toBe(700); // Fiend +200
    expect(defOf(fiend)).toBe(2200);
    expect(atkOf(fairy)).toBe(500); // Fairy -200
    expect(defOf(fairy)).toBe(400);
    expect(atkOf(rivalFiend)).toBe(700); // el terreno toca ambos lados
    expect(atkOf(hidden)).toBe(500); // boca abajo no lo siente
    // Sacar el campo (reemplazo por Umi) revierte Yami…
    p1.hand.push(handCard(333, Game.Yugi));
    expect(activateHandSpell(d, Game.Yugi, 333)).toBe(true);
    expect(atkOf(fiend)).toBe(500);
    expect(defOf(fiend)).toBe(2000);
    expect(atkOf(fairy)).toBe(700);
    expect(atkOf(rivalFiend)).toBe(500);
  });

  it('Umi raises Aqua on its controller and Umiiruka applies +500/-400 to Water only (terrain.cpp:25-37)', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    const aqua = fieldCard(614, Game.Yugi); // Armored Starfish, Aqua 850/1400
    const harpie = fieldCard(61, Game.Yugi); // Harpie Lady, Winged-Beast (no Water)
    p1.field.push(aqua, harpie);
    p1.hand.push(handCard(333, Game.Yugi));
    expect(activateHandSpell(d, Game.Yugi, 333)).toBe(true);
    expect(atkOf(aqua)).toBe(1050); // Aqua +200
    expect(atkOf(harpie)).toBe(1300); // sin cambio
    // Umiiruka (1126): Water +500 ATK / -400 DEF; otros atributos nada.
    const d2 = newDuel(Game.Yugi, Game.Kaiba);
    d2.phase = 'Main1';
    const q1 = d2.players.get(Game.Yugi)!;
    const water = fieldCard(614, Game.Yugi);
    const wind = fieldCard(61, Game.Yugi);
    q1.field.push(water, wind);
    q1.hand.push(handCard(1126, Game.Yugi));
    expect(activateHandSpell(d2, Game.Yugi, 1126)).toBe(true);
    expect(atkOf(water)).toBe(1350); // 850 + 500
    expect(defOf(water)).toBe(1000); // 1400 - 400
    expect(atkOf(wind)).toBe(1300); // no Water: nada
  });

  it('Chorus of Sanctuary boosts only DEF in Defense Position (terrain.cpp:55-57)', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    const defending = { ...fieldCard(171, Game.Yugi), position: 'defense' as const }; // Armaill 700/1300
    const attacking = fieldCard(61, Game.Yugi);
    p1.field.push(defending, attacking);
    p1.hand.push(handCard(1069, Game.Yugi));
    expect(activateHandSpell(d, Game.Yugi, 1069)).toBe(true);
    expect(defOf(defending)).toBe(1800); // 1300 + 500
    expect(atkOf(defending)).toBe(700); // ATK intacto
    expect(atkOf(attacking)).toBe(1300); // posición de ataque: nada
    expect(defOf(attacking)).toBe(0 + lookupCard(61)!.def);
  });
});

// ------------------------------------------- T37 continuous leftovers

describe('T37 continuous leftovers', () => {
  it('Toll charges 500 LP for every attack while face-up (duel.cpp:3337)', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Battle';
    d.openingTurn = false; // fixture Battle forzado: el opener no ataca (duel.cpp:3387)
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.field.push(fieldCard(61, Game.Yugi));
    p1.st.push(stFaceUpCard(1066, Game.Yugi));
    expect(attack(d, 61)).toBe(true);
    expect(p1.lp).toBe(8000 - 500); // el atacante paga el peaje
    expect(p2.lp).toBe(8000 - 1300); // el daño se aplica igual
  });

  it('Fairy Box: a right call zeroes the attacker ATK for the battle (duel.cpp:3349-3357)', () => {
    vi.spyOn(Math, 'random').mockReturnValue(0); // la llamada del defensor = Cara (0)
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Battle';
    d.openingTurn = false; // fixture Battle forzado: el opener no ataca (duel.cpp:3387)
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.field.push(fieldCard(61, Game.Yugi));
    p2.st.push(stFaceUpCard(1424, Game.Kaiba));
    forceCoinResults(d, [0]); // moneda 0 == llamada 0 → acierta
    expect(attack(d, 61)).toBe(true);
    expect(atkOf(p1.field[0])).toBe(0);
    expect(p2.lp).toBe(8000); // 0 de daño
    // Moneda fallada: el ataque pasa normal.
    const d2 = newDuel(Game.Yugi, Game.Kaiba);
    d2.phase = 'Battle';
    d2.openingTurn = false; // fixture Battle forzado (duel.cpp:3387)
    const q1 = d2.players.get(Game.Yugi)!;
    const q2 = d2.players.get(Game.Kaiba)!;
    q1.field.push(fieldCard(61, Game.Yugi));
    q2.st.push(stFaceUpCard(1424, Game.Kaiba));
    forceCoinResults(d2, [1]); // moneda 1 != llamada 0 → falla
    expect(attack(d2, 61)).toBe(true);
    expect(atkOf(q1.field[0])).toBe(1300);
    expect(q2.lp).toBe(8000 - 1300);
  });

  it("Gravekeeper's Servant mills the attacker's deck (duel.cpp:3358-3362)", () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Battle';
    d.openingTurn = false; // fixture Battle forzado: el opener no ataca (duel.cpp:3387)
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.field.push(fieldCard(61, Game.Yugi));
    p2.st.push(stFaceUpCard(1063, Game.Kaiba)); // el DEFENSOR la controla
    const deck = p1.deck.length;
    const grave = p1.grave.length;
    const oppDeck = p2.deck.length;
    expect(attack(d, 61)).toBe(true);
    expect(p1.deck.length).toBe(deck - 1); // el ATACANTE muela su mazo
    expect(p1.grave.length).toBe(grave + 1);
    expect(p2.deck.length).toBe(oppDeck); // el del defensor no se toca
    expect(p2.lp).toBe(8000 - 1300);
  });

  it('Solemn Wishes gains 500 LP on every draw (duel.cpp:119)', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.st.push(stFaceUpCard(1305, Game.Yugi));
    drawCards(d, Game.Yugi, 1);
    expect(p1.lp).toBe(8500);
    drawCards(d, Game.Yugi, 1);
    expect(p1.lp).toBe(9000);
    // Sin la carta: nada cambia.
    drawCards(d, Game.Kaiba, 1);
    expect(p2.lp).toBe(8000);
  });

  it('Card of Safe Return draws 1 on a Special Summon from the Graveyard (duel.cpp:1308)', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    p1.grave.push(47); // Sangan en el cementerio
    p1.st.push(stFaceUpCard(1429, Game.Yugi));
    const hand = p1.hand.length;
    const reborn = effectTable.find(1008)!;
    resolveEffect(d, Game.Yugi, reborn, 0, {});
    expect(p1.field.some((c) => c.id === 47)).toBe(true);
    expect(p1.hand.length).toBe(hand + 1); // el robo extra
    // Sin Card of Safe Return: revive sin robar.
    const d2 = newDuel(Game.Yugi, Game.Kaiba);
    d2.phase = 'Main1';
    const q1 = d2.players.get(Game.Yugi)!;
    q1.grave.push(47);
    const hand2 = q1.hand.length;
    resolveEffect(d2, Game.Yugi, reborn, 0, {});
    expect(q1.field.some((c) => c.id === 47)).toBe(true);
    expect(q1.hand.length).toBe(hand2);
  });

  it("Robbin' Goblin: battle damage makes the damaged player discard 1 (duel.cpp:756-762)", () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Battle';
    d.openingTurn = false; // fixture Battle forzado: el opener no ataca (duel.cpp:3387)
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.field.push(fieldCard(61, Game.Yugi));
    p1.st.push(stFaceUpCard(1045, Game.Yugi)); // la controla el que inflige el daño
    const hand = p2.hand.length;
    const grave = p2.grave.length;
    expect(attack(d, 61)).toBe(true);
    expect(p2.hand.length).toBe(hand - 1);
    expect(p2.grave.length).toBe(grave + 1);
    expect(p2.lp).toBe(8000 - 1300);
    // Sin la carta: nadie descarta.
    const d2 = newDuel(Game.Yugi, Game.Kaiba);
    d2.phase = 'Battle';
    d2.openingTurn = false; // fixture Battle forzado (duel.cpp:3387)
    const q1 = d2.players.get(Game.Yugi)!;
    const q2 = d2.players.get(Game.Kaiba)!;
    q1.field.push(fieldCard(61, Game.Yugi));
    const hand2 = q2.hand.length;
    expect(attack(d2, 61)).toBe(true);
    expect(q2.hand.length).toBe(hand2);
  });

  it('Magic Thorn taxes 500 LP per card discarded by card effects (duel.cpp:551-555)', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.st.push(stFaceUpCard(1038, Game.Yugi)); // la controla el dueño del efecto
    p1.hand.push(handCard(1070, Game.Yugi)); // Confiscation: el rival descarta 1
    const hand = p2.hand.length;
    expect(activateHandSpell(d, Game.Yugi, 1070)).toBe(true);
    expect(p2.hand.length).toBe(hand - 1);
    expect(p2.lp).toBe(8000 - 500); // paga el que descarta
    // Sin Magic Thorn: el descarte no cuesta LP.
    const d2 = newDuel(Game.Yugi, Game.Kaiba);
    d2.phase = 'Main1';
    const q1 = d2.players.get(Game.Yugi)!;
    const q2 = d2.players.get(Game.Kaiba)!;
    q1.hand.push(handCard(1070, Game.Yugi));
    const hand2 = q2.hand.length;
    expect(activateHandSpell(d2, Game.Yugi, 1070)).toBe(true);
    expect(q2.hand.length).toBe(hand2 - 1);
    expect(q2.lp).toBe(8000);
  });

  it('Mask of Restrict refuses any Tribute while face-up (duel.cpp:936-938)', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    p1.st.push(stFaceUpCard(1418, Game.Yugi));
    p1.field.push(fieldCard(47, Game.Yugi)); // cuerpo disponible
    p1.hand.push(handCard(123, Game.Yugi)); // Ancient Tool, nivel 5 → 1 tributo
    const hand = p1.hand.length;
    const field = p1.field.length;
    const grave = p1.grave.length;
    expect(normalSummon(d, Game.Yugi, 123)).toBe(false); // tributo bloqueado
    expect(setMonster(d, Game.Yugi, 123)).toBe(false);
    expect(p1.hand.length).toBe(hand);
    expect(p1.field.length).toBe(field);
    expect(p1.grave.length).toBe(grave);
    // Sin tributo (nivel ≤ 4) la invocación normal sigue permitida.
    p1.hand.push(handCard(171, Game.Yugi));
    expect(normalSummon(d, Game.Yugi, 171)).toBe(true);
  });

  it('Light of Intervention plays Sets face-up and they count as summoned (duel.cpp:974-984)', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!; // oponente con Trap Hole seteada
    const p2 = d.players.get(Game.Kaiba)!;
    p1.st.push(stSetCard(1002, Game.Yugi));
    p2.st.push(stFaceUpCard(1151, Game.Kaiba));
    d.turnPlayer = Game.Kaiba; // gate de turno: Kaiba setea en SU turno (duel.cpp:985)
    p2.hand.push(handCard(47, Game.Kaiba)); // Sangan, ATK 1000 ≥ gate de Trap Hole
    expect(setMonster(d, Game.Kaiba, 47)).toBe(true);
    const set = p2.field[0];
    expect(set.faceUp).toBe(true); // jugada boca arriba en Defensa
    expect(set.position).toBe('defense');
    expect(set.setThisTurn).toBeFalsy(); // cuenta como invocación, no como set
    expect(set.summonedThisTurn).toBe(true);
    expect(d.window).toBeDefined(); // abrió la ventana OnSummon del oponente
    // Sin Light of Intervention el set queda boca abajo y sin ventana.
    const d2 = newDuel(Game.Yugi, Game.Kaiba);
    d2.phase = 'Main1';
    const q1 = d2.players.get(Game.Yugi)!;
    const q2 = d2.players.get(Game.Kaiba)!;
    q1.st.push(stSetCard(1002, Game.Yugi));
    d2.turnPlayer = Game.Kaiba; // gate de turno (duel.cpp:985)
    q2.hand.push(handCard(47, Game.Kaiba));
    expect(setMonster(d2, Game.Kaiba, 47)).toBe(true);
    expect(q2.field[0].faceUp).toBe(false);
    expect(d2.window).toBeUndefined();
  });

  it('Aqua Chorus gives +500 ATK/DEF to duplicated names and reverts when it or the copy leaves (duel.cpp:408-427)', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    p1.field.push(fieldCard(61, Game.Yugi), fieldCard(61, Game.Yugi));
    expect(atkOf(p1.field[0])).toBe(1300); // sin la carta: nada
    p1.st.push(stSetCard(1178, Game.Yugi));
    expect(activateContinuousTrap(d, Game.Yugi, 1178)).toBe(true);
    expect(atkOf(p1.field[0])).toBe(1800); // +500
    expect(atkOf(p1.field[1])).toBe(1800);
    expect(defOf(p1.field[0])).toBe(lookupCard(61)!.def + 500);
    // Una sola copia: sin bonus.
    destroyMonster(d, Game.Yugi, 1);
    expect(p1.field.length).toBe(1);
    expect(atkOf(p1.field[0])).toBe(1300);
  });
});

// ------------------------------------------------------------------ slayer

describe('T37 apply_slayer_debuff (duel.cpp:267-272,3245-3278)', () => {
  it('destroying a Slate-family monster in battle weakens its destroyer by 500 ATK and DEF', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Battle';
    d.openingTurn = false; // fixture Battle forzado: el opener no ataca (duel.cpp:3387)
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    const attacker = fieldCard(62, Game.Yugi); // Hermanas 1950
    p1.field.push(attacker);
    p2.field.push(fieldCard(1254, Game.Kaiba)); // Slate Warrior 1900/400 (1254..1256)
    const atkBefore = atkOf(attacker);
    const defBefore = defOf(attacker);
    expect(atkBefore).toBeGreaterThan(1900);
    expect(attack(d, 62, 1254)).toBe(true);
    expect(p2.field.length).toBe(0); // el Slate murió
    expect(atkOf(p1.field[0])).toBe(atkBefore - 500);
    expect(defOf(p1.field[0])).toBe(defBefore - 500);
    // El debuff es permanente en el campo: sobrevive a un sweep de turno.
    expect(endTurn(d)).toBe(true);
    expect(atkOf(p1.field[0])).toBe(atkBefore - 500);
    expect(defOf(p1.field[0])).toBe(defBefore - 500);
  });

  it('a destroyed Slate attacker weakens the surviving defender by 500 (duel.cpp:3276-3278)', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Battle';
    d.openingTurn = false; // fixture Battle forzado: el opener no ataca (duel.cpp:3387)
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    const defender = fieldCard(62, Game.Yugi); // 1950
    p1.field.push(defender);
    p2.field.push(fieldCard(1254, Game.Kaiba)); // Slate 1900 ataca y muere
    const atkBefore = atkOf(defender);
    const defBefore = defOf(defender);
    // Kaiba es el atacante: turno de Kaiba.
    d.turnPlayer = Game.Kaiba;
    expect(attack(d, 1254, 62)).toBe(true);
    expect(p2.field.length).toBe(0); // el Slate atacante murió
    expect(atkOf(p1.field[0])).toBe(atkBefore - 500);
    expect(defOf(p1.field[0])).toBe(defBefore - 500);
  });
});

// ---------------------------------------- T37 AI: rama de magia de campo

describe('T37 AI field-spell policy (ai.cpp:317-332)', () => {
  afterEach(() => {
    setAiLevelProvider(() => 5);
  });

  it('activates a field spell when the terrain favours our face-up monsters more', () => {
    setAiLevelProvider(() => 5); // >= kMinLevelUsesSpells (3)
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.hand = [handCard(329, Game.Yugi)]; // Bosque
    p1.field = [fieldCard(500, Game.Yugi)]; // Insecto → Bosque +200/+200 = 400
    p2.field = [];
    applyAIAction(d, Game.Yugi);
    expect(p1.fieldZone?.id).toBe(329);
    expect(p1.hand.length).toBe(0);
    expect(p1.grave).not.toContain(329); // va a la zona de campo, no al cementerio
    // El terreno ya siente a los monstruos de ambos lados.
    expect(atkOf(p1.field[0])).toBe(450 + 200);
  });

  it('does not activate a field spell that favours the rival more (ai.cpp:332)', () => {
    setAiLevelProvider(() => 5);
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.hand = [handCard(329, Game.Yugi)]; // Bosque: 0 para nuestro lado
    p1.field = [];
    p2.field = [fieldCard(500, Game.Kaiba)]; // Insecto rival → 400 para el rival
    applyAIAction(d, Game.Yugi);
    expect(p1.hand.length).toBe(1); // queda en la mano
    expect(p1.fieldZone).toBeUndefined();
  });

  it('does not re-activate the field spell it already controls (ai.cpp:332)', () => {
    setAiLevelProvider(() => 5);
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    p1.hand = [handCard(329, Game.Yugi), handCard(329, Game.Yugi)];
    p1.field = [fieldCard(500, Game.Yugi)];
    applyAIAction(d, Game.Yugi); // 1ª copia → zona de campo
    expect(p1.fieldZone?.id).toBe(329);
    expect(p1.hand.length).toBe(1);
    applyAIAction(d, Game.Yugi); // 2ª copia: ya es el nuestro → no activa
    expect(p1.hand.length).toBe(1);
    expect(p1.fieldZone?.id).toBe(329);
    expect(p1.grave).not.toContain(329);
  });
});

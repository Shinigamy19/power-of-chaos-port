import { describe, it, expect, vi } from 'vitest';
import {
  newDuel, normalSummon, setMonster, activateHandSpell, activateContinuousTrap,
  activateMonsterEffect, activateSetTrap, attack, endTurn, changeBattlePosition,
  duelResult, drawCards, destroyMonster, requirementMet, forceCoinResults, atkOf,
  type CardInstance,
} from '../src/duel';
import { Game } from '../src/catalog';
import { lookupCard } from '../src/content';

function handCard(id: number, game: Game): CardInstance {
  return { id, owner: game, zone: 'hand', position: 'attack', faceUp: true, summoningSick: true, attacked: false };
}

function fieldCard(id: number, game: Game): CardInstance {
  return { id, owner: game, zone: 'field', position: 'attack', faceUp: true, summoningSick: false, attacked: false };
}

/** Carta en la fila S/T boca abajo (setThisTurn ya limpio: pasó el turno). */
function stSetCard(id: number, game: Game): CardInstance {
  return { id, owner: game, zone: 'field', position: 'defense', faceUp: false, summoningSick: false, attacked: false, setThisTurn: false };
}

describe('T29 subsistemas: Exodia', () => {
  it('the draw that completes all five Exodia pieces wins immediately (duel.cpp:96-125)', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    const p1 = d.players.get(Game.Yugi)!;
    p1.hand = [16, 17, 18, 19].map((id) => handCard(id, Game.Yugi));
    p1.deck.push(20); // tope del mazo web = final del array (drawCards usa pop)
    drawCards(d, Game.Yugi, 1);
    expect(p1.hand.some((c) => c.id === 20)).toBe(true);
    expect(duelResult(d)).toBe(Game.Yugi);
    // El duelo ya no sigue: las acciones posteriores no continúan el juego.
    expect(duelResult(d)).not.toBe('ongoing');
  });

  it('a draw that does not complete the set keeps the duel ongoing', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    const p1 = d.players.get(Game.Yugi)!;
    p1.hand = [16, 17, 18, 19].map((id) => handCard(id, Game.Yugi));
    p1.deck.push(47);
    drawCards(d, Game.Yugi, 1);
    expect(p1.hand.some((c) => c.id === 47)).toBe(true);
    expect(duelResult(d)).toBe('ongoing');
  });
});

describe('T29 subsistemas: monedas (CoinEffect)', () => {
  it('Time Wizard: a right call destroys the rival monsters (forced coin, duel.cpp:1866-1871)', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.field.push(fieldCard(15, Game.Yugi)); // Mago de tiempo
    p2.field.push(fieldCard(61, Game.Kaiba), fieldCard(62, Game.Kaiba));
    forceCoinResults(d, [0]); // Cara
    expect(activateMonsterEffect(d, Game.Yugi, 15, 1)).toBe(true); // 1 = pidió Cara
    expect(p2.field).toHaveLength(0);
    expect(p1.field).toHaveLength(1); // la fuente sobrevive al acierto
  });

  it('Time Wizard: a wrong call destroys own monsters and loses half the total ATK (duel.cpp:1871-1880)', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    p1.field.push(fieldCard(15, Game.Yugi), fieldCard(61, Game.Yugi)); // 500 + 1300 = 1800
    forceCoinResults(d, [0]); // sale Cara...
    expect(activateMonsterEffect(d, Game.Yugi, 15, 2)).toBe(true); // ...y se pidió Cruz: fallo
    expect(p1.field).toHaveLength(0);
    expect(p1.lp).toBe(4000 - Math.floor(1800 / 2));
    expect(duelResult(d)).toBe('ongoing');
  });

  it('Goddess of Whim doubles ATK on a right call and halves it on a wrong one (duel.cpp:1881-1890)', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    p1.field.push(fieldCard(428, Game.Yugi)); // Diosa del capricho, 950
    forceCoinResults(d, [0]);
    expect(activateMonsterEffect(d, Game.Yugi, 428, 1)).toBe(true); // acertó
    expect(atkOf(p1.field[0])).toBe(950 + 950);

    const d2 = newDuel(Game.Yugi, Game.Kaiba);
    d2.phase = 'Main1';
    const q1 = d2.players.get(Game.Yugi)!;
    q1.field.push(fieldCard(428, Game.Yugi));
    forceCoinResults(d2, [0]); // Cara...
    expect(activateMonsterEffect(d2, Game.Yugi, 428, 2)).toBe(true); // ...pedido Cruz: falla
    expect(atkOf(q1.field[0])).toBe(950 - Math.floor(950 / 2));
  });

  it('Barrel Dragon: three tosses with two heads destroy the strongest rival monster (duel.cpp:1842-1857)', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.field.push(fieldCard(742, Game.Yugi)); // Dragón de barril
    p2.field.push(fieldCard(61, Game.Kaiba), fieldCard(62, Game.Kaiba), fieldCard(476, Game.Kaiba));
    forceCoinResults(d, [0, 0, 1]); // dos Caras
    expect(activateMonsterEffect(d, Game.Yugi, 742, 0)).toBe(true); // sin llamada (param 3)
    expect(p2.field.map((c) => c.id)).toEqual([61, 476]); // 62 (1950) era el más fuerte

    const d2 = newDuel(Game.Yugi, Game.Kaiba);
    d2.phase = 'Main1';
    const q1 = d2.players.get(Game.Yugi)!;
    const q2 = d2.players.get(Game.Kaiba)!;
    q1.field.push(fieldCard(742, Game.Yugi));
    q2.field.push(fieldCard(61, Game.Kaiba), fieldCard(62, Game.Kaiba));
    forceCoinResults(d2, [1, 1, 0]); // una sola Cara
    expect(activateMonsterEffect(d2, Game.Yugi, 742, 0)).toBe(true);
    expect(q2.field).toHaveLength(2); // nadie muere
  });

  it('coin effects keep their activation gates: call in 0..2 and once per turn (duel.cpp:577-580)', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    p1.field.push(fieldCard(15, Game.Yugi));
    forceCoinResults(d, [0]);
    expect(activateMonsterEffect(d, Game.Yugi, 15, 3)).toBe(false); // choice fuera de 0..2
    expect(activateMonsterEffect(d, Game.Yugi, 15, 1)).toBe(true);
    expect(activateMonsterEffect(d, Game.Yugi, 15, 1)).toBe(false); // ya usó su efecto este turno
  });
});

describe('T29 subsistemas: rescue (RescueBattleDead)', () => {
  it('a monster destroyed by battle becomes a candidate; rescue returns it to hand with the source as cost (duel.cpp:1141,292-321,1907-1939)', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.field.push(fieldCard(1444, Game.Yugi), fieldCard(476, Game.Yugi)); // Doncella + Alinsection 950
    p2.field.push(fieldCard(62, Game.Kaiba)); // Hermanas 1950
    d.phase = 'Battle';
    d.openingTurn = false; // fixture Battle forzado: el opener no ataca (duel.cpp:3387)
    expect(requirementMet(d, Game.Yugi, { battleDeadOwn: 1 })).toBe(false); // aún sin muertes
    expect(attack(d, 476, 62)).toBe(true); // 950 < 1950: el atacante muere
    expect(p1.grave).toContain(476);
    expect(requirementMet(d, Game.Yugi, { battleDeadOwn: 1 })).toBe(true);
    d.phase = 'Main2';
    // choice fuera de rango: rechazo SIN consumir nada (duel.cpp:598-601).
    expect(activateMonsterEffect(d, Game.Yugi, 1444, 2)).toBe(false);
    expect(p1.field.some((c) => c.id === 1444)).toBe(true);
    expect(p1.hand).toHaveLength(5);
    // Rescate: el candidato a la mano (param 0) y la fuente al cementerio como costo.
    expect(activateMonsterEffect(d, Game.Yugi, 1444, 0)).toBe(true);
    expect(p1.hand.some((c) => c.id === 476)).toBe(true);
    expect(p1.grave).toContain(1444);
    expect(p1.grave).not.toContain(476);
    expect(p1.field.some((c) => c.id === 1444)).toBe(false);
    // Ya no hay candidato: la precondición vuelve a fallar.
    expect(requirementMet(d, Game.Yugi, { battleDeadOwn: 1 })).toBe(false);
  });

  it('RescueBattleDead param 1/2 returns the monster to the top/bottom of the Deck (duel.cpp:1931-1937)', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    p1.field.push(fieldCard(1430, Game.Yugi), fieldCard(476, Game.Yugi)); // Pantera: tope
    destroyMonster(d, Game.Yugi, p1.field.findIndex((c) => c.id === 476), true);
    expect(requirementMet(d, Game.Yugi, { battleDeadOwn: 1 })).toBe(true);
    expect(activateMonsterEffect(d, Game.Yugi, 1430, 0)).toBe(true);
    expect(p1.deck[p1.deck.length - 1]).toBe(476); // tope = final del array web

    const d2 = newDuel(Game.Yugi, Game.Kaiba);
    d2.phase = 'Main1';
    const q1 = d2.players.get(Game.Yugi)!;
    q1.field.push(fieldCard(1433, Game.Yugi), fieldCard(476, Game.Yugi)); // Centinela: fondo
    destroyMonster(d2, Game.Yugi, q1.field.findIndex((c) => c.id === 476), true);
    expect(activateMonsterEffect(d2, Game.Yugi, 1433, 0)).toBe(true);
    expect(q1.deck[0]).toBe(476); // fondo = inicio del array web
  });

  it('battle-dead candidates are cleared when the turn passes (duel.cpp:787-788)', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    const p1 = d.players.get(Game.Yugi)!;
    p1.field.push(fieldCard(1444, Game.Yugi), fieldCard(476, Game.Yugi));
    destroyMonster(d, Game.Yugi, p1.field.findIndex((c) => c.id === 476), true);
    expect(requirementMet(d, Game.Yugi, { battleDeadOwn: 1 })).toBe(true);
    endTurn(d); // el duelo pasa de turno: las muertes de batalla del turno se olvidan
    expect(requirementMet(d, Game.Yugi, { battleDeadOwn: 1 })).toBe(false);
  });
});

describe('T29 subsistemas: monster lock / círculos', () => {
  it('Dark-Eyes Illusionist locks the strongest rival monster; destroying the source unlocks it (duel.cpp:323-337,237-254)', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    d.phase = 'Main1';
    p1.field.push({ ...fieldCard(729, Game.Yugi), faceUp: false, position: 'defense' });
    p2.field.push(fieldCard(61, Game.Kaiba), fieldCard(62, Game.Kaiba));
    expect(changeBattlePosition(d, Game.Yugi, 729)).toBe(true); // flip → LockOpponentMonster (auto: mayor ATK)
    endTurn(d); // turno de Kaiba
    d.phase = 'Battle';
    expect(attack(d, 62)).toBe(false); // el objetivo (1950) no puede atacar
    expect(p2.field.find((c) => c.id === 62)!.attacked).toBe(false); // el rechazo no gasta el ataque
    // El otro monstruo sigue libre y destruye a la fuente en batalla: el
    // sweep tras la destrucción levanta el lock (duel.cpp:237-254).
    expect(attack(d, 61, 729)).toBe(true);
    expect(p1.field).toHaveLength(0);
    expect(attack(d, 62)).toBe(true);
  });

  it('Spellbinding Circle stays bound to the attacker and frees it only when the trap or the monster leaves (duel.cpp:1989-1997,2863-2868,180-225)', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.field.push(fieldCard(61, Game.Yugi), fieldCard(62, Game.Yugi));
    p2.st.push(stSetCard(348, Game.Kaiba)); // Círculo cautivador seteado en el turno anterior
    d.phase = 'Battle';
    d.openingTurn = false; // fixture Battle forzado: el opener no ataca (duel.cpp:3387)
    expect(attack(d, 61)).toBe(true); // abre la ventana OnAttackDeclared
    expect(d.window?.kind).toBe('attack');
    expect(activateSetTrap(d, Game.Kaiba, 348)).toBe(true);
    expect(p2.st).toHaveLength(1); // persistente: queda BOCARRIA en el campo (duel.cpp:2863-2868)
    expect(p2.st[0].faceUp).toBe(true);
    expect(p2.lp).toBe(4000 - 1300); // el ataque NO se cancela: se reanuda y resuelve
    // Dos cambios de turno: el bloqueo vive mientras la trampa esté.
    endTurn(d); // → Kaiba
    endTurn(d); // → Yugi
    expect(p2.st).toHaveLength(1);
    d.phase = 'Main1';
    expect(changeBattlePosition(d, Game.Yugi, 61)).toBe(false); // también bloquea el cambio de posición
    d.phase = 'Battle';
    expect(attack(d, 61)).toBe(false); // sigue bloqueado
    expect(attack(d, 62)).toBe(true); // su compañero sigue libre
    // La trampa sale del campo: el próximo sweep libera al atacante.
    p2.st.splice(0, 1);
    expect(attack(d, 61)).toBe(true);
  });
});

describe('T29 subsistemas: devolución de control', () => {
  it('a monster taken by Change of Heart returns to its owner when the controller turn ends (duel.cpp:861,867-890)', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.hand.push(handCard(1027, Game.Yugi));
    p2.field.push(fieldCard(61, Game.Kaiba));
    expect(activateHandSpell(d, Game.Yugi, 1027)).toBe(true);
    expect(p1.field.some((c) => c.id === 61)).toBe(true); // bajo control de Yugi
    endTurn(d); // fin del turno del controller (Yugi)
    expect(p1.field.some((c) => c.id === 61)).toBe(false);
    expect(p2.field.some((c) => c.id === 61)).toBe(true); // de vuelta con su dueño
  });
});

describe('T29 subsistemas: espíritus', () => {
  it('spirits can only be Special Summoned: Normal Summon and Set are refused (duel.cpp:930-931)', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    p1.hand.push(handCard(1517, Game.Yugi)); // Espíritu de Aqua
    expect(normalSummon(d, Game.Yugi, 1517)).toBe(false);
    expect(setMonster(d, Game.Yugi, 1517)).toBe(false);
    expect(p1.hand.some((c) => c.id === 1517)).toBe(true); // nada se gastó
    // preservado: los rituales tampoco se invocan normal (duel.cpp:901-902).
    p1.hand.push(handCard(730, Game.Yugi)); // Renunciar, subtipo Ritual
    expect(normalSummon(d, Game.Yugi, 730)).toBe(false);
  });

  it('Aqua Spirit special-summons from hand by removing a WATER monster from the own Graveyard (duel.cpp:2291-2318)', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    expect(lookupCard(1517)?.attribute).toBe(3); // Water
    p1.hand = [handCard(1517, Game.Yugi)];
    // Sin candidato AGUA en el cementerio: NoEffect, nada cambia.
    expect(activateHandSpell(d, Game.Yugi, 1517)).toBe(false);
    expect(p1.hand).toHaveLength(1);
    p1.grave.push(1517); // material AGUA (la propia copia es Water)
    p1.st.push({ ...stSetCard(1078, Game.Yugi), faceUp: true }); // Chain Energy
    expect(activateHandSpell(d, Game.Yugi, 1517)).toBe(true);
    expect(p1.lp).toBe(3500); // la invocación especial paga el costo (duel.cpp:2303)
    expect(p1.grave).toHaveLength(0); // el material se retira del juego
    expect(p1.hand).toHaveLength(0);
    const summoned = p1.field.find((c) => c.id === 1517)!;
    expect(summoned.specialSummoned).toBe(true);
    expect(summoned.faceUp).toBe(true);
    expect(summoned.position).toBe('attack');
    // choice fuera de rango (1 candidato): InvalidTarget sin consumir nada.
    p1.hand.push(handCard(1517, Game.Yugi));
    p1.grave.push(1517);
    const lpBefore = p1.lp;
    expect(activateHandSpell(d, Game.Yugi, 1517, 2)).toBe(false);
    expect(p1.hand).toHaveLength(1);
    expect(p1.grave).toHaveLength(1);
    expect(p1.lp).toBe(lpBefore); // rechazo antes de pagar
  });
});

describe('T29 subsistemas: vida / daño', () => {
  it('a simultaneous 0 ends with the opponent of the last checked player winning — no draws (duel.cpp:2116-2119,3270-3274)', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Battle';
    d.openingTurn = false; // fixture Battle forzado: el opener no ataca (duel.cpp:3387)
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    const rel = fieldCard(730, Game.Kaiba); // Renunciar 0/0
    p2.field.push(rel);
    // Sostenido a mano (estado público): 1300 de ATK para Renunciar.
    d.held.push({ source: rel, owner: Game.Yugi, card: { ...fieldCard(61, Game.Yugi), zone: 'removed' } });
    p1.field.push(fieldCard(62, Game.Yugi)); // 1950 → daño 650
    p1.lp = 650;
    p2.lp = 650;
    expect(attack(d, 62, 730)).toBe(true);
    expect(p1.lp).toBe(0);
    expect(p2.lp).toBe(0);
    // check_life_points(atacante) y después check_life_points(defensor):
    // el ÚLTIMO chequeado pierde y gana su oponente — este motor no empata.
    expect(duelResult(d)).toBe(Game.Yugi);
  });
});

describe('T29 subsistemas: Gamble', () => {
  it('Gamble activates only while the rival holds 6+ cards and we hold 2 or less (duel.cpp:2247-2249)', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.hand = []; // condición propia <= 2
    p1.st.push(stSetCard(1303, Game.Yugi)); // Gamble seteada en el turno anterior
    // p2 aún con 5 cartas (reparto inicial): Gamble NO está lista.
    expect(activateContinuousTrap(d, Game.Yugi, 1303)).toBe(false);
    expect(p1.st).toHaveLength(1);
    p2.hand.push(handCard(47, Game.Kaiba)); // 5 + 1 = 6
    forceCoinResults(d, [0]); // sale Cara
    const rand = vi.spyOn(Math, 'random').mockReturnValue(0); // y se pidió Cara
    try {
      expect(activateContinuousTrap(d, Game.Yugi, 1303)).toBe(true);
    } finally {
      rand.mockRestore();
    }
    expect(p1.grave).toContain(1303); // la trampa se consume
    expect(p1.hand).toHaveLength(5); // acertó: roba hasta 5 cartas
    expect(d.skipNextTurn[Game.Yugi]).toBeFalsy();
  });

  it('a wrong Gamble call skips the next turn and endTurn honors the skip (duel.cpp:2256-2258,779-784)', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.hand = [];
    p1.st.push(stSetCard(1303, Game.Yugi));
    p2.hand.push(handCard(47, Game.Kaiba)); // rival con 6
    forceCoinResults(d, [0]); // sale Cara...
    const rand = vi.spyOn(Math, 'random').mockReturnValue(0.99); // ...pero se pidió Cruz
    try {
      expect(activateContinuousTrap(d, Game.Yugi, 1303)).toBe(true);
    } finally {
      rand.mockRestore();
    }
    expect(d.skipNextTurn[Game.Yugi]).toBe(true);
    expect(p1.hand).toHaveLength(0); // no robó
    endTurn(d); // Yugi → Kaiba: el salto es para el PRÓXIMO turno de Yugi
    expect(d.turnPlayer).toBe(Game.Kaiba);
    endTurn(d); // el turno de Yugi se salta: Kaiba repite
    expect(d.turnPlayer).toBe(Game.Kaiba);
    expect(d.skipNextTurn[Game.Yugi]).toBe(false);
  });
});

describe('T29 subsistemas: Karate Man (follow-up de DoubleOwnAtk)', () => {
  it('Karate Man is destroyed at the end of the turn after using its effect (duel.cpp:849-855)', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    p1.field.push(fieldCard(1112, Game.Yugi));
    expect(activateMonsterEffect(d, Game.Yugi, 1112)).toBe(true);
    expect(atkOf(p1.field[0])).toBe(2000); // doblado
    endTurn(d);
    expect(p1.field).toHaveLength(0);
    expect(p1.grave).toContain(1112);
    // Sin usar su efecto, sobrevive al fin del turno.
    const d2 = newDuel(Game.Yugi, Game.Kaiba);
    const q1 = d2.players.get(Game.Yugi)!;
    q1.field.push(fieldCard(1112, Game.Yugi));
    expect(endTurn(d2)).toBe(true);
    expect(q1.field.some((c) => c.id === 1112)).toBe(true);
  });
});

describe('T29 preservación del flujo ordinario', () => {
  it('normal summon, direct attack and turn pass still behave as before', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.hand.push(handCard(47, Game.Yugi));
    expect(normalSummon(d, Game.Yugi, 47)).toBe(true);
    expect(p1.lp).toBe(4000); // sin Chain Energy no se paga nada
    p1.field.push(fieldCard(61, Game.Yugi)); // ya en campo (sin sickness)
    d.phase = 'Battle';
    d.openingTurn = false; // fixture Battle forzado: el opener no ataca (duel.cpp:3387)
    expect(attack(d, 61)).toBe(true); // ataque directo
    expect(p2.lp).toBe(4000 - 1300);
    expect(endTurn(d)).toBe(true);
    expect(d.turnPlayer).toBe(Game.Kaiba);
    expect(p2.hand.length).toBe(6); // el entrante robó
  });
});

import { describe, it, expect, afterEach } from 'vitest';
import {
  newDuel, normalSummon, setMonster, setSpellTrap, activateHandSpell, attack,
  endTurn, applyAIAction, duelResult, setAiLevelProvider, setAiHumanSeat,
  type CardInstance, type DuelState,
} from '../src/duel';
import { Game } from '../src/catalog';

/**
 * Port de power-of-chaos-android/core/tests/ai_test.cpp (T34/S5).
 * Cada caso conserva su origen (archivo + nombre/TEST). Diferencias de modelo
 * documentadas: el web inicia en fase 'Draw'
 * (Android begin_turn aterriza en Main1), los cuerpos usan ids reales del
 * catálogo (el C++ usa vanillas sintéticas) y `run_turn` del C++ se modela
 * como un loop de `applyAIAction` hasta entregar el turno.
 */

function handCard(id: number, game: Game): CardInstance {
  return { id, owner: game, zone: 'hand', position: 'attack', faceUp: true, summoningSick: true, attacked: false };
}

function fieldCard(id: number, game: Game): CardInstance {
  return { id, owner: game, zone: 'field', position: 'attack', faceUp: true, summoningSick: false, attacked: false };
}

/** Magia/trampa seteada boca abajo en la fila S/T. */
function setCard(id: number, game: Game): CardInstance {
  return { id, owner: game, zone: 'field', position: 'defense', faceUp: false, summoningSick: false, attacked: false, setThisTurn: false };
}

/** El web expone Draw/Standby; Android begin_turn deja Main1 (duel.cpp:869). */
function toMain1(d: DuelState): void {
  d.phase = 'Main1';
}

/** Ticks de IA de `seat` hasta entregar el turno (tope: un bucle falla el test). */
function runAiTurn(d: DuelState, seat: Game, cap = 200): number {
  let steps = 0;
  while (d.turnPlayer === seat && duelResult(d) === 'ongoing' && steps < cap) {
    applyAIAction(d, seat);
    steps++;
  }
  expect(steps).toBeLessThan(cap); // sin progreso = bucle infinito
  return steps;
}

afterEach(() => {
  setAiLevelProvider(() => 5);
  setAiHumanSeat(null);
});

describe('parity ai (ai_test.cpp)', () => {
  it('never plays exodia pieces so it can win by holding them [ai_test.cpp:299]', () => {
    for (const level of [1, 5]) {
      setAiLevelProvider(() => level);
      const d = newDuel(Game.Yugi, Game.Kaiba);
      const p1 = d.players.get(Game.Yugi)!;
      // Cuatro piezas + el único cuerpo legal (C++: piezas 16..19 + relleno 100).
      p1.hand = [16, 17, 18, 19, 539].map((id) => handCard(id, Game.Yugi));
      p1.deck = Array.from({ length: 35 }, () => handCard(539, Game.Yugi).id);
      runAiTurn(d, Game.Yugi);
      expect(p1.field.some((c) => c.id === 539)).toBe(true); // el único cuerpo jugado
      for (const piece of [16, 17, 18, 19]) {
        expect(p1.field.some((c) => c.id === piece)).toBe(false); // jamás en el campo
        expect(p1.hand.some((c) => c.id === piece)).toBe(true); // siguen en la mano
      }
      expect(d.turnPlayer).toBe(Game.Kaiba); // el turno terminó legalmente
    }
  });

  it('respond window: mirror force vs strong attacker [ai_test.cpp:490]', () => {
    setAiLevelProvider(() => 5);
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Battle';
    d.openingTurn = false; // fixture Battle forzado (duel.cpp:3387)
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.field.push(fieldCard(795, Game.Yugi)); // atacante 2400 (C++: 9300 sintético)
    p2.st.push(setCard(1056, Game.Kaiba)); // Mirror Force seteada
    expect(attack(d, 795)).toBe(true); // ventana OnAttackDeclared del defensor
    expect(d.window).toBeDefined();
    applyAIAction(d, Game.Kaiba); // la IA responde como DUEÑO de la ventana
    expect(d.window).toBeUndefined();
    expect(p1.field.length).toBe(0); // el atacante fue destruido
    expect(p2.grave).toContain(1056); // la trampa se gastó
    expect(p1.lp).toBe(8000); // el ataque se anuló sin daño
    expect(p2.lp).toBe(8000);
  });

  it('battle level 4-6 attacks with the domination margin [ai_test.cpp:564]', () => {
    const craft = (third: boolean) => {
      setAiLevelProvider(() => 5);
      const d = newDuel(Game.Yugi, Game.Kaiba);
      toMain1(d);
      const p1 = d.players.get(Game.Yugi)!;
      const p2 = d.players.get(Game.Kaiba)!;
      p1.hand = [61, 119, ...(third ? [63] : [])].map((id) => handCard(id, Game.Yugi));
      p1.deck = Array.from({ length: 35 }, () => 1055); // robos = Waboku: nunca amplían el campo
      // T1 invoca 1400; T2 el rival presenta su 2000; T3 invoca 1200;
      // T4 el rival pasa; T5 es el turno de la IA (como el craft del C++).
      expect(normalSummon(d, Game.Yugi, 61)).toBe(true); // 1400 (C++: 9600)
      endTurn(d); toMain1(d);
      p2.field.push(fieldCard(38, Game.Kaiba)); // 2000 (fixture: el id real 38 es lv5)
      endTurn(d); toMain1(d);
      expect(normalSummon(d, Game.Yugi, 119)).toBe(true); // 1200 (C++: 9601)
      endTurn(d); toMain1(d);
      endTurn(d); toMain1(d); // T5 de la IA
      runAiTurn(d, Game.Yugi);
      return { d, p1, p2 };
    };
    // 3 vs 1: margen de dominación (3 >= 1+2) → el cuerpo más fuerte (1300)
    // se sacrifica en el intercambio (700 de daño); después (2 vs 1) ya no
    // hay margen y los cuerpos restantes declinan.
    {
      const { p1, p2 } = craft(true);
      expect(p1.field.some((c) => c.id === 61)).toBe(false); // el atacante murió
      expect(p1.field.length).toBe(2); // 1200 + el 1300 invocado por la IA
      expect(p2.field.length).toBe(1); // el 2000 sobrevive
      expect(p1.lp).toBe(8000 - 700); // 2000-1300 (el 61 real tiene ATK 1300; C++: 8000-600 con su 1400 sintético)
      expect(p2.lp).toBe(8000);
    }
    // 2 vs 1: sin margen → declina TODOS los ataques, nada muere.
    {
      const { p1, p2 } = craft(false);
      expect(p1.field.length).toBe(2);
      expect(p2.field.length).toBe(1);
      expect(p1.lp).toBe(8000);
      expect(p2.lp).toBe(8000);
    }
  });

  function runFullAiDuel(level0: number, level1: number) {
    setAiLevelProvider((g) => (g === Game.Yugi ? level0 : level1));
    const d = newDuel(Game.Yugi, Game.Kaiba);
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    // Mazos de batalla puros (cuerpos lv4): sin curas → LP monótono, sin
    // ventanas → el duelo termina por LP0 o deck-out (como full_ai_deck).
    const deck = Array.from({ length: 40 }, (_, i) => (i % 2 === 0 ? 40 : 61));
    p1.deck = [...deck];
    p2.deck = [...deck];
    p1.hand = [40, 61, 40, 61, 40].map((id) => handCard(id, Game.Yugi));
    p2.hand = [61, 40, 61, 40, 61].map((id) => handCard(id, Game.Kaiba));
    let steps = 0;
    let main2 = false;
    let lpGrew = false;
    let tooMany = false;
    let max1 = p1.lp;
    let max2 = p2.lp;
    while (duelResult(d) === 'ongoing' && steps < 5000) {
      applyAIAction(d, d.turnPlayer);
      if (d.phase === 'Main2') main2 = true;
      if (p1.lp > max1 || p2.lp > max2) lpGrew = true;
      max1 = Math.max(max1, p1.lp);
      max2 = Math.max(max2, p2.lp);
      if (p1.field.length > 5 || p2.field.length > 5) tooMany = true;
      steps++;
    }
    return { d, steps, main2, lpGrew, tooMany };
  }

  it('full duel level 5 vs level 5 terminates legally [ai_test.cpp:692]', () => {
    const r = runFullAiDuel(5, 5);
    // El pliegue de ai_test.cpp:1121 (never enters main2): la IA nunca
    // termina el turno pasando por Main2 (ai.cpp:192).
    expect(r.main2).toBe(false);
    expect(r.lpGrew).toBe(false); // invariante S4: LP nunca sube
    expect(r.tooMany).toBe(false); // ≤ 5 cuerpos por lado
    expect(r.steps).toBeLessThan(5000); // terminó bajo el tope
    expect([Game.Yugi, Game.Kaiba]).toContain(duelResult(r.d)); // hubo ganador
    expect(r.d.turnPlayer === Game.Yugi || r.d.turnPlayer === Game.Kaiba).toBe(true);
  });

  it('full duel level 1 vs level 9 terminates legally [ai_test.cpp:696]', () => {
    const r = runFullAiDuel(1, 9);
    expect(r.main2).toBe(false);
    expect(r.lpGrew).toBe(false);
    expect(r.tooMany).toBe(false);
    expect(r.steps).toBeLessThan(5000);
    expect([Game.Yugi, Game.Kaiba]).toContain(duelResult(r.d));
  });

  it('skips battle while attack locked and never generates the rejection [ai_test.cpp:709]', () => {
    setAiLevelProvider(() => 5);
    const d = newDuel(Game.Yugi, Game.Kaiba);
    toMain1(d);
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    // Cuerpos DÉBILES distintos (suma 3300 < 8000: los cinco ataques caben
    // sin terminar el duelo; ids distintos porque el motor addressa por id).
    p1.hand = [601, 171, 500, 1504, 539].map((id) => handCard(id, Game.Yugi));
    p1.deck = Array.from({ length: 35 }, () => 1002); // robos = trampas: nunca se invocan
    p2.hand = [handCard(347, Game.Kaiba)]; // Swords listo para su turno
    // T1 (manual): un cuerpo para atacar cuando el lock venza.
    expect(normalSummon(d, Game.Yugi, 539)).toBe(true);
    endTurn(d); toMain1(d); // T2 Kaiba
    expect(activateHandSpell(d, Game.Kaiba, 347)).toBe(true);
    expect(d.attackLocks[Game.Yugi]).toBe(3);
    endTurn(d); // → T3 del IA (el pendiente consume sin decrementar)

    // T3: locked 1 de 3 → Main1 y fin de turno, SIN batalla y SIN daño.
    runAiTurn(d, Game.Yugi);
    expect(d.turnPlayer).toBe(Game.Kaiba);
    expect(p2.lp).toBe(8000); // ningún ataque ocurrió
    expect(d.attackLocks[Game.Yugi]).toBe(3); // el primer turno bloqueado conserva 3
    expect(p1.field.length).toBe(2); // invocó en Main1 (539 + la IA)
    endTurn(d); // T4 Kaiba pasa

    // T5: locked 2 de 3 (decrementado en el propio begin de Yugi).
    expect(d.attackLocks[Game.Yugi]).toBe(2);
    runAiTurn(d, Game.Yugi);
    expect(p2.lp).toBe(8000);
    expect(d.attackLocks[Game.Yugi]).toBe(2);
    expect(p1.field.length).toBe(3);
    endTurn(d); // T6 Kaiba pasa

    // T7: locked 3 de 3.
    expect(d.attackLocks[Game.Yugi]).toBe(1);
    runAiTurn(d, Game.Yugi);
    expect(p2.lp).toBe(8000);
    expect(p1.field.length).toBe(4);
    endTurn(d); // T8 Kaiba pasa

    // T9: expiró tras exactamente TRES de SUS turnos → invoca el quinto
    // cuerpo Y TODOS atacan en el MISMO turno (ai.cpp:693-695 sin sickness).
    expect(d.attackLocks[Game.Yugi]).toBe(0);
    runAiTurn(d, Game.Yugi);
    expect(d.turnPlayer).toBe(Game.Kaiba); // el turno terminó normalmente
    expect(p1.field.length).toBe(5); // el quinto invocado en T9
    // 900+750+700+500+450 = 3300 de daño directo: solo si los CINCO
    // (incluido el recién invocado) atacaron — el C++ pinneaba 5×1400.
    expect(p2.lp).toBe(8000 - 3300);
    expect(duelResult(d)).toBe('ongoing'); // 700 LP: el duelo siguió
  });

  it('activates swords only at level 4+ against a threatening field [ai_test.cpp:768]', () => {
    const craft = () => {
      const d = newDuel(Game.Yugi, Game.Kaiba);
      toMain1(d);
      const p1 = d.players.get(Game.Yugi)!;
      const p2 = d.players.get(Game.Kaiba)!;
      p1.hand = [handCard(347, Game.Yugi)]; // solo Swords
      // Robos deterministas: el mazo real introduce aleatoriedad (una copia
      // robada del 347 mantiene la mano dedicada a Swords en T3).
      p1.deck = Array.from({ length: 35 }, () => 347);
      endTurn(d); toMain1(d); // T2 Kaiba
      p2.hand.push(handCard(40, Game.Kaiba)); // 1400 (C++: 9500 sintético)
      expect(normalSummon(d, Game.Kaiba, 40)).toBe(true);
      endTurn(d); // → T3 del IA
      return { d, p1, p2 };
    };
    // (a) nivel 4: gate de Swords satisfecho → activa y bloquea al rival.
    {
      setAiLevelProvider(() => 4);
      const { d, p1 } = craft();
      runAiTurn(d, Game.Yugi);
      expect(p1.grave).toContain(347); // gastada
      expect(d.attackLocks[Game.Kaiba]).toBe(3); // el OPOSITOR queda bloqueado
    }
    // (b) nivel 3: gate de nivel < 4 → se queda en la mano.
    {
      setAiLevelProvider(() => 3);
      const { d, p1 } = craft();
      runAiTurn(d, Game.Yugi);
      expect(p1.hand.some((c) => c.id === 347)).toBe(true);
      expect(d.attackLocks[Game.Kaiba] ?? 0).toBe(0);
    }
  });

  it('never activates swords without an outgunned board [ai_test.cpp:808]', () => {
    // (a) el mejor cuerpo propio es MÁS FUERTE → no hay que bloquear.
    {
      setAiLevelProvider(() => 9);
      const d = newDuel(Game.Yugi, Game.Kaiba);
      toMain1(d);
      const p1 = d.players.get(Game.Yugi)!;
      const p2 = d.players.get(Game.Kaiba)!;
      p1.hand = [handCard(347, Game.Yugi)];
      p1.field.push(fieldCard(38, Game.Yugi)); // 2000 (fixture: el id real es lv5)
      endTurn(d); toMain1(d);
      p2.hand.push(handCard(40, Game.Kaiba)); // 1400
      expect(normalSummon(d, Game.Kaiba, 40)).toBe(true);
      endTurn(d);
      runAiTurn(d, Game.Yugi);
      expect(p1.hand.some((c) => c.id === 347)).toBe(true); // 2000 > 1400: conservada
      expect(d.attackLocks[Game.Kaiba] ?? 0).toBe(0);
    }
    // (b) el rival NO tiene monstruo → nada que bloquear, se conserva.
    {
      setAiLevelProvider(() => 9);
      const d = newDuel(Game.Yugi, Game.Kaiba);
      toMain1(d);
      const p1 = d.players.get(Game.Yugi)!;
      p1.hand = [handCard(347, Game.Yugi)];
      endTurn(d); // T1 Yugi pasa
      endTurn(d); // T2 Kaiba pasa
      runAiTurn(d, Game.Yugi);
      expect(p1.hand.some((c) => c.id === 347)).toBe(true);
      expect(d.attackLocks[Game.Kaiba] ?? 0).toBe(0);
    }
  });

  it('never activates random or hand-knowledge spells [ai_test.cpp:849]', () => {
    setAiLevelProvider(() => 9);
    const d = newDuel(Game.Yugi, Game.Kaiba);
    toMain1(d);
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    // Confiscation(1070), Delinquent Duo(1071), Card Destruction(1221) y
    // Nobleman of Crossout(1157): política documentada — NUNCA se activan.
    p1.hand = [1070, 1071, 1221, 1157, 61].map((id) => handCard(id, Game.Yugi));
    p1.deck = Array.from({ length: 35 }, () => 63); // solo cuerpos: nada activable se roba
    endTurn(d); toMain1(d); // T2 Kaiba
    p2.hand.push(handCard(63, Game.Kaiba));
    expect(setMonster(d, Game.Kaiba, 63)).toBe(true); // objetivo legal de Nobleman (boca abajo)
    endTurn(d); // → T3 del IA
    runAiTurn(d, Game.Yugi);
    for (const id of [1070, 1071, 1221, 1157]) {
      expect(p1.hand.some((c) => c.id === id)).toBe(true); // siguen en la mano
    }
    expect(p1.grave.length).toBe(0); // nada fue activado ni enviado
    expect(d.attackLocks[Game.Kaiba] ?? 0).toBe(0);
  });

  it('never flip-summons a card without an OnFlipSelf entry [ai_test.cpp:963]', () => {
    setAiLevelProvider(() => 3);
    const d = newDuel(Game.Yugi, Game.Kaiba);
    toMain1(d);
    const p1 = d.players.get(Game.Yugi)!;
    p1.hand = [handCard(47, Game.Yugi)]; // Sangan: tiene entrada, pero OnDestroyedSelf
    expect(setMonster(d, Game.Yugi, 47)).toBe(true);
    endTurn(d); // T2 Kaiba
    endTurn(d); // T3 del IA
    runAiTurn(d, Game.Yugi);
    const sangan = p1.field.find((c) => c.id === 47);
    expect(sangan).toBeDefined();
    expect(sangan!.faceUp).toBe(false); // sin OnFlipSelf: jamás se voltea
  });

  it('sets face-down when the best ATK ties [ai_test.cpp:1128]', () => {
    setAiLevelProvider(() => 5);
    const d = newDuel(Game.Yugi, Game.Kaiba);
    toMain1(d);
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    // Todo es un cuerpo 450 (Man-Eater Bug): empate 450 vs 450 → la regla
    // T62 SETEA el cuerpo débil en vez de invocarlo boca arriba.
    p1.hand = [500, 500, 500].map((id) => handCard(id, Game.Yugi));
    p1.deck = Array.from({ length: 35 }, () => 500);
    p2.field.push(fieldCard(500, Game.Kaiba)); // 450 en campo rival
    runAiTurn(d, Game.Yugi);
    const faceDown = p1.field.filter((c) => !c.faceUp).length;
    const faceUp = p1.field.filter((c) => c.faceUp).length;
    expect(faceDown).toBe(1); // el cuerpo nuevo se SETEO
    expect(faceUp).toBeLessThanOrEqual(1);
    expect(p1.field.length).toBeLessThanOrEqual(2);
  });

  it('activates heavy storm at level 6+ with three enemy spell/traps [ai_test.cpp:1184]', () => {
    setAiLevelProvider(() => 6);
    const d = newDuel(Game.Yugi, Game.Kaiba);
    toMain1(d);
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.hand = [handCard(1061, Game.Yugi)]; // Heavy Storm
    p1.deck = Array.from({ length: 35 }, () => 63); // solo cuerpos (relleno uniforme del C++)
    endTurn(d); toMain1(d); // T2 Kaiba
    // Magias seteadas en lugar de las trampas del C++: el gate cuenta
    // S/T (opp.st.length >= 3) y las magias no abren ventanas de
    // respuesta que este test no modela.
    p2.hand = [1010, 1010, 1010].map((id) => handCard(id, Game.Kaiba));
    expect(setSpellTrap(d, Game.Kaiba, 1010)).toBe(true);
    expect(setSpellTrap(d, Game.Kaiba, 1010)).toBe(true);
    expect(setSpellTrap(d, Game.Kaiba, 1010)).toBe(true);
    endTurn(d); // → T3 del IA
    runAiTurn(d, Game.Yugi);
    expect(p1.grave).toContain(1061); // activada
    expect(p1.hand.some((c) => c.id === 1061)).toBe(false);
    expect(p2.st.length).toBe(0); // fila rival barrida
    expect(p2.grave.length).toBe(3); // las tres magias al cementerio
    expect(p1.grave.length).toBe(1); // solo la propia magia
  });

  it('keeps heavy storm below level 6 or with too few enemy spell/traps [ai_test.cpp:1214]', () => {
    const craft = (level: number, enemySt: number[], ownTrap: boolean) => {
      setAiLevelProvider(() => level);
      const d = newDuel(Game.Yugi, Game.Kaiba);
      toMain1(d);
      const p1 = d.players.get(Game.Yugi)!;
      const p2 = d.players.get(Game.Kaiba)!;
      p1.hand = ownTrap
        ? [handCard(1061, Game.Yugi), handCard(1002, Game.Yugi)]
        : [handCard(1061, Game.Yugi)];
      p1.deck = Array.from({ length: 35 }, () => 63);
      endTurn(d); toMain1(d);
      p2.hand = enemySt.map((id) => handCard(id, Game.Kaiba));
      for (const id of enemySt) {
        expect(setSpellTrap(d, Game.Kaiba, id)).toBe(true);
      }
      endTurn(d); // → T3 del IA
      runAiTurn(d, Game.Yugi);
      return { d, p1, p2 };
    };
    // (a) nivel 5 con la fila rival llena: el gate de nivel < 6 falla.
    {
      const { p1, p2 } = craft(5, [1010, 1010, 1010], false);
      expect(p1.hand.some((c) => c.id === 1061)).toBe(true);
      expect(p2.grave.length).toBe(0); // fila intacta
      expect(p1.grave.length).toBe(0);
    }
    // (b) nivel 6 pero solo DOS S/T rivales: el conteo >= 3 falla.
    {
      const { p1, p2 } = craft(6, [1010, 1010], false);
      expect(p1.hand.some((c) => c.id === 1061)).toBe(true);
      expect(p2.grave.length).toBe(0);
    }
    // (c) nivel 6 con tres rivales PERO fila propia ocupada (primero setea
    // su Trap Hole): nunca dispara contra su propia fila.
    {
      const { d, p1, p2 } = craft(6, [1010, 1010, 1010], true);
      expect(p1.hand.some((c) => c.id === 1061)).toBe(true); // conservada
      expect(p1.st.some((c) => c.id === 1002)).toBe(true); // su propia trampa seteada
      expect(p2.grave.length).toBe(0); // fila rival intacta
      expect(d.window).toBeUndefined();
    }
  });

  it('picks the strongest legal fusion [ai_test.cpp:1908]', () => {
    setAiLevelProvider(() => 3);
    const d = newDuel(Game.Yugi, Game.Kaiba);
    toMain1(d);
    const p1 = d.players.get(Game.Yugi)!;
    // Dos recetas legales con materiales disjuntos: 408 (1850) <= 556+560 y
    // 612 (2800) <= 424+424. El AI debe elegir la más fuerte (C++: 29 > 14).
    p1.hand = [1003, 556, 560, 424, 424].map((id) => handCard(id, Game.Yugi));
    p1.fusionDeck = [408, 612];
    runAiTurn(d, Game.Yugi);
    expect(p1.field.some((c) => c.id === 612)).toBe(true); // la de 2800 gana
    expect(p1.field.some((c) => c.id === 408)).toBe(false); // la de 1850 no se hizo
  });

  it('keeps its normal summon after fusing [ai_test.cpp:1923]', () => {
    setAiLevelProvider(() => 3);
    const d = newDuel(Game.Yugi, Game.Kaiba);
    toMain1(d);
    const p1 = d.players.get(Game.Yugi)!;
    // La fusión es Special Summon: el turno conserva la invocación normal
    // y la IA termina Main1 con DOS cuerpos.
    p1.hand = [1003, 556, 560, 9, 63].map((id) => handCard(id, Game.Yugi));
    p1.fusionDeck = [408];
    runAiTurn(d, Game.Yugi);
    const fused = p1.field.find((c) => c.id === 408);
    expect(fused).toBeDefined();
    expect(fused!.specialSummoned).toBe(true); // flag de Special Summon
    expect(p1.normalSummonedThisTurn).toBe(false); // la normal NO se gastó con la fusión
    expect(p1.field.length).toBe(2); // fusión + invocación normal del turno
  });

  it('activates de-spell only when the opponent has a spell on the field [ai_test.cpp:2078]', () => {
    const craft = (enemyId: number) => {
      setAiLevelProvider(() => 5);
      const d = newDuel(Game.Yugi, Game.Kaiba);
      toMain1(d);
      const p1 = d.players.get(Game.Yugi)!;
      const p2 = d.players.get(Game.Kaiba)!;
      p1.hand = [handCard(1009, Game.Yugi)]; // De-Spell
      p1.deck = Array.from({ length: 35 }, () => 1055); // robos = trampas: sin invocaciones ni ventanas
      endTurn(d); toMain1(d); // T2 Kaiba
      p2.hand = [handCard(enemyId, Game.Kaiba)];
      expect(setSpellTrap(d, Game.Kaiba, enemyId)).toBe(true);
      endTurn(d); // → T3 del IA
      runAiTurn(d, Game.Yugi);
      return { d, p1, p2 };
    };
    // (a) una MAGIA seteada → activa: ambas cartas al cementerio.
    {
      const { p1, p2 } = craft(1010); // Pot of Greed
      expect(p1.grave).toContain(1009);
      expect(p2.grave).toContain(1010);
    }
    // (b) solo una TRAMPA seteada → se queda en la mano (sin bucle).
    {
      const { p1, p2 } = craft(1002); // Trap Hole
      expect(p1.grave).not.toContain(1009);
      expect(p1.hand.some((c) => c.id === 1009)).toBe(true);
      expect(p2.grave.length).toBe(0);
      expect(p2.st.length).toBe(1);
    }
  });
});

import { describe, it, expect } from 'vitest';
import {
  newDuel, beginTurn, normalSummon, setMonster, setSpellTrap, activateHandSpell, activateContinuousTrap,
  attack, nextPhase, endTurn, changeBattlePosition, activateSelfTrigger,
  continuousKind, continuousActive, continuousActiveFor, isContinuousSpell, isContinuousTrap,
  type CardInstance,
} from '../src/duel';
import { Game } from '../src/catalog';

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

/** Carta continua en la fila S/T boca arriba. */
function stFaceUpCard(id: number, game: Game): CardInstance {
  return { id, owner: game, zone: 'field', position: 'defense', faceUp: true, summoningSick: false, attacked: false, setThisTurn: false };
}

describe('continuous effects T25', () => {
  it('the continuous table matches continuous.cpp:5-25 with the spell/trap split of :27-35', () => {
    const table: Record<number, string> = {
      1066: 'Toll', 1078: 'ChainEnergy', 1131: 'MessengerOfPeace', 1352: 'InsectBarrier',
      1552: 'VengefulBogSpirit', 1538: 'DarkDoor', 1429: 'CardOfSafeReturn',
      1063: 'GravekeepersServant', 1323: 'GravityBind', 1418: 'MaskOfRestrict',
      1305: 'SolemnWishes', 1178: 'AquaChorus', 1038: 'MagicThorn',
      1045: 'RobbinGoblin', 1151: 'LightOfIntervention', 1424: 'FairyBox',
    };
    for (const [id, kind] of Object.entries(table)) {
      expect(continuousKind(Number(id))).toBe(kind);
    }
    expect(continuousKind(47)).toBe('None');
    expect(continuousKind(1002)).toBe('None');
    // effects_test.cpp:2431-2434
    expect(isContinuousSpell(1066) && isContinuousSpell(1063)).toBe(true);
    expect(isContinuousSpell(1323)).toBe(false);
    expect(isContinuousTrap(1323) && isContinuousTrap(1151)).toBe(true);
    expect(isContinuousTrap(1066)).toBe(false);
    expect(isContinuousSpell(47)).toBe(false);
    expect(isContinuousTrap(47)).toBe(false);
  });

  it('continuous_active reads only face-up cards in the S/T row of either side (duel.cpp:469-483)', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    expect(continuousActive(d, 'GravityBind')).toBe(false);
    expect(continuousActiveFor(d, 'GravityBind', Game.Yugi)).toBe(false);
    p1.st.push(stSetCard(1323, Game.Yugi)); // seteada (boca abajo): NO cuenta
    expect(continuousActive(d, 'GravityBind')).toBe(false);
    expect(continuousActiveFor(d, 'GravityBind', Game.Yugi)).toBe(false);
    p1.st[0].faceUp = true; // activada (cara arriba)
    expect(continuousActive(d, 'GravityBind')).toBe(true);
    expect(continuousActiveFor(d, 'GravityBind', Game.Yugi)).toBe(true);
    expect(continuousActiveFor(d, 'GravityBind', Game.Kaiba)).toBe(false);
    // continuous_active mira AMBOS lados (duel.cpp:470-474).
    p2.st.push(stFaceUpCard(1352, Game.Kaiba));
    expect(continuousActive(d, 'InsectBarrier')).toBe(true);
    expect(continuousActiveFor(d, 'InsectBarrier', Game.Kaiba)).toBe(true);
    expect(continuousActiveFor(d, 'InsectBarrier', Game.Yugi)).toBe(false);
    p1.st.splice(0, 1); // destruida: sale de la fila
    expect(continuousActive(d, 'GravityBind')).toBe(false);
  });

  it('Chain Energy charges 500 LP per normal summon/set/set-monster and refuses at 500 LP or less (duel.cpp:485-490,924,981)', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    // Sin Chain Energy activa no se paga nada.
    p1.hand.push(handCard(500, Game.Yugi));
    expect(normalSummon(d, Game.Yugi, 500)).toBe(true);
    expect(p1.lp).toBe(8000);
    // Con Chain Energy activa la invocación normal cuesta 500 LP.
    p1.st.push(stFaceUpCard(1078, Game.Yugi));
    expect(continuousActive(d, 'ChainEnergy')).toBe(true);
    // T36 (duel.cpp:981): una invocación normal por turno — se pasa el turno
    // para que la SEGUNDA invocación de Yugi siga siendo legal.
    expect(endTurn(d)).toBe(true); // turno de Kaiba
    expect(endTurn(d)).toBe(true); // vuelve el de Yugi
    d.phase = 'Main1'; // el web aterriza en Draw; Android en Main1 (duel.cpp:869)
    p1.hand.push(handCard(171, Game.Yugi));
    expect(normalSummon(d, Game.Yugi, 171)).toBe(true);
    expect(p1.lp).toBe(7500);
    expect(p1.field.some((c) => c.id === 171)).toBe(true);
    // Otro turno: el rechazo de abajo debe probar el PAGO de Chain Energy
    // (lp <= 500), no el flag de invocación del T36 (duel.cpp:981).
    expect(endTurn(d)).toBe(true);
    expect(endTurn(d)).toBe(true);
    d.phase = 'Main1'; // el web aterriza en Draw; Android en Main1 (duel.cpp:869)
    // 500 LP o menos: no puede pagar — nada cambia (duel.cpp:487-488).
    p1.lp = 500;
    p1.hand.push(handCard(61, Game.Yugi));
    const handBefore = p1.hand.length;
    const fieldBefore = p1.field.length;
    expect(normalSummon(d, Game.Yugi, 61)).toBe(false);
    expect(p1.lp).toBe(500);
    expect(p1.hand.length).toBe(handBefore);
    expect(p1.field.length).toBe(fieldBefore);
    // El set también paga (duel.cpp:981) y también se rechaza.
    p1.lp = 8000;
    p1.hand.push(handCard(1002, Game.Yugi));
    expect(setSpellTrap(d, Game.Yugi, 1002)).toBe(true);
    expect(p1.lp).toBe(7500);
    p1.lp = 500;
    p1.hand.push(handCard(1056, Game.Yugi));
    const hand2 = p1.hand.length;
    const st2 = p1.st.length;
    expect(setSpellTrap(d, Game.Yugi, 1056)).toBe(false);
    expect(p1.lp).toBe(500);
    expect(p1.hand.length).toBe(hand2);
    expect(p1.st.length).toBe(st2);
    // setMonster pasa por tribute_summon: también paga (duel.cpp:924).
    p1.lp = 8000;
    p1.hand.push(handCard(47, Game.Yugi));
    expect(setMonster(d, Game.Yugi, 47)).toBe(true);
    expect(p1.lp).toBe(7500);
    // Otro turno: el rechazo de abajo prueba el PAGO, no el flag (duel.cpp:981).
    expect(endTurn(d)).toBe(true);
    expect(endTurn(d)).toBe(true);
    d.phase = 'Main1'; // el web aterriza en Draw; Android en Main1 (duel.cpp:869)
    p1.lp = 500;
    p1.hand.push(handCard(171, Game.Yugi));
    const hand3 = p1.hand.length;
    const field3 = p1.field.length;
    expect(setMonster(d, Game.Yugi, 171)).toBe(false);
    expect(p1.lp).toBe(500);
    expect(p1.hand.length).toBe(hand3);
    expect(p1.field.length).toBe(field3);
  });

  it('Chain Energy charges hand-spell activations: ignition, equip and continuous (duel.cpp:2312,2388,2475)', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    p1.st.push(stFaceUpCard(1078, Game.Yugi)); // Chain Energy activa
    // Ignition: Pot of Greed (duel.cpp:2475).
    p1.hand.push(handCard(1010, Game.Yugi));
    expect(activateHandSpell(d, Game.Yugi, 1010)).toBe(true);
    expect(p1.lp).toBe(7500);
    expect(p1.hand.some((c) => c.id === 1010)).toBe(false);
    expect(p1.grave).toContain(1010);
    // Rechazo con 500 LP o menos: nada cambia.
    p1.lp = 500;
    p1.hand.push(handCard(1010, Game.Yugi));
    const hand2 = p1.hand.length;
    const grave2 = p1.grave.length;
    expect(activateHandSpell(d, Game.Yugi, 1010)).toBe(false);
    expect(p1.lp).toBe(500);
    expect(p1.hand.length).toBe(hand2);
    expect(p1.grave.length).toBe(grave2);
    // Equip (duel.cpp:2312).
    p1.lp = 8000;
    p1.field.push(fieldCard(171, Game.Yugi));
    p1.hand.push(handCard(300, Game.Yugi));
    expect(activateHandSpell(d, Game.Yugi, 300)).toBe(true);
    expect(p1.lp).toBe(7500);
    expect(p1.st.some((c) => c.id === 300 && c.faceUp)).toBe(true);
  });

  it('a continuous spell lands face-up from the hand and pays while Chain Energy is active (duel.cpp:2378-2400)', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    expect(isContinuousSpell(1078)).toBe(true);
    expect(continuousActive(d, 'ChainEnergy')).toBe(false);
    p1.hand.push(handCard(1078, Game.Yugi));
    expect(activateHandSpell(d, Game.Yugi, 1078)).toBe(true); // aún inactiva: gratis (duel.cpp:486)
    expect(p1.st.length).toBe(1);
    expect(p1.st[0].faceUp).toBe(true); // BOCARRIA al instante (duel.cpp:2392)
    expect(p1.grave).not.toContain(1078); // no va al cementerio
    expect(p1.lp).toBe(8000);
    // Con ella activa, una segunda copia se paga a sí misma (duel.cpp:2388).
    p1.hand.push(handCard(1078, Game.Yugi));
    expect(activateHandSpell(d, Game.Yugi, 1078)).toBe(true);
    expect(p1.lp).toBe(7500);
    expect(p1.st.length).toBe(2);
    // Fila llena: ZoneFull ANTES de pagar (duel.cpp:2387-2388).
    for (let i = 0; i < 3; i++) p1.st.push(stSetCard(1002, Game.Yugi));
    p1.lp = 8000;
    p1.hand.push(handCard(1078, Game.Yugi));
    const handBefore = p1.hand.length;
    expect(activateHandSpell(d, Game.Yugi, 1078)).toBe(false);
    expect(p1.lp).toBe(8000); // sin pago
    expect(p1.hand.length).toBe(handBefore);
  });

  it('GravityBind blocks level 4+ attackers while face-up and frees them when it leaves (duel.cpp:493)', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Battle';
    d.openingTurn = false; // fixture Battle forzado: el opener no entra a Battle (duel.cpp:960/3387)
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.field.push(fieldCard(61, Game.Yugi)); // Dama de Harpie, nivel 4, ATK 1300
    p1.st.push(stFaceUpCard(1323, Game.Yugi));
    expect(attack(d, 61)).toBe(false);
    expect(p1.field[0].attacked).toBe(false); // sin gastar el ataque
    expect(p2.lp).toBe(8000);
    // Nivel 3 no lo siente (>= 4 en duel.cpp:493).
    p1.field.push(fieldCard(476, Game.Yugi)); // Alinsection, nivel 3, ATK 950
    expect(attack(d, 476)).toBe(true);
    expect(p2.lp).toBe(8000 - 950);
    // Sale de la fila: el atacante de nivel 4 vuelve a poder.
    p1.st.splice(p1.st.findIndex((c) => c.id === 1323), 1);
    expect(attack(d, 61)).toBe(true);
    expect(p2.lp).toBe(8000 - 950 - 1300);
  });

  it('Messenger of Peace blocks ATK >= 1500 and Insect Barrier blocks the rival insects (duel.cpp:494-497)', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Battle';
    d.openingTurn = false; // fixture Battle forzado: el opener no entra a Battle (duel.cpp:960/3387)
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.field.push(fieldCard(62, Game.Yugi)); // Hermanas, ATK 1950
    p1.field.push(fieldCard(61, Game.Yugi)); // Dama, ATK 1300
    p1.st.push(stFaceUpCard(1131, Game.Yugi));
    expect(attack(d, 62)).toBe(false);
    expect(attack(d, 61)).toBe(true); // ATK 1300 < 1500 pasa
    expect(p2.lp).toBe(8000 - 1300);
    // Insect Barrier en el lado del DEFENSOR (duel.cpp:495: 1 - player).
    const d2 = newDuel(Game.Yugi, Game.Kaiba);
    d2.phase = 'Battle';
    d2.openingTurn = false; // fixture Battle forzado (duel.cpp:960/3387)
    const q1 = d2.players.get(Game.Yugi)!;
    const q2 = d2.players.get(Game.Kaiba)!;
    q1.field.push(fieldCard(476, Game.Yugi)); // Alinsection, Insecto
    q1.field.push(fieldCard(61, Game.Yugi)); // no insecto
    q2.st.push(stFaceUpCard(1352, Game.Kaiba));
    expect(attack(d2, 476)).toBe(false);
    expect(attack(d2, 61)).toBe(true);
    expect(q2.lp).toBe(8000 - 1300);
  });

  it('Vengeful Bog Spirit blocks a monster flip-summoned this turn (duel.cpp:498-501)', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    d.openingTurn = false; // el ataque de prueba no puede chocar con el gate del turno 1 (duel.cpp:3387)
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    // Monstruo seteado el turno anterior (setThisTurn ya limpio).
    p1.field.push({ ...fieldCard(47, Game.Yugi), faceUp: false, position: 'defense' });
    p1.st.push(stFaceUpCard(1552, Game.Yugi)); // Vengeful Bog Spirit
    expect(changeBattlePosition(d, Game.Yugi, 47)).toBe(true); // flip summon
    expect(p1.field[0].faceUp).toBe(true);
    d.phase = 'Battle';
    expect(attack(d, 47)).toBe(false); // flip-summoned este turno → bloqueado
    expect(p1.field[0].attacked).toBe(false);
    // Sin Bog Spirit el mismo monstruo ataca (salió de la fila).
    p1.st.splice(p1.st.findIndex((c) => c.id === 1552), 1);
    expect(attack(d, 47)).toBe(true);
    expect(p2.lp).toBe(8000 - 1000); // Sangan ATK 1000
  });

  it('The Dark Door allows only one attack per turn while face-up (duel.cpp:502)', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Battle';
    d.openingTurn = false; // fixture Battle forzado: el opener no entra a Battle (duel.cpp:960/3387)
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.field.push(fieldCard(61, Game.Yugi), fieldCard(62, Game.Yugi));
    p1.st.push(stFaceUpCard(1538, Game.Yugi));
    expect(attack(d, 61)).toBe(true);
    expect(attack(d, 62)).toBe(false); // segundo ataque del turno: bloqueado
    expect(p1.field.find((c) => c.id === 62)!.attacked).toBe(false);
    expect(p2.lp).toBe(8000 - 1300);
    // Sin Dark Door el segundo ataque pasa.
    p1.st.splice(p1.st.findIndex((c) => c.id === 1538), 1);
    expect(attack(d, 62)).toBe(true);
    expect(p2.lp).toBe(8000 - 1300 - 1950);
  });

  it('Toll blocks attacking with 500 LP or less (duel.cpp:503)', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Battle';
    d.openingTurn = false; // fixture Battle forzado: el opener no entra a Battle (duel.cpp:960/3387)
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.field.push(fieldCard(61, Game.Yugi));
    p1.st.push(stFaceUpCard(1066, Game.Yugi));
    p1.lp = 500;
    expect(attack(d, 61)).toBe(false);
    expect(p1.lp).toBe(500);
    p1.lp = 501;
    expect(attack(d, 61)).toBe(true); // pasa el límite (el cobro por atacar es otro efecto)
    expect(p2.lp).toBe(8000 - 1300);
  });

  it('standby pays Messenger of Peace 100 LP or destroys it at the Standby Phase (duel.cpp:518-530)', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    const p1 = d.players.get(Game.Yugi)!;
    p1.st.push(stFaceUpCard(1131, Game.Yugi));
    beginTurn(d, Game.Yugi, true); // duel.cpp:873-882: Draw -> Standby -> Main1
    expect(d.phase).toBe('Main1');
    expect(p1.lp).toBe(7900);
    expect(p1.st.length).toBe(1); // sigue en pie
    // 101 LP: paga 100 → 1 (lp > 100, duel.cpp:524).
    const d2 = newDuel(Game.Yugi, Game.Kaiba);
    const q1 = d2.players.get(Game.Yugi)!;
    q1.st.push(stFaceUpCard(1131, Game.Yugi));
    q1.lp = 101;
    beginTurn(d2, Game.Yugi, true);
    expect(q1.lp).toBe(1);
    expect(q1.st.length).toBe(1);
    // 100 LP exactos: no puede pagar → destruida (duel.cpp:527-528).
    const d3 = newDuel(Game.Yugi, Game.Kaiba);
    const r1 = d3.players.get(Game.Yugi)!;
    r1.st.push(stFaceUpCard(1131, Game.Yugi));
    r1.lp = 100;
    beginTurn(d3, Game.Yugi, true);
    expect(r1.lp).toBe(100);
    expect(r1.st.length).toBe(0);
    expect(r1.grave).toContain(1131);
  });

  it('standby pays Fairy Box 500 LP or destroys it at the Standby Phase (duel.cpp:509-517)', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    const p1 = d.players.get(Game.Yugi)!;
    p1.st.push(stFaceUpCard(1424, Game.Yugi));
    beginTurn(d, Game.Yugi, true); // duel.cpp:873-882: Draw -> Standby -> Main1
    expect(p1.lp).toBe(7500);
    expect(p1.st.length).toBe(1);
    // 500 LP exactos: no puede pagar (lp > 500) → destruida.
    const d2 = newDuel(Game.Yugi, Game.Kaiba);
    const q1 = d2.players.get(Game.Yugi)!;
    q1.st.push(stFaceUpCard(1424, Game.Yugi));
    q1.lp = 500;
    beginTurn(d2, Game.Yugi, true);
    expect(q1.lp).toBe(500);
    expect(q1.st.length).toBe(0);
    expect(q1.grave).toContain(1424);
  });

  it('OnOpponentStandby: the spirit controller gets a self window after Standby and changes a rival position (duel.cpp:766-784,2867-2917)', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba); // turno de Yugi
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.field.push(fieldCard(61, Game.Yugi)); // monstruo rival boca arriba (duel.cpp:769-772)
    p2.field.push(fieldCard(1517, Game.Kaiba)); // Aqua Spirit, cara arriba del NO-turnado
    p2.field.push(fieldCard(1517, Game.Kaiba)); // segunda copia: dedup por id (duel.cpp:779)
    beginTurn(d, Game.Yugi, true); // duel.cpp:873-882: Draw -> Standby -> Main1 encola el trigger
    expect(d.phase).toBe('Main1');
    expect(d.window?.kind).toBe('self');
    expect(d.window?.owner).toBe(Game.Kaiba); // su CONTROLADOR responde
    expect(d.window?.cardId).toBe(1517);
    expect(d.selfTriggers).toEqual([{ player: Game.Kaiba, cardId: 1517 }]); // dedup por id
    expect(p1.field[0].position).toBe('attack'); // aún sin resolver
    expect(activateSelfTrigger(d, Game.Kaiba)).toBe(true);
    expect(d.window).toBeUndefined();
    expect(d.selfTriggers.length).toBe(0);
    expect(p1.field[0].position).toBe('defense'); // ChangeRivalPosition resolvió
  });

  it('no OnOpponentStandby window without a face-up rival monster, nor from the turn players own spirit (duel.cpp:769-778)', () => {
    // Solo monstruo rival boca abajo: no se encola.
    const d = newDuel(Game.Yugi, Game.Kaiba);
    const p1 = d.players.get(Game.Yugi)!;
    const p2 = d.players.get(Game.Kaiba)!;
    p1.field.push({ ...fieldCard(61, Game.Yugi), faceUp: false, position: 'defense' });
    p2.field.push(fieldCard(1517, Game.Kaiba));
    d.openingTurn = false; // el turno de apertura no tiene Battle/Main2
    expect(nextPhase(d)).toBe(true);
    expect(nextPhase(d)).toBe(true);
    expect(d.window).toBeUndefined();
    expect(d.selfTriggers).toEqual([]);
    // El espíritu del TURNO no dispara en su propia standby (owner = 1 - current_).
    const d2 = newDuel(Game.Yugi, Game.Kaiba);
    const q1 = d2.players.get(Game.Yugi)!;
    const q2 = d2.players.get(Game.Kaiba)!;
    q1.field.push(fieldCard(1517, Game.Yugi));
    q2.field.push(fieldCard(61, Game.Kaiba));
    d2.openingTurn = false; // ídem, sin cambiar el jugador de turno
    expect(nextPhase(d2)).toBe(true);
    expect(nextPhase(d2)).toBe(true);
    expect(d2.window).toBeUndefined();
    expect(d2.selfTriggers).toEqual([]);
  });

  it('activate_continuous_trap flips a set continuous trap face-up in the owner Main Phase (duel.cpp:638-689)', () => {
    const d = newDuel(Game.Yugi, Game.Kaiba);
    d.phase = 'Main1';
    const p1 = d.players.get(Game.Yugi)!;
    p1.hand.push(handCard(1323, Game.Yugi));
    expect(setSpellTrap(d, Game.Yugi, 1323)).toBe(true);
    expect(p1.st[0].faceUp).toBe(false);
    // Seteada este turno: TrapJustSet (duel.cpp:650).
    expect(activateContinuousTrap(d, Game.Yugi, 1323)).toBe(false);
    // Como si hubiera pasado el turno (endTurn limpia setThisTurn, duel.cpp:800-802).
    p1.st[0].setThisTurn = false;
    expect(activateContinuousTrap(d, Game.Yugi, 1323)).toBe(true);
    expect(p1.st[0].faceUp).toBe(true);
    expect(continuousActiveFor(d, 'GravityBind', Game.Yugi)).toBe(true);
    // Trampa no-continua: NoEffect (duel.cpp:646-648).
    p1.st.push(stSetCard(1002, Game.Yugi)); // Trap Hole
    expect(activateContinuousTrap(d, Game.Yugi, 1002)).toBe(false);
    expect(p1.st[1].faceUp).toBe(false);
    // Fuera de Main Phase (duel.cpp:641) — Fairy Box (1424) es trampa continua.
    p1.st.push(stSetCard(1424, Game.Yugi)); // Fairy Box seteada
    d.phase = 'Battle';
    expect(activateContinuousTrap(d, Game.Yugi, 1424)).toBe(false);
    d.phase = 'Main1';
    expect(activateContinuousTrap(d, Game.Yugi, 1424)).toBe(true);
    expect(continuousActiveFor(d, 'FairyBox', Game.Yugi)).toBe(true);
    // Las magias continuas NO se activan por aquí (continuous.cpp:32-35).
    p1.st.push(stSetCard(1131, Game.Yugi)); // Messenger of Peace "seteada"
    expect(activateContinuousTrap(d, Game.Yugi, 1131)).toBe(false);
    // Solo el jugador del turno activa su fila (players_[current_], duel.cpp:643).
    p1.st.push(stSetCard(1418, Game.Yugi)); // Mask of Restrict (trampa) seteada
    d.turnPlayer = Game.Kaiba;
    expect(activateContinuousTrap(d, Game.Yugi, 1418)).toBe(false);
    expect(continuousActiveFor(d, 'MaskOfRestrict', Game.Yugi)).toBe(false);
  });
});
